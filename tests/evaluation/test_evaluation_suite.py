"""
Tests for Zehn's multi-model bilingual evaluation suite (evaluation/).
"""

import ast
import json
from pathlib import Path

from evaluation.dataset import (
    DEFAULT_DATASET_PATH,
    build_adversarial_replay_scripts,
    build_golden_replay_scripts,
    load_benchmark_cases,
)
from evaluation.metrics import (
    compute_consistency,
    normalize_text,
    percentile,
    precision_recall_f1,
    score_extraction_claims,
)
from evaluation.report import render_latex_tables, render_markdown_report, write_evaluation_artifacts
from evaluation.runner import ModelSpec, evaluate_model, main as eval_main
from tests.support.stub_llm_server import StubLLMServer, chat_completion

EVAL_DIR = Path(__file__).resolve().parents[2] / "evaluation"


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
    return modules


def test_benchmark_dataset_is_balanced_bilingual_and_well_formed():
    cases = load_benchmark_cases(DEFAULT_DATASET_PATH)

    assert len(cases) == 20
    en = [c for c in cases if c.language == "en"]
    fa = [c for c in cases if c.language == "fa"]
    assert len(en) == 10 and len(fa) == 10
    assert len({c.id for c in cases}) == len(cases)
    assert any(c.category == "zero_signal" for c in en)
    assert any(c.category == "zero_signal" for c in fa)
    assert any("\u200c" in c.text for c in fa)  # Persian ZWNJ preserved in benchmark


def test_persian_and_english_text_normalization_and_scoring():
    assert normalize_text("  سارا در شركت آكمه كار مي‌كند ") == "سارا در شرکت آکمه کار می کند"
    assert precision_recall_f1(2, 0, 0) == (1.0, 1.0, 1.0)
    assert precision_recall_f1(0, 0, 0) == (1.0, 1.0, 1.0)
    assert precision_recall_f1(1, 1, 1) == (0.5, 0.5, 0.5)
    assert percentile([10.0, 20.0, 30.0, 40.0], 50) == 25.0

    runs = {
        "c1": [frozenset({("attribute", "sara", "mood", "happy")}), frozenset({("attribute", "sara", "mood", "happy")})],
        "c2": [frozenset({("attribute", "sara", "mood", "happy")}), frozenset({("attribute", "sara", "mood", "sad")})],
    }
    det, jaccard = compute_consistency(runs)
    assert det == 0.5
    assert jaccard == 0.5


def test_golden_replay_baseline_achieves_perfect_f1_traceability_determinism_and_isolation():
    cases = load_benchmark_cases()
    spec = ModelSpec(label="Replay-Golden", kind="golden_replay", classify=True)

    summary, runs = evaluate_model(spec, cases, repeats=2)

    assert len(runs) == len(cases) * 2
    assert summary.extraction_f1 == 1.0
    assert summary.json_valid_rate == 1.0
    assert summary.provider_failure_rate == 0.0
    assert summary.per_language_f1 == {"en": 1.0, "fa": 1.0}
    assert summary.zero_signal_hallucination_rate == 0.0
    assert summary.extraction_firewall_rejection_rate == 0.0
    assert summary.provenance_traceability_rate == 1.0
    assert summary.replay_idempotency_rate == 1.0
    assert summary.classification_acceptance_rate == 1.0
    assert summary.classification_type_accuracy == 1.0
    assert summary.classification_missing_subject_rate == 0.0
    assert summary.side_branch_isolation_rate == 1.0
    assert summary.exact_determinism_rate == 1.0
    assert summary.pairwise_jaccard_consistency == 1.0


def test_unreachable_or_404_provider_reports_provider_failure_and_never_vacuous_metrics():
    cases = load_benchmark_cases()[:2]

    with StubLLMServer() as server:
        # 2 repeats x 2 cases x (2 extraction retry attempts + 1 classification call) = 12 HTTP 404s
        for _ in range(12):
            server.add_raw("model not found", status=404, content_type="text/plain")

        spec = ModelSpec(
            label="Missing-Model",
            kind="openai",
            model="missing:latest",
            base_url=server.base_url,
            timeout=5.0,
            classify=True,
        )
        summary, _ = evaluate_model(spec, cases, repeats=2)

    assert summary.provider_failure_rate == 1.0
    assert summary.classification_provider_failure_rate == 1.0
    assert summary.json_valid_rate == 0.0
    assert summary.exact_determinism_rate is None
    assert summary.pairwise_jaccard_consistency is None
    assert summary.zero_signal_hallucination_rate is None
    assert summary.provenance_traceability_rate is None
    assert summary.replay_idempotency_rate is None
    assert summary.extraction_firewall_rejection_rate is None
    assert summary.classification_acceptance_rate is None
    assert summary.side_branch_isolation_rate == 1.0

    md = render_markdown_report([summary], cases)
    tex = render_latex_tables([summary])
    assert "Executive Summary" in md
    assert "| Missing-Model | **0.000** | N/A | N/A | 0.0% | N/A |" in md
    assert "100.0%" in md
    assert "tab:zehn-executive-eval" in tex
    assert "N/A" in tex


def test_adversarial_replay_triggers_both_firewalls_while_preserving_isolation_and_provenance():
    cases = load_benchmark_cases()
    spec = ModelSpec(label="Replay-Adversarial", kind="adversarial_replay", classify=True)

    summary, _ = evaluate_model(spec, cases, repeats=1)

    assert summary.malformed_root_rate > 0.0
    assert summary.extraction_firewall_rejection_rate > 0.5
    assert summary.classification_firewall_rejection_rate == 1.0
    assert "PROVENANCE_MISMATCH" in summary.classification_drop_breakdown
    assert "SEMANTIC_RULE_VIOLATION" in summary.classification_drop_breakdown
    assert summary.provenance_traceability_rate == 1.0
    assert summary.replay_idempotency_rate == 1.0
    assert summary.side_branch_isolation_rate == 1.0


def test_live_http_evaluation_over_stub_llm_server_and_report_generation(tmp_path):
    cases = load_benchmark_cases()[:2]
    ext_steps, cls_steps = build_golden_replay_scripts(cases)

    with StubLLMServer() as server:
        for ext_claims, proposals in zip(ext_steps, cls_steps):
            server.add_json(chat_completion(json.dumps({"claims": ext_claims}, ensure_ascii=False)))
            server.add_json(chat_completion(json.dumps({"proposals": proposals}, ensure_ascii=False)))

        spec = ModelSpec(
            label="Stub-Qwen",
            kind="openai",
            model="qwen-stub",
            base_url=server.base_url,
            timeout=5.0,
            classify=True,
        )
        summary, runs = evaluate_model(spec, cases, repeats=1)
        assert len(server.requests) == 4

    assert summary.extraction_f1 == 1.0
    assert summary.classification_acceptance_rate == 1.0
    assert summary.side_branch_isolation_rate == 1.0

    outputs = write_evaluation_artifacts(tmp_path, [summary], {summary.model_label: []}, cases)
    assert outputs["json"].exists()
    assert outputs["markdown"].exists()
    assert outputs["latex"].exists()
    md = render_markdown_report([summary], cases)
    tex = render_latex_tables([summary])
    assert "Stub-Qwen" in md
    assert "\\begin{table}" in tex and "Stub-Qwen" in tex


def test_cli_main_runs_offline_baselines_and_writes_all_artifacts(tmp_path):
    rc = eval_main(["--include-baselines", "--repeats", "2", "--out-dir", str(tmp_path)])

    assert rc == 0
    assert (tmp_path / "eval_results.json").exists()
    assert (tmp_path / "THESIS_EVALUATION_REPORT.md").exists()
    assert (tmp_path / "thesis_tables.tex").exists()
    data = json.loads((tmp_path / "eval_results.json").read_text(encoding="utf-8"))
    assert [s["model_label"] for s in data["summaries"]] == ["Replay-Golden", "Replay-Adversarial"]


def test_evaluation_package_never_uses_sqlite_or_bypasses_shared_runtime():
    forbidden = (
        "sqlite3",
        "reality.repository",
        "reality.orchestrator",
        "reality.audit_store",
        "reality.providers",
        "reality.classification",
    )
    for path in EVAL_DIR.glob("*.py"):
        imported = _imported_modules(path)
        offenders = sorted(
            m for m in imported if any(m == f or m.startswith(f + ".") for f in forbidden)
        )
        assert offenders == [], f"{path.name}: {offenders}"
