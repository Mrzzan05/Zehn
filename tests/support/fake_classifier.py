"""
tests/support/fake_classifier.py

Deterministic scripted classification provider for tests: the classification
twin of fake_provider.ScriptedProvider.

It obeys the same provider contract (RFC-004 section 13): it either returns a
value or raises a declared failure, it has no side effects on Reality, and it
uses no storage, clock or randomness. Each call consumes exactly one entry:
  * an exception INSTANCE is raised as the very same object;
  * anything else (deliberately malformed values, None, strings) is returned by
    identity, never validated and never repaired.

Calling it more often than its script allows raises ScriptExhausted, so an
accidental extra call fails loudly instead of silently reusing an entry.
"""

from typing import Any

from reality.classification.schemas import ClassificationObservation
from tests.support.fake_provider import ScriptExhausted

__all__ = ["ScriptedClassifier"]


class ScriptedClassifier:
    def __init__(self, *script: Any) -> None:
        self._script: tuple[Any, ...] = tuple(script)
        self.calls: list[ClassificationObservation] = []

    def classify(self, observation: ClassificationObservation) -> object:
        self.calls.append(observation)
        index = len(self.calls) - 1
        if index >= len(self._script):
            raise ScriptExhausted(
                f"ScriptedClassifier called {len(self.calls)} time(s) "
                f"but its script has {len(self._script)} entr(ies)"
            )
        step = self._script[index]
        if isinstance(step, BaseException):
            raise step
        return step
