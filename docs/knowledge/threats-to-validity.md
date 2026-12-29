# Threats to Validity

Following standard empirical software engineering and NLP evaluation practice, this document explicitly records the threats to validity affecting Zehn's evaluation methodology and architectural conclusions.

---

## 1. Construct Validity (Are We Measuring What We Claim?)

- **Soft Substring Matching in Extraction Scoring:** `evaluation/metrics.py::claim_matches_expected()` evaluates accepted claims via 1-to-1 greedy matching requiring exact `assertion_type` equality plus normalized substring containment on `subject` and `object` (or `predicate` for flexible attribute phrasing). While this tolerates benign surface variations (e.g., `"Acme"` vs `"Acme Corp"`, Persian `ي/ی` and ZWNJ normalization), it can:
  - slightly *under-score* valid paraphrases using synonyms absent from `object_terms`, or
  - slightly *over-score* overly verbose spans that happen to contain an expected substring.
- **No End-to-End Truth Verification of LLM Content:** Both the extraction pipeline and the classification Semantic Firewall validate *structural, provenance, and closed-vocabulary contracts*, not factual truth. A grammatically valid hallucinated claim (e.g., on a zero-signal sentence) passes structural admission and is caught specifically by the `Zero-Signal Hallucination` metric rather than the firewall.
- **Classification Type Accuracy Scope:** `classification_type_accuracy` checks whether at least one accepted proposal matches `expected_semantic_types` for cases declaring expected types; it does not grade fine-grained predicate wording or temporal marker spans.

---

## 2. Internal Validity (Could Confounding Factors Explain the Results?)

- **Structured Output Grammar Constraint (`response_format: json_schema`):** Because Zehn derives strict JSON schemas from `TYPE_FIELD_RULES` and `SemanticProposal`, enabling structured output suppresses most structural syntax errors at decoding time. Without an accompanying `--no-structured-output` ablation run, a low `Ext. Firewall Rej.` rate could be misattributed to innate model reliability rather than grammar-constrained decoding.
- **Non-Determinism & Model Presets:** By design (`ADR-004`), Zehn sends no `temperature`, `top_p`, or `max_tokens` overrides so each model's native preset governs (critical for thinking models). Consequently, multi-run determinism (`--repeats 3`) reflects each runtime's default sampling configuration rather than greedy (`temperature=0`) decoding.
- **Provider Availability Confound (Mitigated in v0.4):** Earlier evaluation drafts could report vacuous `100%` determinism on completely unavailable models (`HTTP 404`). This threat has been eliminated by explicitly reporting `Provider Err%` and outputting `N/A` for all response-dependent metrics whenever a provider fails or `repeats < 2`.

---

## 3. External Validity (How Well Do Results Generalize?)

- **Small Self-Authored Benchmark (`N = 20`):** The evaluation suite (`evaluation/benchmark_cases.json`) consists of 20 curated single-sentence observations (10 English, 10 Persian) across 6 categories. While balanced and executed across 3 repeated runs per model (120 LLM calls per model across both branches), $N = 20$ produces wide confidence intervals and does not cover multi-paragraph voice transcripts, noisy ASR errors, sarcasm, or domain-specific jargon.
- **Limited Model Sample & Hardware Ceiling:** Local model selection is constrained by the target hardware profile (NVIDIA RTX 4050 Laptop GPU, 6 GB VRAM, 16 GB RAM). Results for quantized 4B–7B models (`Q4_K_M`) do not generalize directly to 70B+ parameter models or unquantized weights, and model behavior may shift across newer model releases or quantization formats.
- **Persian Language Coverage:** The 10 Persian benchmark sentences test formal and semi-formal structures including zero-width non-joiner (`ZWNJ`, `U+200C`), but do not exhaustively cover colloquial spoken Persian (محاوره‌ای), dropped subjects (pro-drop), or complex multi-clause coreference.
- **Cloud Oracle Scope:** Where a hosted cloud model is included in benchmark tables, it serves strictly as an *external reference baseline* to quantify the local-vs-cloud capability gap and does not represent Zehn's local-first runtime deployment.

---

## 4. Architectural & Operational Validity

- **Read-Only Projections Only:** `reality/projections.py` derives Entity Profiles, Attribute History, Timelines, Graph views, and Fragmentation Diagnostics strictly on demand from `RealitySnapshot`. Conclusions about graph traversal or query scalability do not extend to multi-million-node graph databases.
- **Intentional Non-Resolution of Entity Aliases:** Entity fragmentation rates reflect Zehn's deliberate refusal to auto-merge entities across spelling or cross-lingual variants (`"Sara"` vs `"سارا"`). This prioritizes epistemic safety over recall until an explicit human-confirmed alias resolution workflow is introduced.
- **Controlled Single-User SQLite Environment:** Latency (`p50`/`p95`) is measured in isolated single-threaded local SQLite databases and does not model multi-writer contention or network storage overhead.
