# Zehn Multi-Model Evaluation Report

- **Generated:** 2026-12-28 22:36 UTC
- **Benchmark Dataset:** 20 sentences (10 English, 10 Persian)
- **Evaluated Pipeline:** Real `orchestrator` → `extraction` → `Reality Engine` → `SQLite` → `SqliteAuditSink` + isolated `classification` side branch (`I-31`)
- **Methodological Note:** Metrics requiring completed model responses (`Determinism`, `Hallucination`, `Firewall Reject`, `Provenance`, `Replay Idemp.`, and classification metrics) are reported as `N/A` when a provider fails (`Provider Err = 100%`) or when `repeats < 2` for determinism.

## Executive Summary (Thesis Comparison Table)

| Model | F1 | Determinism | Hallucination | JSON Valid | Firewall Reject | Avg Latency (ms) | Provider Err |
|---|---:|---:|---:|---:|---:|---:|---:|
| Replay-Golden | **1.000** | 100.0% | 0.0% | 100.0% | 0.0% | 6.8 | 0.0% |
| Replay-Adversarial | **0.087** | 100.0% | 33.3% | 75.0% | 87.5% | 9.2 | 0.0% |
| gemma3-4b | **0.530** | 50.0% | 58.3% | 100.0% | 0.0% | 1727.2 | 0.0% |
| qwen-local | **0.400** | 20.0% | 66.7% | 100.0% | 1.2% | 3224.4 | 0.0% |
| qwen3-4b | **0.500** | 50.0% | 0.0% | 95.0% | 0.0% | 74274.2 | 5.0% |

## 1. Core Extraction, Reliability & Replay Comparison

| Model | Kind | Precision | Recall | F1 | JSON Valid | Malformed Root | Provider Err | Ext. Firewall Rej. | Provenance | Replay Idemp. | Entities (Frag. Clusters) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Replay-Golden | `golden_replay` | 1.000 | 1.000 | **1.000** | 100.0% | 0.0% | 0.0% | 0.0% | 100.0% | 100.0% | 16 (0) |
| Replay-Adversarial | `adversarial_replay` | 0.200 | 0.056 | **0.087** | 75.0% | 25.0% | 0.0% | 87.5% | 100.0% | 100.0% | 1 (0) |
| gemma3-4b | `openai` | 0.449 | 0.648 | **0.530** | 100.0% | 0.0% | 0.0% | 0.0% | 100.0% | 100.0% | 17 (0) |
| qwen-local | `openai` | 0.333 | 0.500 | **0.400** | 100.0% | 0.0% | 0.0% | 1.2% | 100.0% | 100.0% | 26 (0) |
| qwen3-4b | `openai` | 0.500 | 0.500 | **0.500** | 95.0% | 0.0% | 5.0% | 0.0% | 100.0% | 100.0% | 20 (0) |

## 2. Classification Side Branch & Firewall Metrics

| Model | Proposal Acc. | Cls. Firewall Rej. | Cls. Prov. Err | Type Accuracy | Missing Subject | Mean Confidence | Side-Branch Isolation (I-31) | Drop Breakdown |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| Replay-Golden | 100.0% | 0.0% | 0.0% | 100.0% | 0.0% | 0.90 | 100.0% | `none` |
| Replay-Adversarial | 0.0% | 100.0% | 0.0% | 0.0% | 0.0% | N/A | 100.0% | `INVALID_ROOT_TYPE:15, NULL_OUTPUT:15, PROVENANCE_MISMATCH:27, SCHEMA_VIOLATION:30, SEMANTIC_RULE_VIOLATION:3` |
| gemma3-4b | 90.5% | 9.5% | 0.0% | 89.6% | 100.0% | 0.92 | 100.0% | `SCHEMA_VIOLATION:2, SEMANTIC_RULE_VIOLATION:15` |
| qwen-local | 90.7% | 9.3% | 0.0% | 81.2% | 100.0% | 0.86 | 100.0% | `SEMANTIC_RULE_VIOLATION:8` |
| qwen3-4b | 81.8% | 18.2% | 3.3% | 89.1% | 92.6% | 0.94 | 100.0% | `SEMANTIC_RULE_VIOLATION:12` |

## 3. Latency, Consistency & Bilingual (EN vs FA) Breakdown

| Model | Ext. Avg (ms) | Ext. p50 (ms) | Ext. p95 (ms) | Cls. p50 (ms) | Repeats | Exact Determinism | Pairwise Jaccard | EN F1 | FA F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| Replay-Golden | 6.8 | 6.8 | 10.1 | 0.1 | 3 | 100.0% | 1.000 | 1.000 | 1.000 |
| Replay-Adversarial | 9.2 | 9.2 | 12.6 | 0.2 | 3 | 100.0% | 1.000 | 0.167 | 0.000 |
| gemma3-4b | 1727.2 | 1493.0 | 2485.7 | 5578.6 | 3 | 50.0% | 0.647 | 0.554 | 0.507 |
| qwen-local | 3224.4 | 2655.2 | 5289.6 | 4568.7 | 3 | 20.0% | 0.269 | 0.431 | 0.371 |
| qwen3-4b | 74274.2 | 75428.4 | 155694.1 | 65857.4 | 3 | 50.0% | 0.691 | 0.536 | 0.462 |
