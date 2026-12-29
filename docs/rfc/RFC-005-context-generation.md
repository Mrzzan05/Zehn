# RFC-005: Context Generation & Navigation Layer

**Status:** Active — implemented in `scripts/build_context.py`, `scripts/refresh_graph.py`, `scripts/update_status.py`, and `scripts/zehn_tools/`
**Primary Modules:** `scripts/build_context.py`, `scripts/refresh_graph.py`, `scripts/update_status.py`, `scripts/zehn_tools/*`, `context/generated/*`

---

## 1. Abstract

RFC-005 defines Zehn's developer and AI-assistant **Context Generation** workflow: deterministic scripts that assemble focused markdown bundles (`context/generated/`) from authoritative documentation, RFCs, ADRs, and static code-graph reports (`graphify-out/graph.json`).

---

## 2. Core Principles

1. **Navigation Layer Only**: Generated files in `context/generated/` are **never** the source of truth. Authoritative truth lives exclusively in code, tests, RFCs, and ADRs.
2. **Deterministic & Regenerable**: Running `scripts/build_context.py` and `scripts/refresh_graph.py` overwrites `context/generated/*.md` deterministically from repository sources. Manual edits to generated files are forbidden.
3. **Zero Runtime Coupling**: Nothing inside `reality/` may import `scripts/` or read `context/generated/`.

---

## 3. Generated Bundles

| File | Generator | Sources |
|---|---|---|
| `context/generated/full_context.md` | `scripts/build_context.py` | Project Identity, Architecture, Decisions, Glossary, AI Context |
| `context/generated/architecture_context.md` | `scripts/build_context.py` | Architecture, Decisions, Glossary, RFC-001, RFC-002, RFC-004 |
| `context/generated/extraction_context.md` | `scripts/build_context.py` | Architecture, Glossary, RFC-003, RFC-004 |
| `context/generated/task_context.md` | `scripts/build_context.py` | Next Task, Status, Architecture |
| `context/generated/graph_context.md` | `scripts/refresh_graph.py` | Component summary, symbols, related components, test coverage map, and architecture edges extracted from `graphify-out/graph.json` |

---

## 4. Status Snapshot (`scripts/update_status.py`)

`scripts/update_status.py` regenerates `docs/03_STATUS.md` with current git branch, commit SHA, working tree status, Python version, OS, and (when invoked with `--run-tests`) live `pytest` verification results.
