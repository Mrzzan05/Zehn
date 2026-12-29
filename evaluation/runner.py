"""
evaluation/runner.py

Multi-model evaluation harness for Zehn.

Runs identical benchmark inputs across one or more configured providers
(local Ollama / LM Studio models, hosted OpenAI-compatible Cloud Oracles, and
built-in golden/adversarial replay baselines) through Zehn's single shared
runtime composition root (``reality.cli.create_runtime``), exercising the REAL
orchestrator, extraction pipeline, Reality Engine, SQLite persistence,
SqliteAuditSink, read-only projections, and isolated classification side branch.

Every evaluation run uses an isolated TemporaryDirectory for both zehn.db
and audit.db so workspace databases are never modified.
"""

import argparse
from dataclasses import asdict, dataclass
from pathlib import Path
import tempfile
import time
from typing import Any, Callable, Sequence

from evaluation.dataset import (
    BenchmarkCase,
    DEFAULT_DATASET_PATH,
    build_adversarial_replay_scripts,
    build_golden_replay_scripts,
    load_benchmark_cases,
)
from evaluation.metrics import (
    CaseRunResult,
    ModelEvaluationSummary,
    aggregate_model_results,
    score_extraction_claims,
)
from evaluation.report import write_evaluation_artifacts
from reality import db, engine
from reality.cli import ZehnRuntime, create_runtime
from reality.projections import detect_fragmentation_candidates


@dataclass(frozen=True)
class ModelSpec:
    label: str
    kind: str  # "openai" | "golden_replay" | "adversarial_replay"
    model: str = ""
    base_url: str = "http://127.0.0.1:11434/v1"
    api_key: str | None = None
    timeout: float = 180.0
    structured_output: bool = True
    classify: bool = True


def _build_runtime(
    spec: ModelSpec,
    cases: tuple[BenchmarkCase, ...],
    audit_path: Path,
) -> ZehnRuntime:
    if spec.kind == "golden_replay":
        ext_steps, cls_steps = build_golden_replay_scripts(cases)
        return create_runtime(
            replay_steps=ext_steps,
            replay_classification_steps=cls_steps,
            classify=spec.classify,
            audit_path=audit_path,
        )
    if spec.kind == "adversarial_replay":
        ext_steps, cls_steps = build_adversarial_replay_scripts(cases)
        return create_runtime(
            replay_steps=ext_steps,
            replay_classification_steps=cls_steps,
            classify=spec.classify,
            audit_path=audit_path,
        )
    if spec.kind == "openai":
        return create_runtime(
            model=spec.model,
            base_url=spec.base_url,
            api_key=spec.api_key,
            timeout=spec.timeout,
            structured_output=spec.structured_output,
            classify=spec.classify,
            audit_path=audit_path,
        )
    raise ValueError(f"Unsupported model kind: {spec.kind!r}")


def _fmt_opt_pct(val: float | None) -> str:
    return "N/A" if val is None else f"{val:.1%}"


def evaluate_model(
    spec: ModelSpec,
    cases: tuple[BenchmarkCase, ...],
    *,
    repeats: int = 1,
    runtime_factory: Callable[[ModelSpec, tuple[BenchmarkCase, ...], Path], ZehnRuntime] = _build_runtime,
) -> tuple[ModelEvaluationSummary, list[CaseRunResult]]:
    """Run all benchmark cases ``repeats`` times in isolated SQLite databases."""
    if repeats < 1:
        raise ValueError("repeats must be at least 1")

    original_db_path = db.DB_PATH
    all_results: list[CaseRunResult] = []
    final_entity_count = 0
    final_frag_clusters = 0

    try:
        for run_index in range(1, repeats + 1):
            with tempfile.TemporaryDirectory(prefix="zehn_eval_") as tmp:
                tmp_dir = Path(tmp)
                reality_db = tmp_dir / "zehn.db"
                audit_db = tmp_dir / "audit.db"
                db.DB_PATH = reality_db
                db.initialize_database()
                runtime = runtime_factory(spec, cases, audit_db)

                for case in cases:
                    t0 = time.perf_counter()
                    run = runtime.ingest(case.text)
                    ext_ms = (time.perf_counter() - t0) * 1000.0

                    accepted_claims: list[dict[str, Any]] = []
                    traceable_rels = 0
                    total_rels = 0
                    replay_ok = run.status == "ok"

                    if run.status == "ok":
                        for outcome in run.outcomes:
                            a = outcome.assertion
                            accepted_claims.append(
                                {
                                    "assertion_type": a.assertion_type,
                                    "subject": a.subject,
                                    "subject_type": a.subject_type,
                                    "predicate": a.predicate,
                                    "object": a.object,
                                    "object_type": a.object_type,
                                }
                            )
                            if outcome.relationship is not None:
                                total_rels += 1
                                if engine.get_full_trace(outcome.relationship.id) is not None:
                                    traceable_rels += 1

                        # Verify idempotent replay on every accepted assertion.
                        before_snap = engine.get_reality_snapshot()
                        for outcome in run.outcomes:
                            replayed = engine.process_assertion(outcome.assertion)
                            if replayed.assertion.id != outcome.assertion.id:
                                replay_ok = False
                        after_snap = engine.get_reality_snapshot()
                        if (
                            len(after_snap.assertions) != len(before_snap.assertions)
                            or len(after_snap.relationships) != len(before_snap.relationships)
                            or len(after_snap.entities) != len(before_snap.entities)
                        ):
                            replay_ok = False

                    tp, fp, fn = score_extraction_claims(accepted_claims, case.expected_claims)
                    zero_hall = (
                        run.status == "ok"
                        and case.category == "zero_signal"
                        and len(accepted_claims) > 0
                    )

                    # Isolated classification side branch evaluation (I-31).
                    cls_ran = False
                    cls_ms = 0.0
                    cls_status = "skipped"
                    cls_err: str | None = None
                    cls_acc = 0
                    cls_drop = 0
                    cls_drop_codes: list[str] = []
                    cls_types: list[str] = []
                    cls_type_matched: bool | None = None
                    cls_missing_subj = 0
                    cls_confs: list[float] = []
                    isolated = True

                    if runtime.classifier is not None and run.observation is not None:
                        cls_ran = True
                        db_before = reality_db.read_bytes()
                        audit_before = audit_db.read_bytes() if audit_db.exists() else b""
                        c0 = time.perf_counter()
                        branch = runtime.classify_isolated(run.observation)
                        cls_ms = (time.perf_counter() - c0) * 1000.0
                        if branch is not None:
                            cls_status = branch.status
                            cls_err = branch.error_type
                            if branch.status == "ok":
                                cls_acc = len(branch.accepted)
                                cls_drop = len(branch.dropped)
                                cls_drop_codes = [d.reason_code for d in branch.dropped]
                                cls_types = [p.semantic_type for p in branch.accepted]
                                cls_missing_subj = sum(
                                    1
                                    for p in branch.accepted
                                    if p.candidate_subject_descriptor is None
                                )
                                cls_confs = [
                                    p.classification_confidence for p in branch.accepted
                                ]
                                if case.expected_semantic_types:
                                    cls_type_matched = any(
                                        t in case.expected_semantic_types for t in cls_types
                                    )
                        audit_after = audit_db.read_bytes() if audit_db.exists() else b""
                        isolated = (
                            reality_db.read_bytes() == db_before
                            and audit_after == audit_before
                        )

                    all_results.append(
                        CaseRunResult(
                            case_id=case.id,
                            language=case.language,
                            category=case.category,
                            run_index=run_index,
                            extraction_latency_ms=ext_ms,
                            extraction_status=run.status,
                            extraction_error_type=(
                                type(run.error).__name__ if run.error is not None else None
                            ),
                            accepted_claims=accepted_claims,
                            normalization_drops=run.normalization_drops,
                            validation_drops=run.validation_drops,
                            provider_attempts=run.provider_attempts,
                            tp=tp,
                            fp=fp,
                            fn=fn,
                            zero_signal_hallucination=zero_hall,
                            traceable_relationships=traceable_rels,
                            total_relationships=total_rels,
                            replay_idempotent=replay_ok,
                            classification_ran=cls_ran,
                            classification_latency_ms=cls_ms,
                            classification_status=cls_status,
                            classification_error_type=cls_err,
                            classification_accepted=cls_acc,
                            classification_dropped=cls_drop,
                            classification_drop_codes=cls_drop_codes,
                            classification_semantic_types=cls_types,
                            classification_type_matched=cls_type_matched,
                            classification_missing_subjects=cls_missing_subj,
                            classification_confidences=cls_confs,
                            side_branch_isolated=isolated,
                        )
                    )

                if run_index == 1:
                    final_snap = engine.get_reality_snapshot()
                    final_entity_count = len(final_snap.entities)
                    final_frag_clusters = len(detect_fragmentation_candidates(final_snap))
    finally:
        db.DB_PATH = original_db_path

    summary = aggregate_model_results(
        model_label=spec.label,
        kind=spec.kind,
        cases=cases,
        results=all_results,
        repeats=repeats,
        entity_count_total=final_entity_count,
        entity_fragmentation_clusters=final_frag_clusters,
    )
    return summary, all_results


def _parse_model_arg(
    raw: str,
    *,
    timeout: float,
    structured_output: bool,
    classify: bool,
    api_key: str | None,
) -> ModelSpec:
    """
    Parse ``label=model@base_url`` or ``model@base_url`` into a ModelSpec.
    Example: ``qwen3-4b=qwen3:4b@http://127.0.0.1:11434/v1``
    """
    if "@" not in raw:
        raise ValueError(f"Model spec must have format [label=]model@base_url (got {raw!r})")
    left, base_url = raw.rsplit("@", 1)
    if "=" in left:
        label, model = left.split("=", 1)
    else:
        label, model = left, left
    return ModelSpec(
        label=label.strip(),
        kind="openai",
        model=model.strip(),
        base_url=base_url.strip(),
        api_key=api_key,
        timeout=timeout,
        structured_output=structured_output,
        classify=classify,
    )


def main(argv: Sequence[str] | None = None) -> int:
    parser = argparse.ArgumentParser(
        prog="python -m evaluation.runner",
        description="Run Zehn's multi-model bilingual evaluation suite and generate thesis reports.",
    )
    parser.add_argument(
        "--model",
        action="append",
        default=[],
        metavar="[LABEL=]MODEL@URL",
        help="Add an OpenAI-compatible model to evaluate (repeatable).",
    )
    parser.add_argument("--api-key", default=None, help="Optional Bearer API key for hosted models.")
    parser.add_argument("--timeout", type=float, default=180.0, help="Per-request timeout in seconds.")
    parser.add_argument("--no-structured-output", action="store_true", help="Disable JSON schema mode.")
    parser.add_argument("--no-classify", action="store_true", help="Skip the classification side branch.")
    parser.add_argument("--include-baselines", action="store_true", help="Include golden and adversarial replay baselines.")
    parser.add_argument("--repeats", type=int, default=1, help="Number of full repetitions per model (for consistency/determinism).")
    parser.add_argument("--dataset", type=Path, default=DEFAULT_DATASET_PATH, help="Path to benchmark JSON.")
    parser.add_argument("--out-dir", type=Path, default=Path("evaluation/out"), help="Output directory for reports.")
    args = parser.parse_args(argv)

    cases = load_benchmark_cases(args.dataset)
    specs: list[ModelSpec] = []
    if args.include_baselines or not args.model:
        specs.append(ModelSpec(label="Replay-Golden", kind="golden_replay", classify=not args.no_classify))
        specs.append(ModelSpec(label="Replay-Adversarial", kind="adversarial_replay", classify=not args.no_classify))
    for item in args.model:
        specs.append(
            _parse_model_arg(
                item,
                timeout=args.timeout,
                structured_output=not args.no_structured_output,
                classify=not args.no_classify,
                api_key=args.api_key,
            )
        )

    summaries: list[ModelEvaluationSummary] = []
    detailed: dict[str, list[dict[str, Any]]] = {}
    for spec in specs:
        print(f"[eval] Running {spec.label} ({spec.kind}, {len(cases)} cases x {args.repeats} run(s))...")
        summary, runs = evaluate_model(spec, cases, repeats=args.repeats)
        summaries.append(summary)
        detailed[spec.label] = [asdict(r) for r in runs]
        print(
            f"       F1={summary.extraction_f1:.3f} | "
            f"JSONValid={summary.json_valid_rate:.1%} | "
            f"ProvErr={summary.provider_failure_rate:.1%} | "
            f"Determ={_fmt_opt_pct(summary.exact_determinism_rate)} | "
            f"ExtFWRej={_fmt_opt_pct(summary.extraction_firewall_rejection_rate)} | "
            f"AvgLat={summary.extraction_latency_mean_ms:.1f}ms"
        )
        if summary.provider_failure_rate > 0.0:
            print(
                f"[eval] WARNING: {spec.label} had {summary.provider_failure_rate:.1%} "
                f"extraction provider failures (e.g. HTTP 404 / unreachable — verify model is loaded)."
            )

    outputs = write_evaluation_artifacts(args.out_dir, summaries, detailed, cases)
    for name, path in outputs.items():
        print(f"[eval] Wrote {name}: {path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
