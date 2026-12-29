# Local & Cloud LLM Selection Guide for Zehn (RTX 4050 Laptop / 16 GB RAM)

## Target Hardware Profile

- **GPU:** NVIDIA GeForce RTX 4050 Laptop GPU — **6,141 MiB total VRAM (~5.1 GB usable** after Windows 11 desktop compositor overhead)
- **System RAM:** 16 GB
- **OS & Runtimes:** Windows 11, Ollama (`http://127.0.0.1:11434/v1`), LM Studio (`http://127.0.0.1:1234/v1`)

## Key Hardware Constraint

For fast, reliable interactive extraction and thesis demos, the quantized weights **plus KV cache (2K–4K context)** should fit completely inside **~5.1 GB VRAM**. Models that spill into system RAM drop from 40–90 tok/s down to 2–8 tok/s, while oversized 30B MoE models (such as `qwen3-30b-a3b-thinking-2507` at Q4) require ~18 GB RAM and multi-minute latency — acceptable only for slow offline batch experiments, not live demos.

---

## Recommended Local Models (Ranked for Zehn)

| Priority | Model | Quant | Est. VRAM (4K ctx) | Role in Zehn Thesis Evaluation | Strengths & Trade-offs |
|---|---|---|---:|---|---|
| **1 (Best Overall Live Demo)** | **`qwen3:4b`** (or `qwen3.5:4b`) | `Q4_K_M` / `Q5_K_M` | ~3.0–3.6 GB | Primary interactive extraction & classification model | 100% GPU fit with headroom; strong Persian (Farsi) + English tokenization; native structured JSON / grammar compliance; fast on RTX 4050; supports thinking & non-thinking modes. |
| **2 (Best Single-GPU Accuracy)** | **`qwen3:8b`** | `Q4_K_M` (or `Q3_K_M`) | ~4.6–5.3 GB | Higher-intelligence local reasoning & Persian benchmark | Noticeably stronger Persian syntax, multi-claim decomposition, and subject inclusion than 4B/older 7B; keep context capped at `2048–4096` to avoid CPU spill on 6 GB VRAM. |
| **3 (Prior-Gen Baseline)** | **`qwen2.5:7b`** | `Q4_K_M` | ~4.9 GB | Generational comparison baseline (`Qwen2.5` vs `Qwen3`) | Solid multilingual baseline; useful in the thesis to quantify how much newer alignment reduces firewall drops and missing subjects. |
| **4 (Cross-Family Baseline)** | **`gemma3:4b`** | `Q4_K_M` | ~3.2 GB | Cross-family comparison (Google Gemma vs Alibaba Qwen) | Fits easily in 6 GB VRAM; 140+ languages; valuable to test schema adherence & Persian stability outside the Qwen family. |
| **5 (Optional Cloud Gold Reference)** | **`gemini-2.5-flash`** / **`gpt-4o-mini`** | Hosted API (`--api-key`) | 0 GB local | Upper-bound cloud reference in multi-model tables | Provides an upper-bound F1 and semantic-classification ceiling against local 4B–8B models using the exact same `OpenAICompatibleProvider`. |

---

## Empirical Findings on This Hardware (3-Repeat Bilingual Benchmark)

Real execution on the target laptop (RTX 4050 6 GB VRAM, Ollama `0.34.4`, `num_ctx=4096`, 20 EN+FA sentences × 3 repeats = 120 LLM calls per model) revealed a clear **Accuracy / Hallucination vs Latency** trade-off that updated our initial assumptions:

| Model | VRAM / Placement (`ollama ps`) | Extraction F1 (EN / FA) | Zero-Signal Hallucination | JSON Valid | Ext. p50 Latency | Cls. FW Rej. | Provider Err | Practical Role |
|---|---|---:|---:|---:|---:|---:|---:|---|
| **`gemma3:4b`** | 3.4 GB (**100% GPU**) | **0.530** (0.554 / 0.507) | 58.3% | **100.0%** | **1.49 s** | 9.5% | **0.0%** | **Recommended Live Defense Demo model** (fast, stable, highest overall F1 & EN/FA balance) |
| **`qwen3:4b` (default thinking)** | 3.2 GB (**100% GPU**) | 0.500 (0.536 / 0.462) | **0.0%** | 95.0% | 75.4 s | **18.2%** | 5.0% | **Zero-hallucination reasoning comparison** (best precision `0.500` & Jaccard `0.691`, but default thinking burns 700–3,100 tokens/call and hit 2 token-budget `ProviderInvalidResponse` + 1 `ProviderTimeout` — too slow for live 5-min demos) |
| **`qwen-local:latest` (7B)** | 5.1 GB (**18% CPU / 82% GPU spill**) | 0.400 (0.431 / 0.371) | 66.7% | 100.0% | 2.66 s | 9.3% | 0.0% | **Prior-gen baseline** — empirically demonstrates VRAM spill penalty and low determinism (`20.0%`) |

*(See [THESIS_EVALUATION_REPORT.md](../../evaluation/out/THESIS_EVALUATION_REPORT.md) and [thesis_tables.tex](../../evaluation/out/thesis_tables.tex) for complete multi-model tables and charts.)*

### Structured-Output Ablation (`--no-structured-output`, 2 Repeats)

Disabling Zehn's derived `json_schema` grammar constraints (`evaluation/out/ablation_no_schema/THESIS_EVALUATION_REPORT.md`) empirically demonstrates both the value of `T2.3`/`T3.2` derived schemas and Defense-in-Depth protection by Zehn's Extraction & Classification Firewalls:

| Model | Schema Mode | Extraction F1 | JSON Valid | Malformed Root | Ext. FW Rej. | Cls. FW Rej. | Provenance / Isolation |
|---|---|---:|---:|---:|---:|---:|---:|
| `gemma3:4b` | ON (`json_schema`) | **0.530** | **100.0%** | 0.0% | 0.0% | 9.5% | 100% / 100% |
| `gemma3:4b` | OFF (`--no-structured-output`) | 0.195 | 20.0% | **80.0%** | **87.5%** | **100.0%** | 100% / 100% |
| `qwen-local` | ON (`json_schema`) | **0.400** | 100.0% | 0.0% | 1.2% | 9.3% | 100% / 100% |
| `qwen-local` | OFF (`--no-structured-output`) | 0.324 | 100.0% | 0.0% | **36.0%** | **100.0%** | 100% / 100% |

## Practical Tuning Rules for RTX 4050 (6 GB VRAM)

1. **Cap Context Window to 2048–4096 Tokens:** In Ollama (`num_ctx=4096`) and LM Studio (Context Length = 4096). Zehn sends one sentence + compact system prompt per request (~350 tokens), so a 32K context only wastes precious VRAM.
2. **Keep Structured Output Enabled by Default:** Zehn derives strict `json_schema` directly from `TYPE_FIELD_RULES` (`anyOf` per assertion type) and `SemanticProposal`. Evaluate **both** `--structured-output` (default) and `--no-structured-output` in the thesis to demonstrate how grammar constraints interact with Zehn's Semantic Firewall.
3. **Thinking Models:** Zehn already handles inline `...</think>` stripping, ignores `reasoning_content`, and omits `max_tokens` so thinking models are not starved. On 6 GB VRAM, prefer `qwen3:4b` or `qwen3:8b` over `30B` MoE models for repeatable multi-run consistency experiments (`--repeats 3`).

---

## Example Multi-Model Evaluation Command

```bash
python -m evaluation.runner \
  --include-baselines \
  --model qwen3-4b=qwen3:4b@http://127.0.0.1:11434/v1 \
  --model qwen3-8b=qwen3:8b@http://127.0.0.1:11434/v1 \
  --model gemma3-4b=gemma3:4b@http://127.0.0.1:11434/v1 \
  --repeats 3 \
  --out-dir evaluation/out
```
