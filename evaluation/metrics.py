"""
evaluation/metrics.py

Pure scoring, normalization, latency statistics, multi-run consistency, and
aggregation functions for Zehn's multi-model evaluation suite.

Scientific guardrails:
  * Metrics that require completed model responses (determinism, Jaccard
    consistency, zero-signal hallucination, firewall rejection, provenance,
    replay idempotency, classification quality) return ``None`` (rendered as
    ``N/A``) when a provider fails (e.g. HTTP 404 / unreachable) rather than
    reporting vacuous ``100.0%`` or ``0.0%`` scores.
  * Determinism and pairwise Jaccard require at least 2 completed runs per
    case; single-run evaluations report ``None`` (``N/A``).
"""

from collections import Counter
from dataclasses import dataclass, field
import math
from typing import Any, Sequence

from evaluation.dataset import BenchmarkCase, ExpectedClaim


def normalize_text(text: str) -> str:
    """Normalize English and Persian text for soft semantic evaluation matching."""
    cleaned = text.strip().lower()
    # Unify Arabic/Persian Kaf and Yeh and strip ZWNJ/tatweel for matching only.
    cleaned = (
        cleaned.replace("\u064a", "\u06cc")  # Arabic yeh -> Persian yeh
        .replace("\u0643", "\u06a9")  # Arabic kaf -> Persian kaf
        .replace("\u200c", " ")  # ZWNJ -> space for token containment
        .replace("\u0640", "")  # tatweel
    )
    return " ".join(cleaned.split())


def _matches_any(haystack: str, terms: tuple[str, ...]) -> bool:
    norm_haystack = normalize_text(haystack)
    return any(normalize_text(term) in norm_haystack for term in terms)


def claim_matches_expected(actual: dict[str, Any], expected: ExpectedClaim) -> bool:
    """
    Soft semantic match between an accepted Assertion dictionary and an
    ExpectedClaim: requires matching assertion_type plus normalized substring
    containment on subject and object (or object/predicate for flexible
    attribute phrasing).
    """
    if actual.get("assertion_type") != expected.assertion_type:
        return False
    subj_ok = _matches_any(str(actual.get("subject", "")), expected.subject_terms)
    obj_ok = _matches_any(str(actual.get("object", "")), expected.object_terms)
    pred_or_obj_ok = obj_ok or _matches_any(
        str(actual.get("predicate", "")), expected.object_terms
    )
    return subj_ok and pred_or_obj_ok


def score_extraction_claims(
    actual_claims: Sequence[dict[str, Any]],
    expected_claims: Sequence[ExpectedClaim],
) -> tuple[int, int, int]:
    """Return (true_positives, false_positives, false_negatives) using 1-to-1 greedy matching."""
    matched_expected: set[int] = set()
    tp = 0
    for actual in actual_claims:
        for idx, exp in enumerate(expected_claims):
            if idx not in matched_expected and claim_matches_expected(actual, exp):
                matched_expected.add(idx)
                tp += 1
                break
    fp = len(actual_claims) - tp
    fn = len(expected_claims) - tp
    return tp, fp, fn


def precision_recall_f1(tp: int, fp: int, fn: int) -> tuple[float, float, float]:
    precision = tp / (tp + fp) if (tp + fp) > 0 else (1.0 if fn == 0 else 0.0)
    recall = tp / (tp + fn) if (tp + fn) > 0 else (1.0 if fp == 0 else 0.0)
    f1 = (2 * precision * recall / (precision + recall)) if (precision + recall) > 0 else 0.0
    return precision, recall, f1


def percentile(values: Sequence[float], p: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    if len(ordered) == 1:
        return float(ordered[0])
    rank = (p / 100.0) * (len(ordered) - 1)
    low = math.floor(rank)
    high = math.ceil(rank)
    if low == high:
        return float(ordered[low])
    weight = rank - low
    return float(ordered[low] * (1.0 - weight) + ordered[high] * weight)


def canonical_claim_signature(claim: dict[str, Any]) -> tuple[str, str, str, str]:
    return (
        normalize_text(str(claim.get("assertion_type", ""))),
        normalize_text(str(claim.get("subject", ""))),
        normalize_text(str(claim.get("predicate", ""))),
        normalize_text(str(claim.get("object", ""))),
    )


def compute_consistency(
    runs_per_case: dict[str, list[frozenset[tuple[str, str, str, str]]]]
) -> tuple[float | None, float | None]:
    """
    Given repeated completed runs per case, return:
      - exact_determinism_rate: fraction of cases with identical claim sets across all runs
      - mean_pairwise_jaccard: mean pairwise Jaccard similarity across all repeated pairs

    Returns ``(None, None)`` when no case has at least 2 completed runs.
    """
    if not runs_per_case:
        return None, None

    exact_matches = 0
    eligible_cases = 0
    jaccard_scores: list[float] = []

    for run_sets in runs_per_case.values():
        if len(run_sets) < 2:
            continue
        eligible_cases += 1
        if all(s == run_sets[0] for s in run_sets[1:]):
            exact_matches += 1
        for i in range(len(run_sets)):
            for j in range(i + 1, len(run_sets)):
                a, b = run_sets[i], run_sets[j]
                union = a | b
                jaccard_scores.append(1.0 if not union else len(a & b) / len(union))

    if eligible_cases == 0:
        return None, None

    return (
        exact_matches / eligible_cases,
        sum(jaccard_scores) / len(jaccard_scores) if jaccard_scores else None,
    )


@dataclass
class CaseRunResult:
    case_id: str
    language: str
    category: str
    run_index: int
    extraction_latency_ms: float
    extraction_status: str  # "ok" | "malformed" | "provider_error" | "internal_error"
    extraction_error_type: str | None
    accepted_claims: list[dict[str, Any]]
    normalization_drops: int
    validation_drops: int
    provider_attempts: int
    tp: int
    fp: int
    fn: int
    zero_signal_hallucination: bool
    traceable_relationships: int
    total_relationships: int
    replay_idempotent: bool
    classification_ran: bool = False
    classification_latency_ms: float = 0.0
    classification_status: str = "skipped"  # "ok" | "isolated_error" | "skipped"
    classification_error_type: str | None = None
    classification_accepted: int = 0
    classification_dropped: int = 0
    classification_drop_codes: list[str] = field(default_factory=list)
    classification_semantic_types: list[str] = field(default_factory=list)
    classification_type_matched: bool | None = None
    classification_missing_subjects: int = 0
    classification_confidences: list[float] = field(default_factory=list)
    side_branch_isolated: bool = True


@dataclass
class ModelEvaluationSummary:
    model_label: str
    kind: str
    total_cases: int
    repeats: int
    # Extraction quality
    extraction_tp: int
    extraction_fp: int
    extraction_fn: int
    extraction_precision: float
    extraction_recall: float
    extraction_f1: float
    json_valid_rate: float
    zero_signal_hallucination_rate: float | None
    provenance_traceability_rate: float | None
    replay_idempotency_rate: float | None
    entity_count_total: int
    entity_fragmentation_clusters: int
    # Firewall & reliability
    malformed_root_rate: float
    provider_failure_rate: float
    classification_provider_failure_rate: float
    extraction_firewall_rejection_rate: float | None
    total_normalization_drops: int
    total_validation_drops: int
    # Classification quality
    classification_acceptance_rate: float | None
    classification_firewall_rejection_rate: float | None
    classification_type_accuracy: float | None
    classification_missing_subject_rate: float | None
    classification_mean_confidence: float | None
    classification_drop_breakdown: dict[str, int]
    side_branch_isolation_rate: float | None
    # Latency (ms)
    extraction_latency_mean_ms: float
    extraction_latency_p50_ms: float
    extraction_latency_p95_ms: float
    classification_latency_mean_ms: float
    classification_latency_p50_ms: float
    classification_latency_p95_ms: float
    # Consistency & determinism (None when repeats < 2 or no completed runs)
    exact_determinism_rate: float | None
    pairwise_jaccard_consistency: float | None
    # Language split (en vs fa)
    per_language_f1: dict[str, float]
    per_language_firewall_rejection: dict[str, float | None]


def aggregate_model_results(
    *,
    model_label: str,
    kind: str,
    cases: Sequence[BenchmarkCase],
    results: Sequence[CaseRunResult],
    repeats: int,
    entity_count_total: int,
    entity_fragmentation_clusters: int,
) -> ModelEvaluationSummary:
    total_runs = len(results)
    ok_runs = [r for r in results if r.extraction_status == "ok"]
    answered_runs = [r for r in results if r.extraction_status in ("ok", "malformed")]

    tp = sum(r.tp for r in results)
    fp = sum(r.fp for r in results)
    fn = sum(r.fn for r in results)
    prec, rec, f1 = precision_recall_f1(tp, fp, fn)

    json_valid_rate = len(ok_runs) / total_runs if total_runs else 0.0

    # Zero-signal hallucination is only meaningful over completed runs.
    zero_cases = [r for r in ok_runs if r.category == "zero_signal"]
    zero_hall_rate: float | None = (
        sum(1 for r in zero_cases if r.zero_signal_hallucination) / len(zero_cases)
        if zero_cases
        else None
    )

    total_rels = sum(r.total_relationships for r in ok_runs)
    traceable_rels = sum(r.traceable_relationships for r in ok_runs)
    if total_rels > 0:
        trace_rate: float | None = traceable_rels / total_rels
    elif ok_runs:
        trace_rate = 1.0
    else:
        trace_rate = None

    replay_rate: float | None = (
        sum(1 for r in ok_runs if r.replay_idempotent) / len(ok_runs)
        if ok_runs
        else None
    )

    malformed = sum(1 for r in results if r.extraction_status == "malformed")
    prov_fail = sum(1 for r in results if r.extraction_status == "provider_error")
    norm_drops = sum(r.normalization_drops for r in results)
    val_drops = sum(r.validation_drops for r in results)
    total_accepted_claims = sum(len(r.accepted_claims) for r in ok_runs)
    total_ext_items = total_accepted_claims + norm_drops + val_drops
    if not answered_runs:
        ext_fw_rej_rate: float | None = None
    elif total_ext_items > 0:
        ext_fw_rej_rate = (norm_drops + val_drops) / total_ext_items
    else:
        ext_fw_rej_rate = 0.0

    cls_runs = [r for r in results if r.classification_ran]
    cls_ok_runs = [r for r in cls_runs if r.classification_status == "ok"]
    cls_err_runs = [r for r in cls_runs if r.classification_status == "isolated_error"]
    cls_prov_fail_rate = len(cls_err_runs) / len(cls_runs) if cls_runs else 0.0

    cls_accepted = sum(r.classification_accepted for r in cls_ok_runs)
    cls_dropped = sum(r.classification_dropped for r in cls_ok_runs)
    cls_total_items = cls_accepted + cls_dropped
    if not cls_ok_runs:
        cls_acc_rate: float | None = None
        cls_rej_rate: float | None = None
        cls_type_acc: float | None = None
        missing_subj_rate: float | None = None
        mean_conf: float | None = None
    else:
        cls_acc_rate = cls_accepted / cls_total_items if cls_total_items > 0 else 0.0
        cls_rej_rate = cls_dropped / cls_total_items if cls_total_items > 0 else 0.0
        type_checks = [
            r.classification_type_matched
            for r in cls_ok_runs
            if r.classification_type_matched is not None
        ]
        cls_type_acc = (
            sum(1 for ok in type_checks if ok) / len(type_checks) if type_checks else None
        )
        missing_subj = sum(r.classification_missing_subjects for r in cls_ok_runs)
        missing_subj_rate = missing_subj / cls_accepted if cls_accepted > 0 else 0.0
        all_confs = [c for r in cls_ok_runs for c in r.classification_confidences]
        mean_conf = sum(all_confs) / len(all_confs) if all_confs else None

    drop_codes = Counter(code for r in cls_ok_runs for code in r.classification_drop_codes)
    isolation_rate: float | None = (
        sum(1 for r in cls_runs if r.side_branch_isolated) / len(cls_runs)
        if cls_runs
        else None
    )

    ext_lats = [r.extraction_latency_ms for r in results]
    cls_lats = [r.classification_latency_ms for r in cls_runs]

    # Determinism / Jaccard ONLY over answered runs (never vacuous 100% on HTTP 404).
    runs_by_case: dict[str, list[frozenset[tuple[str, str, str, str]]]] = {}
    for r in answered_runs:
        sig_set = frozenset(canonical_claim_signature(c) for c in r.accepted_claims)
        runs_by_case.setdefault(r.case_id, []).append(sig_set)
    det_rate, jaccard = compute_consistency(runs_by_case)

    per_lang_f1: dict[str, float] = {}
    per_lang_fw: dict[str, float | None] = {}
    for lang in sorted({c.language for c in cases}):
        lang_runs = [r for r in results if r.language == lang]
        lang_answered = [r for r in lang_runs if r.extraction_status in ("ok", "malformed")]
        l_tp = sum(r.tp for r in lang_runs)
        l_fp = sum(r.fp for r in lang_runs)
        l_fn = sum(r.fn for r in lang_runs)
        _, _, l_f1 = precision_recall_f1(l_tp, l_fp, l_fn)
        per_lang_f1[lang] = l_f1

        if not lang_answered:
            per_lang_fw[lang] = None
        else:
            l_drops = sum(r.normalization_drops + r.validation_drops for r in lang_answered)
            l_items = l_drops + sum(len(r.accepted_claims) for r in lang_answered)
            per_lang_fw[lang] = l_drops / l_items if l_items > 0 else 0.0

    return ModelEvaluationSummary(
        model_label=model_label,
        kind=kind,
        total_cases=len(cases),
        repeats=repeats,
        extraction_tp=tp,
        extraction_fp=fp,
        extraction_fn=fn,
        extraction_precision=prec,
        extraction_recall=rec,
        extraction_f1=f1,
        json_valid_rate=json_valid_rate,
        zero_signal_hallucination_rate=zero_hall_rate,
        provenance_traceability_rate=trace_rate,
        replay_idempotency_rate=replay_rate,
        entity_count_total=entity_count_total,
        entity_fragmentation_clusters=entity_fragmentation_clusters,
        malformed_root_rate=malformed / total_runs if total_runs else 0.0,
        provider_failure_rate=prov_fail / total_runs if total_runs else 0.0,
        classification_provider_failure_rate=cls_prov_fail_rate,
        extraction_firewall_rejection_rate=ext_fw_rej_rate,
        total_normalization_drops=norm_drops,
        total_validation_drops=val_drops,
        classification_acceptance_rate=cls_acc_rate,
        classification_firewall_rejection_rate=cls_rej_rate,
        classification_type_accuracy=cls_type_acc,
        classification_missing_subject_rate=missing_subj_rate,
        classification_mean_confidence=mean_conf,
        classification_drop_breakdown=dict(sorted(drop_codes.items())),
        side_branch_isolation_rate=isolation_rate,
        extraction_latency_mean_ms=sum(ext_lats) / len(ext_lats) if ext_lats else 0.0,
        extraction_latency_p50_ms=percentile(ext_lats, 50),
        extraction_latency_p95_ms=percentile(ext_lats, 95),
        classification_latency_mean_ms=sum(cls_lats) / len(cls_lats) if cls_lats else 0.0,
        classification_latency_p50_ms=percentile(cls_lats, 50),
        classification_latency_p95_ms=percentile(cls_lats, 95),
        exact_determinism_rate=det_rate,
        pairwise_jaccard_consistency=jaccard,
        per_language_f1=per_lang_f1,
        per_language_firewall_rejection=per_lang_fw,
    )
