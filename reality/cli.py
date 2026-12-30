"""
reality/cli.py

Command-line runner for the first vertical slice (T1).

Like main.py, this file is ONLY a runner. It contains no SQL, no entity
resolution and no business rules: it injects a provider and a persistent audit
sink into the orchestrator, then prints what each stage did. Everything it
shows comes from the existing public entry points:

    reality.orchestrator.ingest_observation   (intake, extraction, Engine)
    reality.engine.get_full_trace             (provenance)
    reality.engine.get_reality_snapshot       (the resulting Reality Model)
    reality.audit_diagnostics                 (what the audit store really holds)

Two providers can be selected, and exactly one per run:

    --model NAME   a real model through an OpenAI-compatible server
                   (reality.providers.openai_compatible; LM Studio by default)
    --claims FILE  the ReplayProvider, which returns scripted provider output
                   read from a file. It is labeled as such in the output so it
                   is never mistaken for a model.

The CLI is the composition root: it is the only place that reads flags and
builds a provider. It holds no HTTP of its own.

Run:  python -m reality.cli "Sara works at Acme" --model qwen3-30b-a3b-thinking-2507
      python -m reality.cli "Sara works at Acme" --claims claims.json
      python -m reality.cli --interactive --claims claims.json --verbose
"""

import argparse
from dataclasses import dataclass
import json
import sys
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Sequence, TextIO

from pydantic import ValidationError

from reality import db
from reality.audit_diagnostics import count_drops, drops_for_observation
from reality.audit_store import SqliteAuditSink
from reality.bounded_snapshot import snapshot
from reality.classification.adapters import to_classification_observation
from reality.classification.exceptions import ClassificationError
from reality.classification.pipeline import classify_observation
from reality.engine import get_full_trace, get_reality_snapshot
from reality.extraction.contracts import DroppedClaim
from reality.extraction.errors import ExtractionError, ExtractionMalformedOutput
from reality.orchestrator import ingest_observation
from reality.provider_errors import ProviderError, ProviderInvalidResponse
from reality.providers.classification import OpenAICompatibleClassificationProvider
from reality.providers.openai_compatible import OpenAICompatibleProvider
from reality.schemas import Observation
from reality.self_resolution import SelfResolutionProvider

__all__ = [
    "CliInputError",
    "ReplayProvider",
    "ReplayClassifier",
    "RealityRunResult",
    "ClassificationBranchResult",
    "ZehnRuntime",
    "create_runtime",
    "audit_path_for",
    "load_replay_steps",
    "print_reality_model",
    "run_sentence",
    "main",
]

_PROMPT = "zehn> "
_DEFAULT_LLM_URL = "http://127.0.0.1:1234/v1"
_DEFAULT_TIMEOUT = 600.0
_TEXT_WIDTH = 80


class CliInputError(ValueError):
    """The command line asked for something that cannot be done (bad claims file, ...)."""


class ReplayProvider:
    """
    Provider that returns scripted output, one entry per call, unchanged.

    Each entry is exactly what a provider would return for one Observation:
    usually a list of claim fragments, but deliberately anything (junk
    fragments, a malformed root) so the firewall and the audit trail can be
    demonstrated offline. Running out of entries is a ProviderInvalidResponse:
    the provider has no output value to give.
    """

    def __init__(self, steps: Sequence[Any]) -> None:
        self._steps = tuple(steps)
        self._next = 0

    def extract(self, observation: Observation) -> Any:
        if self._next >= len(self._steps):
            raise ProviderInvalidResponse(
                f"replay script has no entry for call {self._next + 1} "
                f"(it has {len(self._steps)})"
            )
        step = self._steps[self._next]
        self._next += 1
        return step


class ReplayClassifier:
    """
    Deterministic offline classifier returning scripted proposal payloads,
    one entry per call, unchanged. Never mutates or validates output.
    """

    def __init__(self, steps: Sequence[Any]) -> None:
        self._steps = tuple(steps)
        self._next = 0

    def classify(self, observation: Any) -> object:
        if self._next >= len(self._steps):
            return []
        step = self._steps[self._next]
        self._next += 1
        return step


def load_replay_steps(path: "str | Path") -> list[Any]:
    """Read a replay file: a JSON array with one entry per provider call."""
    try:
        # utf-8-sig tolerates the BOM that Windows PowerShell adds to redirected files.
        text = Path(path).read_text(encoding="utf-8-sig")
    except OSError as exc:
        raise CliInputError(f"claims file {str(path)!r} cannot be read: {exc.strerror or exc}") from exc
    except UnicodeDecodeError as exc:
        raise CliInputError(f"claims file {str(path)!r} is not UTF-8 text") from exc
    try:
        steps = json.loads(text)
    except ValueError as exc:
        raise CliInputError(f"claims file {str(path)!r} is not valid JSON: {exc}") from exc
    if not isinstance(steps, list):
        raise CliInputError(
            f"claims file {str(path)!r} must be a JSON array with one entry per provider call"
        )
    return steps


class _TracingProvider:
    """Delegates to the real provider and remembers what it saw and returned."""

    def __init__(self, inner: Any) -> None:
        self._inner = inner
        self.calls = 0
        self.observation: Observation | None = None
        self.raw_outputs: list[Any] = []

    def extract(self, observation: Observation) -> Any:
        self.calls += 1
        self.observation = observation  # the persisted one: intake comes first
        raw = self._inner.extract(observation)
        self.raw_outputs.append(raw)
        return raw


class _TracingClassifier:
    """Delegates to the classification provider and remembers what it returned."""

    def __init__(self, inner: Any) -> None:
        self._inner = inner
        self.calls = 0
        self.raw_outputs: list[Any] = []

    def classify(self, observation: Any) -> Any:
        self.calls += 1
        raw = self._inner.classify(observation)
        self.raw_outputs.append(raw)
        return raw


class _TracingSink:
    """Delegates every drop to the persistent sink, then remembers it."""

    def __init__(self, inner: SqliteAuditSink) -> None:
        self._inner = inner
        self.drops: list[DroppedClaim] = []

    def record(self, drop: DroppedClaim) -> None:
        self._inner.record(drop)
        self.drops.append(drop)


def _utc_now() -> datetime:
    return datetime.now(timezone.utc)


def audit_path_for(reality_db_path: "str | Path | None" = None) -> Path:
    """Derive the sibling persistent audit.db path for a Reality SQLite file."""
    base = Path(db.DB_PATH) if reality_db_path is None else Path(reality_db_path)
    return base.with_name("audit.db")


def _audit_path() -> Path:
    # Read at call time, so whatever redirects db.DB_PATH redirects the audit file too.
    return audit_path_for()


@dataclass(frozen=True)
class RealityRunResult:
    """Outcome of running one sentence through the Reality path via ZehnRuntime."""

    status: str  # "ok" | "malformed" | "provider_error" | "internal_error"
    observation: Observation | None
    outcomes: tuple[Any, ...]
    normalization_drops: int
    validation_drops: int
    provider_attempts: int
    drops: tuple[DroppedClaim, ...]
    raw_outputs: tuple[Any, ...]
    error: Exception | None = None


@dataclass(frozen=True)
class ClassificationBranchResult:
    """Outcome of running the isolated classification side branch (I-31/I-32)."""

    status: str  # "ok" | "isolated_error"
    provider_name: str
    calls: int
    accepted: tuple[Any, ...]
    dropped: tuple[Any, ...]
    raw_outputs: tuple[Any, ...]
    error_type: str | None = None


class ZehnRuntime:
    """
    Shared runtime composition root (RFC-004 §9): wires the persistent audit
    sink, ingestion tracing, and strictly isolated classification side branch
    for CLI, optional Web demo UI, and Evaluation without duplicating wiring.
    """

    def __init__(
        self,
        *,
        provider: Any,
        classifier: Any = None,
        audit_path: Path | None = None,
    ) -> None:
        self.provider = provider
        self.classifier = classifier
        self._audit_path_override = audit_path

    @property
    def audit_path(self) -> Path:
        return self._audit_path_override if self._audit_path_override is not None else _audit_path()

    def ingest(self, text: str) -> RealityRunResult:
        """Persist Observation and run extraction -> firewall -> Reality Engine."""
        observation = Observation(raw_text=text)
        sink = _TracingSink(SqliteAuditSink(self.audit_path, clock=_utc_now))
        tracer = _TracingProvider(self.provider)
        try:
            res = ingest_observation(observation, provider=tracer, audit_sink=sink)
            return RealityRunResult(
                status="ok",
                observation=res.observation,
                outcomes=tuple(res.outcomes),
                normalization_drops=res.normalization_drops,
                validation_drops=res.validation_drops,
                provider_attempts=res.provider_attempts,
                drops=tuple(sink.drops),
                raw_outputs=tuple(tracer.raw_outputs),
            )
        except ExtractionMalformedOutput as exc:
            status = "malformed"
            failure: Exception = exc
        except ProviderError as exc:
            status = "provider_error"
            failure = exc
        except ExtractionError as exc:
            status = "internal_error"
            failure = exc

        return RealityRunResult(
            status=status,
            observation=tracer.observation,
            outcomes=(),
            normalization_drops=sum(1 for d in sink.drops if d.stage == "normalization"),
            validation_drops=sum(1 for d in sink.drops if d.stage == "validation"),
            provider_attempts=tracer.calls,
            drops=tuple(sink.drops),
            raw_outputs=tuple(tracer.raw_outputs),
            error=failure,
        )

    def classify_isolated(self, persisted: Observation) -> ClassificationBranchResult | None:
        """
        Run the sibling classification branch strictly AFTER Reality completes.
        Display/evaluation only: never stored, never retried, failures isolated.
        """
        if self.classifier is None:
            return None
        tracer = _TracingClassifier(self.classifier)
        provider_name = type(self.classifier).__name__
        try:
            cls_res = classify_observation(to_classification_observation(persisted), tracer)
            return ClassificationBranchResult(
                status="ok",
                provider_name=provider_name,
                calls=tracer.calls,
                accepted=tuple(cls_res.accepted),
                dropped=tuple(cls_res.dropped),
                raw_outputs=tuple(tracer.raw_outputs),
            )
        except (ProviderError, ClassificationError) as exc:
            return ClassificationBranchResult(
                status="isolated_error",
                provider_name=provider_name,
                calls=tracer.calls,
                accepted=(),
                dropped=(),
                raw_outputs=tuple(tracer.raw_outputs),
                error_type=type(exc).__name__,
            )


def create_runtime(
    *,
    model: str | None = None,
    base_url: str = _DEFAULT_LLM_URL,
    timeout: float = _DEFAULT_TIMEOUT,
    structured_output: bool = True,
    api_key: str | None = None,
    classify: bool = False,
    replay_steps: Sequence[Any] | None = None,
    replay_classification_steps: Sequence[Any] | None = None,
    provider: Any = None,
    classifier: Any = None,
    audit_path: Path | None = None,
    self_entity_name: str | None = None,
    canonicalize_types: bool = False,
) -> ZehnRuntime:
    """
    Construct a ZehnRuntime from either an explicit provider, an OpenAI-compatible
    model configuration, or deterministic offline replay steps.
    """
    if provider is not None:
        built_provider = provider
        built_classifier = classifier
    elif replay_steps is not None:
        built_provider = ReplayProvider(replay_steps)
        built_classifier = (
            classifier
            if classifier is not None
            else (
                ReplayClassifier(replay_classification_steps)
                if classify and replay_classification_steps is not None
                else None
            )
        )
    elif model is not None:
        kwargs: dict[str, Any] = {
            "base_url": base_url,
            "model": model,
            "timeout": timeout,
            "structured_output": structured_output,
        }
        if api_key is not None:
            kwargs["api_key"] = api_key
        built_provider = OpenAICompatibleProvider(**kwargs)
        built_classifier = (
            OpenAICompatibleClassificationProvider(**kwargs) if classify else None
        )
    else:
        raise ValueError("Specify one of provider, model, or replay_steps")

    if canonicalize_types or (self_entity_name and self_entity_name.strip()):
        built_provider = SelfResolutionProvider(
            built_provider,
            self_entity_name=self_entity_name,
            canonicalize_types=canonicalize_types,
        )

    return ZehnRuntime(
        provider=built_provider,
        classifier=built_classifier,
        audit_path=audit_path,
    )


def _line(out: TextIO, text: str = "") -> None:
    print(text, file=out)


def _short(text: str) -> str:
    one_line = " ".join(text.split())
    return one_line if len(one_line) <= _TEXT_WIDTH else one_line[: _TEXT_WIDTH - 1] + "…"


def _attributes(attributes: dict[str, Any]) -> str:
    return "[" + ", ".join(f"{key}={value}" for key, value in attributes.items()) + "]" if attributes else ""


def _entity_label(name: str, entity_type: str) -> str:
    return f"{name} ({entity_type})"


def print_reality_model(out: TextIO) -> None:
    """Print the whole Reality Model as it is stored right now."""
    snap = get_reality_snapshot()
    names = {entity.id: entity.name for entity in snap.entities}

    _line(out, "REALITY MODEL")
    _line(out, f"  observations: {len(snap.observations)}")
    for obs in snap.observations:
        _line(out, f"    #{obs.id} {_short(obs.raw_text)}")
    _line(out, f"  assertions: {len(snap.assertions)}")
    for a in snap.assertions:
        _line(out, f"    #{a.id} {a.assertion_type}: {a.subject} {a.predicate} {a.object}")
    _line(out, f"  entities: {len(snap.entities)}")
    for e in snap.entities:
        suffix = f" {_attributes(e.attributes)}" if e.attributes else ""
        _line(out, f"    #{e.id} {_entity_label(e.name, e.entity_type)}{suffix}")
    _line(out, f"  relationships: {len(snap.relationships)}")
    for r in snap.relationships:
        _line(
            out,
            f"    #{r.id} {names[r.source_entity_id]} -[{r.relation_type}]-> "
            f"{names[r.target_entity_id]} (assertion #{r.assertion_id})",
        )


def _proposal_line(index: int, proposal: Any) -> str:
    descriptor = proposal.candidate_subject_descriptor
    subject = descriptor.label if descriptor is not None else "?"
    parts = [subject, proposal.predicate]
    if proposal.object_text is not None:
        parts.append(proposal.object_text)
    return (
        f"  proposal {index}: {proposal.semantic_type} | {' '.join(parts)} | "
        f"confidence {proposal.classification_confidence:.2f} | "
        f"{proposal.derivation_metadata.derivation_type}"
    )


def _print_classification_branch(
    persisted: Observation, runtime: ZehnRuntime, out: TextIO, verbose: bool
) -> None:
    """
    The side branch (RFC-004 section 3, I-31/I-32): classify the persisted
    Observation and DISPLAY the result. Nothing is stored and nothing is
    retried; a failure is shown as isolated and never reaches the caller.
    """
    branch = runtime.classify_isolated(persisted)
    if branch is None:
        return

    # Printed only now: the classifier has been called after Reality was shown in full.
    _line(out, "[6] CLASSIFICATION (side branch: annotation only, not stored)")
    _line(out, f"  provider: {branch.provider_name}")
    _line(out, f"  provider calls: {branch.calls}")
    if branch.status != "ok":
        _line(out, f"  FAILED (isolated): {branch.error_type}")
        return
    if verbose:
        for raw in branch.raw_outputs:
            preview, truncated, _ = snapshot(raw)
            _line(out, f"  raw classification output: {preview}{' [truncated]' if truncated else ''}")
    _line(out, f"  proposals accepted: {len(branch.accepted)}")
    _line(out, f"  proposals dropped: {len(branch.dropped)}")
    for index, proposal in enumerate(branch.accepted, start=1):
        _line(out, _proposal_line(index, proposal))
    for drop in branch.dropped:
        _line(out, f"  drop {drop.reason_code}: {drop.error_type}")
        if verbose:
            for detail in drop.details:
                loc = ".".join(str(part) for part in detail.loc) or "<root>"
                _line(out, f"    detail {detail.type} @ {loc}: {detail.msg}")
            if drop.details_omitted:
                _line(out, f"    ({drop.details_omitted} more detail(s) omitted)")


def run_sentence(
    text: str,
    *,
    provider: Any,
    out: TextIO,
    classifier: Any = None,
    verbose: bool = False,
    summary: bool = True,
) -> int:
    """
    Run one sentence through the whole pipeline and print every stage.

    Returns 0 when the orchestration completed and 2 when it failed in a
    declared way (provider failure, malformed output, empty input). Whatever
    was persisted before a failure is still shown. Undeclared exceptions are
    bugs and propagate.
    """
    runtime = ZehnRuntime(provider=provider, classifier=classifier)
    try:
        run = runtime.ingest(text)
    except ValidationError:
        _line(out, "[1] OBSERVATION")
        _line(out, "  FAILED: the sentence is empty")
        return 2

    persisted = run.observation
    failure = run.error

    # [1] Observation ---------------------------------------------------
    _line(out, "[1] OBSERVATION")
    if persisted is not None:
        _line(out, f"  id: {persisted.id}")
        _line(out, f"  text: {persisted.raw_text}")
    else:
        _line(out, "  not persisted")

    # [2] Extraction ----------------------------------------------------
    _line(out, "[2] EXTRACTION")
    label = type(provider).__name__
    if isinstance(provider, ReplayProvider):
        label += " (scripted output, not a model)"
    _line(out, f"  provider: {label}")
    _line(out, f"  provider calls: {run.provider_attempts}")
    if verbose:
        for raw in run.raw_outputs:
            preview, truncated, _ = snapshot(raw)
            _line(out, f"  raw provider output: {preview}{' [truncated]' if truncated else ''}")
    if failure is not None:
        _line(out, f"  FAILED: {type(failure).__name__}: {failure}")
    else:
        _line(out, f"  claims accepted: {len(run.outcomes)}")
    _line(out, f"  normalization drops: {run.normalization_drops}")
    _line(out, f"  validation drops: {run.validation_drops}")
    for drop in run.drops:
        _line(out, f"  drop {drop.stage}: {drop.reason}")

    # [3] Engine --------------------------------------------------------
    _line(out, "[3] ENGINE")
    if failure is not None:
        _line(out, "  not reached")
    elif not run.outcomes:
        _line(out, "  no assertions to apply")
    else:
        for outcome in run.outcomes:
            a = outcome.assertion
            subject = _entity_label(a.subject, a.subject_type or "?")
            if outcome.relationship is not None:
                obj = _entity_label(a.object, a.object_type or "?")
                _line(out, f"  assertion #{a.id} relationship: {subject} -[{a.predicate}]-> {obj}")
                _line(
                    out,
                    f"    relationship #{outcome.relationship.id}; entities "
                    f"#{outcome.subject_entity.id} {a.subject}, #{outcome.object_entity.id} {a.object}",
                )
            else:
                _line(out, f"  assertion #{a.id} attribute: {subject} {a.predicate} = {a.object}")
                _line(
                    out,
                    f"    entity #{outcome.subject_entity.id} {a.subject} now "
                    f"{_attributes(outcome.subject_entity.attributes)}",
                )

    # [4] Repository ----------------------------------------------------
    _line(out, "[4] REPOSITORY")
    if failure is not None:
        _line(out, "  not reached")
    else:
        entity_ids = sorted(
            {o.subject_entity.id for o in run.outcomes}
            | {o.object_entity.id for o in run.outcomes if o.object_entity is not None}
        )
        relationship_ids = [o.relationship.id for o in run.outcomes if o.relationship is not None]
        _line(out, f"  stored assertions: {', '.join(f'#{o.assertion.id}' for o in run.outcomes) or 'none'}")
        _line(out, f"  stored entities: {', '.join(f'#{i}' for i in entity_ids) or 'none'}")
        _line(out, f"  stored relationships: {', '.join(f'#{i}' for i in relationship_ids) or 'none'}")
        traces = [get_full_trace(i) for i in relationship_ids]
        _line(out, f"  traceable: {sum(t is not None for t in traces)}/{len(relationship_ids)} relationships")
        if verbose:
            for trace in traces:
                if trace is None:
                    continue
                relationship, assertion, obs = trace
                quoted = f'"{_short(obs.raw_text)}"'  # not repr(): it would escape the ZWNJ
                _line(
                    out,
                    f"  trace: Relationship #{relationship.id} -> Assertion #{assertion.id} "
                    f"-> Observation #{obs.id} {quoted}",
                )

    # [5] Audit ---------------------------------------------------------
    _line(out, "[5] AUDIT")
    records = drops_for_observation(runtime.audit_path, persisted.id) if persisted is not None else ()
    _line(out, f"  persisted drops: {len(records)}")
    for record in records:
        _line(out, f"  #{record.id} stage={record.stage} reason={record.reason_preview}")
        if verbose:
            _line(out, f"    payload={record.payload_preview}")
            _line(out, f"    hash={record.payload_hash} truncated={record.payload_truncated}")
    if verbose:
        _line(out, f"  audit store total: {count_drops(runtime.audit_path)}")

    if summary:
        print_reality_model(out)

    # [6] Classification: a sibling branch, started only once Reality is done and printed.
    if classifier is not None and persisted is not None:
        _print_classification_branch(persisted, runtime, out, verbose)
    return 2 if failure is not None else 0


def _utf8(stream: Any) -> None:
    """Persian must survive a Windows console, whose default code page is not UTF-8."""
    reconfigure = getattr(stream, "reconfigure", None)
    if reconfigure is not None:
        reconfigure(encoding="utf-8")


def _build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(
        prog="python -m reality.cli",
        description="Run sentences through the Zehn Reality pipeline and print every stage.",
    )
    parser.add_argument("sentence", nargs="?", help="the sentence to ingest")
    parser.add_argument("--claims", metavar="FILE", help="replay scripted provider output from a JSON array")
    parser.add_argument("--model", metavar="NAME", help="use a real model through an OpenAI-compatible server")
    parser.add_argument("--llm-url", metavar="URL", default=None, help=f"server base URL (default {_DEFAULT_LLM_URL})")
    parser.add_argument("--api-key", metavar="KEY", default=None, help="optional Bearer API key for hosted OpenAI-compatible endpoints")
    parser.add_argument("--timeout", metavar="SECONDS", type=float, default=None, help=f"per-request timeout (default {_DEFAULT_TIMEOUT:g})")
    parser.add_argument("--no-structured-output", action="store_true", help="do not send a response_format schema")
    parser.add_argument("--classify", action="store_true", help="also run the classification side branch (needs --model); displayed only, never stored")
    parser.add_argument("-i", "--interactive", action="store_true", help="read one sentence per line")
    parser.add_argument("-v", "--verbose", action="store_true", help="show raw output, traces and audit details")
    parser.add_argument("--fresh", action="store_true", help="demo only: delete both databases first")
    return parser


def _build_provider(args: argparse.Namespace) -> Any:
    if args.model is not None and args.claims is not None:
        raise CliInputError("--claims (replay) and --model (real model) cannot be combined")
    if args.model is None:
        stray = [flag for flag, given in (("--llm-url", args.llm_url is not None),
                                          ("--api-key", args.api_key is not None),
                                          ("--timeout", args.timeout is not None),
                                          ("--no-structured-output", args.no_structured_output)) if given]
        if stray:
            raise CliInputError(f"{', '.join(stray)} can only be used together with --model")
        if args.claims is None:
            raise CliInputError(
                "no provider configured. Pass --model NAME to use a real model, or "
                "--claims FILE to replay scripted provider output."
            )
        return ReplayProvider(load_replay_steps(args.claims))
    kwargs: dict[str, Any] = {
        "base_url": args.llm_url if args.llm_url is not None else _DEFAULT_LLM_URL,
        "model": args.model,
        "timeout": args.timeout if args.timeout is not None else _DEFAULT_TIMEOUT,
        "structured_output": not args.no_structured_output,
    }
    if args.api_key is not None:
        kwargs["api_key"] = args.api_key
    try:
        return OpenAICompatibleProvider(**kwargs)
    except ValueError as exc:
        raise CliInputError(str(exc)) from exc


def _build_classifier(args: argparse.Namespace) -> Any:
    if not args.classify:
        return None
    if args.model is None:
        raise CliInputError("--classify needs a real model: pass --model NAME as well")
    kwargs: dict[str, Any] = {
        "base_url": args.llm_url if args.llm_url is not None else _DEFAULT_LLM_URL,
        "model": args.model,
        "timeout": args.timeout if args.timeout is not None else _DEFAULT_TIMEOUT,
        "structured_output": not args.no_structured_output,
    }
    if args.api_key is not None:
        kwargs["api_key"] = args.api_key
    try:
        return OpenAICompatibleClassificationProvider(**kwargs)
    except ValueError as exc:
        raise CliInputError(str(exc)) from exc


def main(
    argv: Sequence[str] | None = None,
    *,
    stdin: TextIO | None = None,
    stdout: TextIO | None = None,
) -> int:
    if stdout is None:
        stdout = sys.stdout
        _utf8(stdout)
    if stdin is None:
        stdin = sys.stdin
        _utf8(stdin)
    args = _build_parser().parse_args(argv)

    if args.sentence is None and not args.interactive:
        _line(stdout, "FAILED: give a sentence to ingest, or use --interactive.")
        return 2
    try:
        if args.classify and args.model is None:
            raise CliInputError("--classify needs a real model: pass --model NAME as well")
        provider = _build_provider(args)
        classifier = _build_classifier(args)
    except CliInputError as exc:
        _line(stdout, f"FAILED: {exc}")
        return 2

    if args.fresh:  # demo only, like main.py: a file-level reset, not an Engine capability
        for path in (Path(db.DB_PATH), _audit_path()):
            if path.exists():
                path.unlink()
    db.initialize_database()

    if not args.interactive:
        return run_sentence(
            args.sentence, provider=provider, classifier=classifier, out=stdout, verbose=args.verbose
        )

    while True:
        stdout.write(_PROMPT)
        stdout.flush()
        line = stdin.readline()
        if line == "":  # end of input
            break
        line = line.strip()
        if not line:
            continue
        if line == ":quit":
            break
        if line == ":summary":
            print_reality_model(stdout)
            continue
        run_sentence(
            line, provider=provider, classifier=classifier, out=stdout, verbose=args.verbose, summary=False
        )
    print_reality_model(stdout)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
