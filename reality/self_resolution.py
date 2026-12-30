"""
reality/self_resolution.py

Phase D (v2) transparent, opt-in claim pre-normalization wrapper applied
strictly BEFORE the Semantic Firewall:
  1. Explicit Self Entity mapping: maps first-person pronouns (من، خودم، منو،
     مرا، بنده، I, me, myself) to the user's explicitly configured
     ``self_entity_name`` (never guessed silently, never mutates Observation).
  2. Canonical Title-Case ``entity_type`` normalization (e.g. ``person`` ->
     ``Person``, ``event`` -> ``Event``, ``location`` -> ``Location``) so small
     LLMs emitting lowercase type nouns do not fragment entities by casing.

Architectural guarantee:
  * Runs BEFORE ``reality.extraction.pipeline.extract`` normalization &
    validation, so EVERY transformed claim still passes through the full
    Semantic Firewall and Reality Engine unchanged.
  * Never repairs malformed roots, missing required fields, or extra keys:
    anything invalid is left intact so the Firewall audits and drops it.
"""

from typing import Any

from reality.schemas import Observation

__all__ = [
    "SELF_PRONOUNS",
    "canonicalize_entity_type",
    "resolve_self_and_types",
    "SelfResolutionProvider",
]

SELF_PRONOUNS: frozenset[str] = frozenset(
    {
        "من",
        "خودم",
        "منو",
        "مرا",
        "بنده",
        "i",
        "me",
        "myself",
    }
)

_PERSON_TYPES: frozenset[str] = frozenset({"person", "human", "user", "self", "individual"})


def _norm_token(text: str) -> str:
    cleaned = (
        text.strip()
        .lower()
        .replace("\u064a", "\u06cc")
        .replace("\u0643", "\u06a9")
        .replace("\u200c", " ")
        .replace("\u0640", "")
    )
    return " ".join(cleaned.split())


def canonicalize_entity_type(value: Any) -> Any:
    """
    Normalize lowercase ASCII entity_type strings to clean Title Case
    (e.g. ``"person"`` -> ``"Person"``, ``"food_item"`` -> ``"FoodItem"``
    or ``"web app"`` -> ``"Web App"``) without touching blank, already-cased,
    or non-string values (preserving Firewall rejection semantics).
    """
    if not isinstance(value, str):
        return value
    stripped = value.strip()
    if not stripped:
        return value
    if stripped.isascii() and stripped == stripped.lower():
        return " ".join(part.capitalize() for part in stripped.split())
    return stripped


def _is_self_pronoun(text: Any) -> bool:
    if not isinstance(text, str):
        return False
    return _norm_token(text) in SELF_PRONOUNS


def _is_person_type(entity_type: Any) -> bool:
    if not isinstance(entity_type, str):
        return False
    return entity_type.strip().casefold() in _PERSON_TYPES


def resolve_self_and_types(
    raw_output: Any,
    *,
    self_entity_name: str | None = None,
    canonicalize_types: bool = True,
) -> Any:
    """
    Apply deterministic Self-entity pronoun resolution and optional Title-Case
    ``entity_type`` normalization to a provider's raw claim list.
    Non-list payloads and non-dict items are passed through verbatim so the
    Semantic Firewall handles and audits them as malformed.
    """
    if not isinstance(raw_output, list):
        return raw_output

    clean_self = self_entity_name.strip() if self_entity_name and self_entity_name.strip() else None
    resolved: list[Any] = []

    for item in raw_output:
        if not isinstance(item, dict):
            resolved.append(item)
            continue

        updated = dict(item)

        if canonicalize_types:
            if "subject_type" in updated:
                updated["subject_type"] = canonicalize_entity_type(updated["subject_type"])
            if "object_type" in updated:
                updated["object_type"] = canonicalize_entity_type(updated["object_type"])

        if clean_self is not None:
            subj = updated.get("subject_text")
            subj_type = updated.get("subject_type")
            if _is_self_pronoun(subj) and (subj_type is None or _is_person_type(subj_type)):
                updated["subject_text"] = clean_self
                if isinstance(subj_type, str) and subj_type.strip().casefold() in ("self", "user"):
                    updated["subject_type"] = "Person"

            if updated.get("assertion_type") == "relationship":
                obj = updated.get("object_text")
                obj_type = updated.get("object_type")
                if _is_self_pronoun(obj) and (obj_type is None or _is_person_type(obj_type)):
                    updated["object_text"] = clean_self
                    if isinstance(obj_type, str) and obj_type.strip().casefold() in ("self", "user"):
                        updated["object_type"] = "Person"

        resolved.append(updated)

    return resolved


class SelfResolutionProvider:
    """Transparent Provider wrapper applying explicit Self & type normalization."""

    def __init__(
        self,
        inner: Any,
        *,
        self_entity_name: str | None = None,
        canonicalize_types: bool = True,
    ) -> None:
        self._inner = inner
        self._self_entity_name = self_entity_name
        self._canonicalize_types = canonicalize_types

    def extract(self, observation: Observation) -> Any:
        raw = self._inner.extract(observation)
        return resolve_self_and_types(
            raw,
            self_entity_name=self._self_entity_name,
            canonicalize_types=self._canonicalize_types,
        )
