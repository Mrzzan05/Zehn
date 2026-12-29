# Zehn RFC Directory

This directory contains the architectural Request For Comments (RFC) specifications for Zehn.

## Authority & Synchronization Policy

1. **RFC-001** establishes the foundational conceptual vocabulary (`Entity`, `Observation`, `Relationship`, `Proposal`, `Assertion`, `Projection`). No subsequent RFC may contradict it.
2. **Code-Synchronized Specifications**: RFCs describe the real, enforced contracts and invariants of the system. Every invariant named in an RFC is backed by automated tests in `tests/`.
3. **Never Invent Behavior**: Planned or future capabilities are explicitly marked as non-implemented / future work and separated from current enforced behavior.

See [RFC_INDEX.md](RFC_INDEX.md) for the complete index.
