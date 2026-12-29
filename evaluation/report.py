"""
evaluation/report.py

Generates academic-thesis-ready evaluation artifacts from multi-model
benchmark runs:
  * eval_results.json          - full machine-readable raw + aggregated data
  * THESIS_EVALUATION_REPORT.md - structured Markdown report with executive & detailed tables
  * thesis_tables.tex          - publication-ready LaTeX booktabs tables
  * comparison_chart.png       - optional matplotlib figure (when available)
"""

from dataclasses import asdict
from datetime import datetime, timezone
import json
from pathlib import Path
from typing import Any, Sequence

from evaluation.dataset import BenchmarkCase
from evaluation.metrics import ModelEvaluationSummary


def _pct(value: float | None, *, tex: bool = False) -> str:
    if value is None:
        return "N/A"
    suffix = "\\%" if tex else "%"
    return f"{value * 100:.1f}{suffix}"


def _num(value: float | None, digits: int = 3) -> str:
    if value is None:
        return "N/A"
    return f"{value:.{digits}f}"


def _tex_escape(text: str) -> str:
    return text.replace("_", "\\_").replace("%", "\\%")


def render_markdown_report(
    summaries: Sequence[ModelEvaluationSummary],
    cases: Sequence[BenchmarkCase],
) -> str:
    en_count = sum(1 for c in cases if c.language == "en")
    fa_count = sum(1 for c in cases if c.language == "fa")
    now = datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC")

    lines = [
        "# Zehn Multi-Model Evaluation Report",
        "",
        f"- **Generated:** {now}",
        f"- **Benchmark Dataset:** {len(cases)} sentences ({en_count} English, {fa_count} Persian)",
        "- **Evaluated Pipeline:** Real `orchestrator` → `extraction` → `Reality Engine` → `SQLite` → `SqliteAuditSink` + isolated `classification` side branch (`I-31`)",
        "- **Methodological Note:** Metrics requiring completed model responses (`Determinism`, `Hallucination`, `Firewall Reject`, `Provenance`, `Replay Idemp.`, and classification metrics) are reported as `N/A` when a provider fails (`Provider Err = 100%`) or when `repeats < 2` for determinism.",
        "",
        "## Executive Summary (Thesis Comparison Table)",
        "",
        "| Model | F1 | Determinism | Hallucination | JSON Valid | Firewall Reject | Avg Latency (ms) | Provider Err |",
        "|---|---:|---:|---:|---:|---:|---:|---:|",
    ]
    for s in summaries:
        lines.append(
            f"| {s.model_label} | **{s.extraction_f1:.3f}** | "
            f"{_pct(s.exact_determinism_rate)} | {_pct(s.zero_signal_hallucination_rate)} | "
            f"{_pct(s.json_valid_rate)} | {_pct(s.extraction_firewall_rejection_rate)} | "
            f"{s.extraction_latency_mean_ms:.1f} | {_pct(s.provider_failure_rate)} |"
        )

    lines.extend([
        "",
        "## 1. Core Extraction, Reliability & Replay Comparison",
        "",
        "| Model | Kind | Precision | Recall | F1 | JSON Valid | Malformed Root | Provider Err | Ext. Firewall Rej. | Provenance | Replay Idemp. | Entities (Frag. Clusters) |",
        "|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ])
    for s in summaries:
        lines.append(
            f"| {s.model_label} | `{s.kind}` | {s.extraction_precision:.3f} | "
            f"{s.extraction_recall:.3f} | **{s.extraction_f1:.3f}** | "
            f"{_pct(s.json_valid_rate)} | {_pct(s.malformed_root_rate)} | "
            f"{_pct(s.provider_failure_rate)} | {_pct(s.extraction_firewall_rejection_rate)} | "
            f"{_pct(s.provenance_traceability_rate)} | {_pct(s.replay_idempotency_rate)} | "
            f"{s.entity_count_total} ({s.entity_fragmentation_clusters}) |"
        )

    lines.extend([
        "",
        "## 2. Classification Side Branch & Firewall Metrics",
        "",
        "| Model | Proposal Acc. | Cls. Firewall Rej. | Cls. Prov. Err | Type Accuracy | Missing Subject | Mean Confidence | Side-Branch Isolation (I-31) | Drop Breakdown |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---|",
    ])
    for s in summaries:
        breakdown = ", ".join(f"{k}:{v}" for k, v in s.classification_drop_breakdown.items()) or "none"
        lines.append(
            f"| {s.model_label} | {_pct(s.classification_acceptance_rate)} | "
            f"{_pct(s.classification_firewall_rejection_rate)} | {_pct(s.classification_provider_failure_rate)} | "
            f"{_pct(s.classification_type_accuracy)} | {_pct(s.classification_missing_subject_rate)} | "
            f"{_num(s.classification_mean_confidence, 2)} | {_pct(s.side_branch_isolation_rate)} | `{breakdown}` |"
        )

    lines.extend([
        "",
        "## 3. Latency, Consistency & Bilingual (EN vs FA) Breakdown",
        "",
        "| Model | Ext. Avg (ms) | Ext. p50 (ms) | Ext. p95 (ms) | Cls. p50 (ms) | Repeats | Exact Determinism | Pairwise Jaccard | EN F1 | FA F1 |",
        "|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|",
    ])
    for s in summaries:
        lines.append(
            f"| {s.model_label} | {s.extraction_latency_mean_ms:.1f} | "
            f"{s.extraction_latency_p50_ms:.1f} | {s.extraction_latency_p95_ms:.1f} | "
            f"{s.classification_latency_p50_ms:.1f} | {s.repeats} | "
            f"{_pct(s.exact_determinism_rate)} | {_num(s.pairwise_jaccard_consistency, 3)} | "
            f"{s.per_language_f1.get('en', 0.0):.3f} | {s.per_language_f1.get('fa', 0.0):.3f} |"
        )

    lines.append("")
    return "\n".join(lines)


def render_latex_tables(summaries: Sequence[ModelEvaluationSummary]) -> str:
    rows_exec = []
    rows_ext = []
    rows_cls = []
    for s in summaries:
        label = _tex_escape(s.model_label)
        rows_exec.append(
            f"    {label} & {s.extraction_f1:.3f} & "
            f"{_pct(s.exact_determinism_rate, tex=True)} & "
            f"{_pct(s.zero_signal_hallucination_rate, tex=True)} & "
            f"{_pct(s.json_valid_rate, tex=True)} & "
            f"{_pct(s.extraction_firewall_rejection_rate, tex=True)} & "
            f"{s.extraction_latency_mean_ms:.1f} & "
            f"{_pct(s.provider_failure_rate, tex=True)} \\\\"
        )
        rows_ext.append(
            f"    {label} & {s.extraction_precision:.3f} & {s.extraction_recall:.3f} & "
            f"{s.extraction_f1:.3f} & {s.per_language_f1.get('en', 0.0):.3f} & "
            f"{s.per_language_f1.get('fa', 0.0):.3f} & "
            f"{_pct(s.extraction_firewall_rejection_rate, tex=True)} & "
            f"{_pct(s.provider_failure_rate, tex=True)} & "
            f"{s.extraction_latency_p50_ms:.1f} \\\\"
        )
        rows_cls.append(
            f"    {label} & {_pct(s.classification_acceptance_rate, tex=True)} & "
            f"{_pct(s.classification_firewall_rejection_rate, tex=True)} & "
            f"{_pct(s.classification_type_accuracy, tex=True)} & "
            f"{_pct(s.classification_missing_subject_rate, tex=True)} & "
            f"{_pct(s.exact_determinism_rate, tex=True)} & "
            f"{_pct(s.side_branch_isolation_rate, tex=True)} \\\\"
        )

    return "\n".join([
        "% Auto-generated by evaluation/report.py — requires \\usepackage{booktabs}",
        "\\begin{table}[htbp]",
        "  \\centering",
        "  \\caption{Unified Multi-Model Benchmark Summary across Zehn's Reality Pipeline}",
        "  \\label{tab:zehn-executive-eval}",
        "  \\begin{tabular}{lrrrrrrr}",
        "    \\toprule",
        "    Model & F1 & Determ. & Halluc. & JSON Valid & FW Rej. & Avg Lat. (ms) & Prov. Err \\\\",
        "    \\midrule",
        *rows_exec,
        "    \\bottomrule",
        "  \\end{tabular}",
        "\\end{table}",
        "",
        "\\begin{table}[htbp]",
        "  \\centering",
        "  \\caption{Extraction Quality, Bilingual F1, Firewall Rejection, and Median Latency across Models}",
        "  \\label{tab:zehn-extraction-eval}",
        "  \\begin{tabular}{lrrrrrrrr}",
        "    \\toprule",
        "    Model & Prec. & Rec. & F1 & EN F1 & FA F1 & FW Rej. & Prov. Err & p50 (ms) \\\\",
        "    \\midrule",
        *rows_ext,
        "    \\bottomrule",
        "  \\end{tabular}",
        "\\end{table}",
        "",
        "\\begin{table}[htbp]",
        "  \\centering",
        "  \\caption{Classification Side-Branch Quality, Determinism, and Isolation (I-31)}",
        "  \\label{tab:zehn-classification-eval}",
        "  \\begin{tabular}{lrrrrrr}",
        "    \\toprule",
        "    Model & Accept & FW Rej. & Type Acc. & No-Subj. & Determ. & Isolation \\\\",
        "    \\midrule",
        *rows_cls,
        "    \\bottomrule",
        "  \\end{tabular}",
        "\\end{table}",
        "",
    ])


def _try_render_chart(out_path: Path, summaries: Sequence[ModelEvaluationSummary]) -> Path | None:
    if not summaries:
        return None
    try:
        import matplotlib

        matplotlib.use("Agg")
        import matplotlib.pyplot as plt
    except Exception:
        return None

    labels = [
        f"{s.model_label}\n(PROV ERR)" if s.provider_failure_rate >= 1.0 else s.model_label
        for s in summaries
    ]
    x = list(range(len(labels)))
    width = 0.25

    fig, axes = plt.subplots(1, 2, figsize=(12, 4.6))

    # Panel 1: Extraction F1 (Overall, EN, FA)
    axes[0].bar([i - width for i in x], [s.extraction_f1 for s in summaries], width, label="Overall F1")
    axes[0].bar(x, [s.per_language_f1.get("en", 0.0) for s in summaries], width, label="EN F1")
    axes[0].bar([i + width for i in x], [s.per_language_f1.get("fa", 0.0) for s in summaries], width, label="FA F1")
    axes[0].set_ylim(0, 1.22)
    axes[0].set_xticks(x)
    axes[0].set_xticklabels(labels, rotation=15, ha="right")
    axes[0].set_ylabel("F1 Score")
    axes[0].set_title("Extraction F1 (Overall / EN / FA)")
    axes[0].legend(loc="upper right", ncol=3, fontsize=8)
    axes[0].grid(axis="y", alpha=0.3)

    # Panel 2: Firewall Rejection Rates & Side-Branch Acceptance
    axes[1].bar(
        [i - width for i in x],
        [s.extraction_firewall_rejection_rate or 0.0 for s in summaries],
        width,
        label="Ext. FW Rej.",
    )
    axes[1].bar(
        x,
        [s.classification_firewall_rejection_rate or 0.0 for s in summaries],
        width,
        label="Cls. FW Rej.",
    )
    axes[1].bar(
        [i + width for i in x],
        [s.classification_acceptance_rate or 0.0 for s in summaries],
        width,
        label="Cls. Accepted",
    )
    axes[1].set_ylim(0, 1.22)
    axes[1].set_xticks(x)
    axes[1].set_xticklabels(labels, rotation=15, ha="right")
    axes[1].set_ylabel("Rate")
    axes[1].set_title("Semantic Firewall & Classification Rates")
    axes[1].legend(loc="upper right", ncol=3, fontsize=8)
    axes[1].grid(axis="y", alpha=0.3)

    for i, s in enumerate(summaries):
        if s.provider_failure_rate >= 1.0:
            axes[0].text(i, 0.05, "N/A\n(100% Err)", ha="center", va="bottom", color="#b91c1c", fontsize=8, fontweight="bold")
            axes[1].text(i, 0.05, "N/A\n(100% Err)", ha="center", va="bottom", color="#b91c1c", fontsize=8, fontweight="bold")

    fig.tight_layout()
    fig.savefig(out_path, dpi=150)
    plt.close(fig)
    return out_path


def write_evaluation_artifacts(
    out_dir: Path,
    summaries: Sequence[ModelEvaluationSummary],
    detailed_runs: dict[str, list[dict[str, Any]]],
    cases: Sequence[BenchmarkCase],
) -> dict[str, Path]:
    out_dir.mkdir(parents=True, exist_ok=True)
    outputs: dict[str, Path] = {}

    json_path = out_dir / "eval_results.json"
    json_path.write_text(
        json.dumps(
            {
                "generated_at": datetime.now(timezone.utc).isoformat(),
                "dataset_size": len(cases),
                "summaries": [asdict(s) for s in summaries],
                "detailed_runs": detailed_runs,
            },
            indent=2,
            ensure_ascii=False,
        ),
        encoding="utf-8",
    )
    outputs["json"] = json_path

    md_path = out_dir / "THESIS_EVALUATION_REPORT.md"
    md_path.write_text(render_markdown_report(summaries, cases), encoding="utf-8")
    outputs["markdown"] = md_path

    tex_path = out_dir / "thesis_tables.tex"
    tex_path.write_text(render_latex_tables(summaries), encoding="utf-8")
    outputs["latex"] = tex_path

    chart_path = _try_render_chart(out_dir / "comparison_chart.png", summaries)
    if chart_path is not None:
        outputs["chart"] = chart_path

    return outputs
