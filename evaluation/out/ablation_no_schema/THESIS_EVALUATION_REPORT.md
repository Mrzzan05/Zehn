# Zehn Multi-Model Evaluation Report

- **Generated:** 2026-12-28 22:47 UTC
- **Benchmark Dataset:** 20 sentences (10 English, 10 Persian)
- **Evaluated Pipeline:** Real `orchestrator` → `extraction` → `Reality Engine` → `SQLite` → `SqliteAuditSink` + isolated `classification` side branch (`I-31`)
- **Methodological Note:** Metrics requiring completed model responses (`Determinism`, `Hallucination`, `Firewall Reject`, `Provenance`, `Replay Idemp.`, and classification metrics) are reported as `N/A` when a provider fails (`Provider Err = 100%`) or when `repeats < 2` for determinism.

## Executive Summary (Thesis Comparison Table)

| Model | F1 | Determinism | Hallucination | JSON Valid | Firewall Reject | Avg Latency (ms) | Provider Err |
|---|---:|---:|---:|---:|---:|---:|---:|
| gemma3-4b-no-schema | **0.195** | 85.0% | N/A | 20.0% | 87.5% | 1656.8 | 0.0% |
| qwen-local-no-schema | **0.324** | 30.0% | 50.0% | 100.0% | 36.0% | 3001.8 | 0.0% |

## 1. Core Extraction, Reliability & Replay Comparison

| Model | Kind | Precision | Recall | F1 | JSON Valid | Malformed Root | Provider Err | Ext. Firewall Rej. | Provenance | Replay Idemp. | Entities (Frag. Clusters) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| gemma3-4b-no-schema | `openai` | 0.800 | 0.111 | **0.195** | 20.0% | 80.0% | 0.0% | 87.5% | 100.0% | 100.0% | 3 (0) |
| qwen-local-no-schema | `openai` | 0.344 | 0.306 | **0.324** | 100.0% | 0.0% | 0.0% | 36.0% | 100.0% | 100.0% | 20 (0) |

## 2. Classification Side Branch & Firewall Metrics

| Model | Proposal Acc. | Cls. Firewall Rej. | Cls. Prov. Err | Type Accuracy | Missing Subject | Mean Confidence | Side-Branch Isolation (I-31) | Drop Breakdown |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| gemma3-4b-no-schema | 0.0% | 100.0% | 0.0% | 0.0% | 0.0% | N/A | 100.0% | `INVALID_ROOT_TYPE:40` |
| qwen-local-no-schema | 0.0% | 100.0% | 0.0% | 0.0% | 0.0% | N/A | 100.0% | `INVALID_ROOT_TYPE:4, SCHEMA_VIOLATION:49` |

## 3. Latency, Consistency & Bilingual (EN vs FA) Breakdown

| Model | Ext. Avg (ms) | Ext. p50 (ms) | Ext. p95 (ms) | Cls. p50 (ms) | Repeats | Exact Determinism | Pairwise Jaccard | EN F1 | FA F1 |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| gemma3-4b-no-schema | 1656.8 | 1247.3 | 2239.8 | 2308.7 | 2 | 85.0% | 0.850 | 0.000 | 0.348 |
| qwen-local-no-schema | 3001.8 | 2501.8 | 6455.6 | 4186.0 | 2 | 30.0% | 0.317 | 0.432 | 0.194 |
