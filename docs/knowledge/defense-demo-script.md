# Zehn — 5-Minute Live Thesis Defense Demo Script

This runbook provides a deterministic, step-by-step live demonstration for the Bachelor's thesis defense committee. Every step highlights a concrete architectural invariant rather than UI cosmetics.

---

## Pre-Defense Checklist (5 Minutes Before Defense)

1. Confirm Ollama is running locally and `gemma3:4b` (empirically verified fastest & highest-F1 live demo model at `1.49s` median latency on RTX 4050) is available:
   ```powershell
   ollama list
   ```
2. Verify the automated test suite (optional quick check):
   ```powershell
   py -3.14 -m pytest tests/e2e/test_cli_classify.py tests/persistence/test_validation_engine_agreement.py -q
   ```
3. **Never** place real API keys in shell history or project files. All live demo steps run **100% locally** with zero cloud dependency.

---

## Demo Flow (5 Minutes Total)

### Act 1 — Deterministic Firewall & Persistent Audit Proof (1 min, Offline)
**What this proves:** Semantic Firewall drops malformed fragments and authority-smuggling (`entity_uuid`) into an isolated `audit.db` with SHA-256 hashes while preserving valid claims in `zehn.db`.

```powershell
py -3.14 -m reality.cli "Mehrsan studies at Urmia University." --claims examples/defense-demo.json -v --fresh
```

*Point out to the committee:*
- `[1] OBSERVATION`: persisted first (`id: 1`) before extraction.
- `[2] EXTRACTION` & `[5] AUDIT`: dropped fragments carry deterministic field-path reasons and SHA-256 `payload_hash` inside `data/audit.db`.
- `[4] REPOSITORY`: `trace: Relationship #1 -> Assertion #1 -> Observation #1`.

---

### Act 2 — Live Local LLM on Bilingual English + Persian Input (2 min)
**What this proves:** Real local 4B model (`gemma3:4b`, `100% GPU`, `1.49s` median latency on RTX 4050 6 GB), full UTF-8/ZWNJ preservation in Persian, entity reuse across sentences, and strictly isolated Classification Side Branch (`I-31`/`I-32`).

```powershell
# Step 2a: English sentence with --classify side branch
py -3.14 -m reality.cli "Sara works at Acme" --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --classify -v --fresh

# Step 2b: Attribute evolution on the same Entity (without --fresh)
py -3.14 -m reality.cli "Sara is happy today" --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --classify -v

# Step 2c: Persian sentence with ZWNJ (نیم‌فاصله)
py -3.14 -m reality.cli "سارا در شرکت آکمه کار می‌کند" --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --classify -v
```

*(Note: `qwen3:4b` achieves `0.0%` zero-signal hallucination in offline evaluation, but its default Ollama thinking mode averages ~74s/call; therefore `gemma3:4b` is used for the timed live demo while `qwen3:4b` results are presented in the benchmark tables.)*

*Point out to the committee:*
- `[6] CLASSIFICATION` runs **strictly after** `REALITY MODEL` is printed and never writes to `zehn.db` or `audit.db`.
- Notice `"Sara"` (English) and `"سارا"` (Persian) remain distinct entities — Zehn refuses to silently auto-merge cross-lingual references without human confirmation.

---

### Act 3 — Semantic Firewall Without Grammar Constraints (1 min)
**What this proves:** Even when `--no-structured-output` disables `response_format: json_schema`, Zehn's normalization/validation firewalls and `audit.db` still protect Reality State (Defense-in-Depth).

```powershell
py -3.14 -m reality.cli "Just checking the mic, nothing to record." --model gemma3:4b --llm-url http://127.0.0.1:11434/v1 --no-structured-output -v
```

---

### Act 4 — Optional Visual Exploration (1 min, Only If Time Permits)
**Explicitly state to the committee:** *"This Web Explorer is an optional read-only demonstration layer built strictly over `create_runtime()` and `reality/projections.py`; deleting `web/` leaves the entire core and test suite intact."*

```powershell
py -3.14 -m uvicorn web.app:app --port 8000
```
Open `http://127.0.0.1:8000`:
1. Click **Load Bilingual Demo Showcase**.
2. Click node **`Mehrsan`** → show **RFC-004 §11 Attribute Evolution History** (`mood: happy → focused` traced to `Obs #2` and `Obs #3`).
3. Click edge **`studies_at`** → show **`Relationship → Assertion → Observation`** provenance trace.
4. Click tab **Persistent Audit Store (`audit.db`)** → show the 3 SHA-256 hashed firewall drops (`malformed_string_fragment`, `entity_uuid` smuggling, `unsupported_kind`).
5. Click tab **Entity Fragmentation Diagnostics** → explain detection vs silent auto-merging.

---

## Fallback Plan (If GPU / Ollama Has Any Issue During Defense)

All core invariants, bilingual provenance traces, attribute evolution, and firewall drops can be demonstrated **100% offline with zero LLM latency** using `--claims examples/defense-demo.json` or the **Load Bilingual Demo Showcase** button in the optional Explorer, alongside the pre-computed empirical tables in [THESIS_EVALUATION_REPORT.md](../../evaluation/out/THESIS_EVALUATION_REPORT.md).
