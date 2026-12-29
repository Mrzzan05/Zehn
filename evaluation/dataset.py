"""
evaluation/dataset.py

Loads and validates the curated bilingual (English + Persian) evaluation
benchmark cases and provides deterministic reference/adversarial scripts
for offline baseline verification.
"""

import json
from dataclasses import dataclass
from pathlib import Path
from typing import Any

DEFAULT_DATASET_PATH = Path(__file__).resolve().parent / "benchmark_cases.json"


@dataclass(frozen=True)
class ExpectedClaim:
    assertion_type: str
    subject_terms: tuple[str, ...]
    predicate_terms: tuple[str, ...]
    object_terms: tuple[str, ...]


@dataclass(frozen=True)
class BenchmarkCase:
    id: str
    language: str
    category: str
    sequence_group: str | None
    text: str
    expected_min_claims: int
    expected_max_claims: int
    expected_claims: tuple[ExpectedClaim, ...]
    expected_semantic_types: tuple[str, ...]


def load_benchmark_cases(path: Path = DEFAULT_DATASET_PATH) -> tuple[BenchmarkCase, ...]:
    raw = json.loads(path.read_text(encoding="utf-8"))
    cases: list[BenchmarkCase] = []
    for item in raw:
        expected = tuple(
            ExpectedClaim(
                assertion_type=c["assertion_type"],
                subject_terms=tuple(c["subject_terms"]),
                predicate_terms=tuple(c["predicate_terms"]),
                object_terms=tuple(c["object_terms"]),
            )
            for c in item.get("expected_claims", [])
        )
        cases.append(
            BenchmarkCase(
                id=item["id"],
                language=item["language"],
                category=item["category"],
                sequence_group=item.get("sequence_group"),
                text=item["text"],
                expected_min_claims=int(item["expected_min_claims"]),
                expected_max_claims=int(item["expected_max_claims"]),
                expected_claims=expected,
                expected_semantic_types=tuple(item.get("expected_semantic_types", [])),
            )
        )
    return tuple(cases)


def build_golden_replay_scripts(
    cases: tuple[BenchmarkCase, ...],
) -> tuple[list[Any], list[Any]]:
    """
    Build deterministic ideal extraction & classification outputs for every
    benchmark case, used as the 100%-fidelity reference baseline.
    """
    extraction_steps: list[Any] = []
    classification_steps: list[Any] = []

    for index, case in enumerate(cases, start=1):
        claims: list[dict[str, Any]] = []
        for exp in case.expected_claims:
            subj = exp.subject_terms[0].title() if case.language == "en" else exp.subject_terms[0]
            obj = exp.object_terms[0].title() if case.language == "en" else exp.object_terms[0]
            claim: dict[str, Any] = {
                "assertion_type": exp.assertion_type,
                "subject_text": subj,
                "subject_type": "Person",
                "predicate": exp.predicate_terms[0],
                "object_text": obj,
            }
            if exp.assertion_type == "relationship":
                claim["object_type"] = "Organization"
            claims.append(claim)
        extraction_steps.append(claims)

        proposals: list[dict[str, Any]] = []
        if case.expected_semantic_types:
            subj_label = (
                case.expected_claims[0].subject_terms[0]
                if case.expected_claims
                else "User"
            )
            pred = (
                case.expected_claims[0].predicate_terms[0]
                if case.expected_claims
                else "states"
            )
            obj_text = (
                case.expected_claims[0].object_terms[0]
                if case.expected_claims
                else "topic"
            )
            proposals.append(
                {
                    "source_observation_id": str(index),
                    "semantic_type": case.expected_semantic_types[0],
                    "candidate_subject_descriptor": {
                        "label": subj_label,
                        "attributes": [],
                    },
                    "predicate": pred,
                    "object_text": obj_text,
                    "temporal_markers": [],
                    "classification_confidence": 0.9,
                    "derivation_metadata": {
                        "derivation_type": "explicit",
                        "engine": "golden-replay",
                    },
                }
            )
        classification_steps.append(proposals)

    return extraction_steps, classification_steps


def build_adversarial_replay_scripts(
    cases: tuple[BenchmarkCase, ...],
) -> tuple[list[Any], list[Any]]:
    """
    Build deterministic adversarial provider outputs designed to stress-test
    every firewall gate (malformed roots, authority smuggling, invalid types,
    contradictory object_type, wrong provenance, integer confidence, blank
    predicates, Goal without object_text).
    """
    extraction_patterns: list[Any] = [
        # Malformed root (prose)
        "Sure! Here is what I found about Sara.",
        # Smuggled authority fields + valid sibling
        [
            {
                "assertion_type": "attribute",
                "subject_text": "Sara",
                "subject_type": "Person",
                "predicate": "mood",
                "object_text": "happy",
                "entity_uuid": "forged-uuid-123",
            },
            {
                "assertion_type": "attribute",
                "subject_text": "Sara",
                "subject_type": "Person",
                "predicate": "mood",
                "object_text": "happy",
            },
        ],
        # Unsupported assertion_type + contradictory object_type on attribute
        [
            {
                "assertion_type": "friendship",
                "subject_text": "Sara",
                "subject_type": "Person",
                "predicate": "knows",
                "object_text": "Bob",
                "object_type": "Person",
            },
            {
                "assertion_type": "attribute",
                "subject_text": "Sara",
                "subject_type": "Person",
                "predicate": "mood",
                "object_text": "sad",
                "object_type": "Emotion",
            },
        ],
        # Non-dict junk + missing subject_type
        [
            "not a dict",
            42,
            {
                "assertion_type": "relationship",
                "subject_text": "Mehrsan",
                "predicate": "studies_at",
                "object_text": "Urmia",
                "object_type": "University",
            },
        ],
    ]

    classification_patterns: list[Any] = [
        "Not JSON prose",
        [
            # Provenance mismatch
            {
                "source_observation_id": "9999",
                "semantic_type": "Fact",
                "predicate": "works_at",
                "object_text": "Acme",
                "classification_confidence": 0.9,
                "derivation_metadata": {"derivation_type": "explicit", "engine": "adv"},
            },
            # Integer confidence (no numeric widening)
            {
                "source_observation_id": "2",
                "semantic_type": "Fact",
                "predicate": "mood",
                "object_text": "happy",
                "classification_confidence": 1,
                "derivation_metadata": {"derivation_type": "explicit", "engine": "adv"},
            },
        ],
        [
            # Semantic rule violation: Goal missing object_text + blank predicate
            {
                "source_observation_id": "3",
                "semantic_type": "Goal",
                "predicate": "   ",
                "classification_confidence": 0.8,
                "derivation_metadata": {"derivation_type": "explicit", "engine": "adv"},
            },
            # Identity smuggling through ":" in label
            {
                "source_observation_id": "3",
                "semantic_type": "Fact",
                "candidate_subject_descriptor": {"label": "Sara:entity_1", "attributes": []},
                "predicate": "mood",
                "object_text": "sad",
                "classification_confidence": 0.8,
                "derivation_metadata": {"derivation_type": "explicit", "engine": "adv"},
            },
        ],
        None,
    ]

    extraction_steps = [
        extraction_patterns[i % len(extraction_patterns)] for i in range(len(cases))
    ]
    classification_steps = [
        classification_patterns[i % len(classification_patterns)] for i in range(len(cases))
    ]
    return extraction_steps, classification_steps
