"""
web/app.py

Optional Demonstration UI for Zehn (frozen presentation layer — NOT part of
the Reality Engine).

Architectural boundary:
  * Holds NO SQL, NO business rules, NO provider wiring, and NO orchestration
    duplication.
  * NEVER imports sqlite3, reality.repository, reality.orchestrator,
    reality.audit_store, reality.providers, reality.classification, or
    reality.extraction.
  * Delegates ALL write & side-branch execution to the single core composition
    root ``reality.cli.create_runtime``.
  * Delegates ALL reads to ``reality.engine``, ``reality.projections``, and
    ``reality.audit_diagnostics``.
  * Removing the entire ``web/`` package has zero effect on core Zehn.

Run:
    python -m uvicorn web.app:app --reload --port 8000
"""

from collections import deque
from dataclasses import asdict
from datetime import datetime, timezone
import os
from pathlib import Path
import time
from typing import Any
from urllib.parse import urlsplit

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import HTMLResponse
from pydantic import BaseModel, ConfigDict, Field

from reality import db
from reality.audit_diagnostics import count_drops, drops_for_observation
from reality.cli import audit_path_for, create_runtime
from reality.engine import get_full_trace, get_reality_snapshot
from reality.projections import (
    build_all_entity_profiles,
    build_entity_profile,
    build_graph_projection,
    build_timeline,
    detect_fragmentation_candidates,
    normalize_entity_label,
)
from reality.schemas import Observation
from voice import (
    DEFAULT_GEMINI_AUDIO_MODEL,
    DEFAULT_WHISPER_MODEL,
    STTInvalidAudio,
    STTProviderUnavailable,
    VoiceService,
)

STATIC_DIR = Path(__file__).resolve().parent / "static"
INDEX_HTML = STATIC_DIR / "index.html"

app = FastAPI(
    title="Zehn — Personal Reality Explorer (Optional Demo UI)",
    description=(
        "Read-only visualization & live demonstration UI over Zehn's Reality "
        "Projections and shared runtime. Not part of the Reality Engine."
    ),
    version="0.6.0",
)

DEFAULT_MODEL = "gemma3:4b"
GEMINI_OPENAI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta/openai"

# Shared pluggable STT service (strictly isolated from Reality Core).
_VOICE_SERVICE = VoiceService()

# Ephemeral in-memory ring buffer for operational diagnostics & latency profiling.
# Holds NO Reality state and NEVER stores API keys or authorization headers.
_PROCESSING_LOGS: deque[dict[str, Any]] = deque(maxlen=200)
_LOG_SEQ = 0


def _sanitize_provider_url(url: str) -> str:
    try:
        parts = urlsplit(url.strip())
        if parts.scheme and parts.hostname:
            port = f":{parts.port}" if parts.port else ""
            return f"{parts.scheme}://{parts.hostname}{port}{parts.path}".rstrip("/")
    except ValueError:
        pass
    return url.strip()


def _resolve_api_key(req_api_key: str | None, base_url: str) -> str | None:
    if req_api_key is not None and req_api_key.strip():
        return req_api_key.strip()
    host = (urlsplit(base_url.strip()).hostname or "").lower()
    if "generativelanguage.googleapis.com" in host:
        env_key = os.environ.get("GEMINI_API_KEY") or os.environ.get("ZEHN_LLM_API_KEY")
        return env_key.strip() if env_key and env_key.strip() else None
    if host not in ("127.0.0.1", "localhost", "::1", ""):
        env_key = os.environ.get("ZEHN_LLM_API_KEY")
        return env_key.strip() if env_key and env_key.strip() else None
    return None


def _record_log(entry: dict[str, Any]) -> dict[str, Any]:
    global _LOG_SEQ
    _LOG_SEQ += 1
    full = {"id": _LOG_SEQ, **entry}
    _PROCESSING_LOGS.append(full)
    return full


def _iso(dt: datetime) -> str:
    return dt.isoformat()


def _serialize_audit_records(obs_ids: list[int]) -> dict[str, Any]:
    path = audit_path_for()
    if not path.exists():
        return {"total_drops": 0, "records": []}
    try:
        total = count_drops(path)
        records: list[dict[str, Any]] = []
        for oid in obs_ids:
            for rec in drops_for_observation(path, oid):
                records.append(
                    {
                        "id": rec.id,
                        "recorded_at": _iso(rec.recorded_at),
                        "observation_id": rec.observation_id,
                        "stage": rec.stage,
                        "reason_preview": rec.reason_preview,
                        "reason_truncated": rec.reason_truncated,
                        "reason_hash": rec.reason_hash,
                        "payload_preview": rec.payload_preview,
                        "payload_truncated": rec.payload_truncated,
                        "payload_hash": rec.payload_hash,
                        "snapshot_version": rec.snapshot_version,
                    }
                )
        records.sort(key=lambda r: r["id"])
        return {"total_drops": total, "records": records}
    except Exception as exc:
        if type(exc).__name__ == "AuditSchemaMismatch":
            raise HTTPException(status_code=500, detail=str(exc)) from exc
        raise


def _serialize_profile(profile: Any) -> dict[str, Any]:
    return {
        "entity": {
            "id": profile.entity.id,
            "name": profile.entity.name,
            "entity_type": profile.entity.entity_type,
            "attributes": dict(profile.entity.attributes),
            "created_at": _iso(profile.entity.created_at),
            "updated_at": _iso(profile.entity.updated_at),
        },
        "attributes": [
            {
                "key": a.key,
                "current_value": a.current_value,
                "latest_assertion_id": a.latest_assertion_id,
                "latest_observation_id": a.latest_observation_id,
                "latest_observation_text": a.latest_observation_text,
                "history": [
                    {
                        "assertion_id": h.assertion_id,
                        "observation_id": h.observation_id,
                        "observation_text": h.observation_text,
                        "value": h.value,
                        "asserted_at": _iso(h.asserted_at),
                    }
                    for h in a.history
                ],
            }
            for a in profile.attributes
        ],
        "outgoing": [
            {**asdict(r), "created_at": _iso(r.created_at)} for r in profile.outgoing
        ],
        "incoming": [
            {**asdict(r), "created_at": _iso(r.created_at)} for r in profile.incoming
        ],
        "supporting_observation_ids": list(profile.supporting_observation_ids),
    }


def _snapshot_payload() -> dict[str, Any]:
    db.initialize_database()
    snap = get_reality_snapshot()
    graph = build_graph_projection(snap)
    timeline = build_timeline(snap)
    profiles = build_all_entity_profiles(snap)
    fragmentation = detect_fragmentation_candidates(snap)
    obs_ids = [o.id for o in snap.observations if o.id is not None]
    audit = _serialize_audit_records(obs_ids)

    return {
        "counts": {
            "observations": len(snap.observations),
            "assertions": len(snap.assertions),
            "entities": len(snap.entities),
            "relationships": len(snap.relationships),
            "audit_drops": audit["total_drops"],
            "fragmentation_clusters": len(fragmentation),
        },
        "graph": {
            "nodes": [asdict(n) for n in graph.nodes],
            "edges": [asdict(e) for e in graph.edges],
        },
        "profiles": [_serialize_profile(p) for p in profiles],
        "timeline": [
            {
                "observation": {
                    "id": entry.observation.id,
                    "raw_text": entry.observation.raw_text,
                    "created_at": _iso(entry.observation.created_at),
                },
                "assertions": [
                    {
                        "id": a.id,
                        "assertion_type": a.assertion_type,
                        "subject": a.subject,
                        "subject_type": a.subject_type,
                        "predicate": a.predicate,
                        "object": a.object,
                        "object_type": a.object_type,
                        "created_at": _iso(a.created_at),
                    }
                    for a in entry.assertions
                ],
            }
            for entry in timeline
        ],
        "fragmentation": [asdict(c) for c in fragmentation],
        "audit": audit,
    }


class IngestRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    text: str = Field(min_length=1)
    mode: str = Field(default="llm", pattern="^(llm|replay)$")
    model: str | None = None
    base_url: str = "http://127.0.0.1:11434/v1"
    api_key: str | None = None
    timeout: float = Field(default=180.0, gt=0)
    structured_output: bool = True
    classify: bool = False
    replay_claims: Any = None
    replay_proposals: Any = None
    # Optional client-forwarded voice timing metadata when committing after preview.
    stt_ms: float | None = Field(default=None, ge=0.0)
    voice_provider: str | None = None


class PreviewClassifyRequest(BaseModel):
    """Isolated dry-run classification preview before committing an Observation."""

    model_config = ConfigDict(extra="forbid")

    text: str = Field(min_length=1)
    mode: str = Field(default="llm", pattern="^(llm|replay)$")
    model: str | None = None
    base_url: str = "http://127.0.0.1:11434/v1"
    api_key: str | None = None
    timeout: float = Field(default=180.0, gt=0)
    structured_output: bool = True
    replay_proposals: Any = None


def _serialize_classification_branch(branch: Any) -> dict[str, Any] | None:
    if branch is None:
        return None
    return {
        "status": branch.status,
        "isolated": True,
        "stored": False,
        "error_type": branch.error_type,
        "accepted": [
            {
                "semantic_type": p.semantic_type,
                "subject": p.candidate_subject_descriptor.label
                if p.candidate_subject_descriptor
                else None,
                "predicate": p.predicate,
                "object_text": p.object_text,
                "confidence": p.classification_confidence,
                "derivation_type": p.derivation_metadata.derivation_type,
                "engine": p.derivation_metadata.engine,
                "temporal_markers": [
                    {"label": m.label, "value": m.value} for m in p.temporal_markers
                ],
            }
            for p in branch.accepted
        ],
        "dropped": [
            {
                "reason_code": d.reason_code,
                "error_type": d.error_type,
                "details": [
                    {"type": det.type, "loc": list(det.loc), "msg": det.msg}
                    for det in d.details
                ],
            }
            for d in branch.dropped
        ],
    }


def _serialize_transcription(result: Any) -> dict[str, Any]:
    return {
        "transcript": result.text,
        "language": result.language,
        "language_probability": result.language_probability,
        "provider_used": result.provider_used,
        "model": result.model,
        "stt_ms": result.stt_ms,
        "audio_duration_s": result.audio_duration_s,
        "noise_reduced": result.noise_reduced,
        "fallback_reason": result.fallback_reason,
        "raw_attempts": list(result.raw_attempts),
    }


@app.get("/", response_class=HTMLResponse)
def index() -> HTMLResponse:
    if not INDEX_HTML.exists():
        raise HTTPException(status_code=500, detail="index.html is missing")
    return HTMLResponse(INDEX_HTML.read_text(encoding="utf-8"))


@app.get("/api/health")
def api_health() -> dict[str, Any]:
    """Read-only server health and client capability discovery endpoint."""
    db.initialize_database()
    snap = get_reality_snapshot()
    gemini_env = bool(
        (os.environ.get("GEMINI_API_KEY") or "").strip()
        or (os.environ.get("ZEHN_LLM_API_KEY") or "").strip()
    )
    voice_providers = _VOICE_SERVICE.available_providers()
    voice_ready = any(p["available"] for p in voice_providers if p["id"] != "auto")
    return {
        "status": "ok",
        "service": "zehn-api",
        "api_version": app.version,
        "core_tag": "v1.0-thesis",
        "default_model": DEFAULT_MODEL,
        "voice_enabled": voice_ready,
        "default_voice_provider": "auto",
        "voice_providers": voice_providers,
        "gemini_env_key_configured": gemini_env,
        "counts": {
            "observations": len(snap.observations),
            "assertions": len(snap.assertions),
            "entities": len(snap.entities),
            "relationships": len(snap.relationships),
        },
    }


@app.get("/api/logs")
def api_logs(limit: int = 100) -> dict[str, Any]:
    """Read-only operational timing and error log ring buffer (ephemeral, no secrets)."""
    bounded = max(1, min(limit, 200))
    items = list(_PROCESSING_LOGS)[-bounded:]
    items.reverse()
    return {"total": len(_PROCESSING_LOGS), "logs": items}


@app.delete("/api/logs")
def api_clear_logs() -> dict[str, Any]:
    """Clear the ephemeral in-memory diagnostic log buffer (never touches Reality DB)."""
    _PROCESSING_LOGS.clear()
    return {"cleared": True}


@app.get("/api/search")
def api_search(q: str = "") -> dict[str, Any]:
    """
    Pure read-only bilingual search across RealitySnapshot projections.
    Uses ``normalize_entity_label`` so Persian/Arabic variants (ي/ی, ك/ک, ZWNJ)
    and casing match transparently without mutating Reality.
    """
    needle = normalize_entity_label(q)
    if not needle:
        return {
            "query": q,
            "entities": [],
            "relationships": [],
            "observations": [],
        }

    db.initialize_database()
    snap = get_reality_snapshot()
    profiles = build_all_entity_profiles(snap)
    graph = build_graph_projection(snap)
    timeline = build_timeline(snap)
    ent_names = {n.id: n.name for n in graph.nodes}

    matched_entities: list[dict[str, Any]] = []
    for prof in profiles:
        matched_in: list[str] = []
        if needle in normalize_entity_label(prof.entity.name):
            matched_in.append("name")
        if needle in normalize_entity_label(prof.entity.entity_type):
            matched_in.append("type")
        for attr in prof.attributes:
            if needle in normalize_entity_label(attr.key) or needle in normalize_entity_label(
                str(attr.current_value or "")
            ):
                matched_in.append(f"attribute:{attr.key}")
        if matched_in:
            matched_entities.append(
                {
                    "id": prof.entity.id,
                    "name": prof.entity.name,
                    "entity_type": prof.entity.entity_type,
                    "attributes": dict(prof.entity.attributes),
                    "outgoing_count": len(prof.outgoing),
                    "incoming_count": len(prof.incoming),
                    "supporting_observations_count": len(prof.supporting_observation_ids),
                    "matched_in": matched_in,
                }
            )

    matched_relationships: list[dict[str, Any]] = []
    for edge in graph.edges:
        src_name = ent_names.get(edge.source_id, "")
        tgt_name = ent_names.get(edge.target_id, "")
        if (
            needle in normalize_entity_label(edge.relation_type)
            or needle in normalize_entity_label(src_name)
            or needle in normalize_entity_label(tgt_name)
            or needle in normalize_entity_label(edge.observation_text)
        ):
            matched_relationships.append(
                {
                    "relationship_id": edge.relationship_id,
                    "source_entity_id": edge.source_id,
                    "source_entity_name": src_name,
                    "relation_type": edge.relation_type,
                    "target_entity_id": edge.target_id,
                    "target_entity_name": tgt_name,
                    "assertion_id": edge.assertion_id,
                    "observation_id": edge.observation_id,
                    "observation_text": edge.observation_text,
                }
            )

    matched_observations: list[dict[str, Any]] = []
    for entry in timeline:
        hit = needle in normalize_entity_label(entry.observation.raw_text)
        if not hit:
            for a in entry.assertions:
                if (
                    needle in normalize_entity_label(a.subject)
                    or needle in normalize_entity_label(a.predicate)
                    or needle in normalize_entity_label(a.object)
                ):
                    hit = True
                    break
        if hit:
            matched_observations.append(
                {
                    "id": entry.observation.id,
                    "raw_text": entry.observation.raw_text,
                    "created_at": _iso(entry.observation.created_at),
                    "assertions": [
                        {
                            "id": a.id,
                            "assertion_type": a.assertion_type,
                            "subject": a.subject,
                            "subject_type": a.subject_type,
                            "predicate": a.predicate,
                            "object": a.object,
                            "object_type": a.object_type,
                            "created_at": _iso(a.created_at),
                        }
                        for a in entry.assertions
                    ],
                }
            )

    return {
        "query": q,
        "entities": matched_entities,
        "relationships": matched_relationships,
        "observations": matched_observations,
    }


@app.get("/api/snapshot")
def api_snapshot() -> dict[str, Any]:
    return _snapshot_payload()


@app.get("/api/entities/{entity_id}")
def api_entity(entity_id: int) -> dict[str, Any]:
    db.initialize_database()
    profile = build_entity_profile(get_reality_snapshot(), entity_id)
    if profile is None:
        raise HTTPException(status_code=404, detail=f"Entity #{entity_id} not found")
    return _serialize_profile(profile)


@app.get("/api/trace/{relationship_id}")
def api_trace(relationship_id: int) -> dict[str, Any]:
    db.initialize_database()
    trace = get_full_trace(relationship_id)
    if trace is None:
        raise HTTPException(status_code=404, detail=f"Relationship #{relationship_id} not found")
    rel, assertion, obs = trace
    return {
        "relationship": {
            "id": rel.id,
            "source_entity_id": rel.source_entity_id,
            "target_entity_id": rel.target_entity_id,
            "relation_type": rel.relation_type,
            "assertion_id": rel.assertion_id,
            "created_at": _iso(rel.created_at),
        },
        "assertion": {
            "id": assertion.id,
            "observation_id": assertion.observation_id,
            "assertion_type": assertion.assertion_type,
            "subject": assertion.subject,
            "subject_type": assertion.subject_type,
            "predicate": assertion.predicate,
            "object": assertion.object,
            "object_type": assertion.object_type,
            "metadata": assertion.metadata,
            "created_at": _iso(assertion.created_at),
        },
        "observation": {
            "id": obs.id,
            "raw_text": obs.raw_text,
            "created_at": _iso(obs.created_at),
        },
    }


@app.get("/api/audit")
def api_audit() -> dict[str, Any]:
    db.initialize_database()
    snap = get_reality_snapshot()
    obs_ids = [o.id for o in snap.observations if o.id is not None]
    return _serialize_audit_records(obs_ids)


@app.post("/api/ingest")
def api_ingest(req: IngestRequest) -> dict[str, Any]:
    if not req.text.strip():
        raise HTTPException(status_code=422, detail="Observation text must not be blank")

    t_total_start = time.perf_counter()
    db.initialize_database()
    sanitized_provider = _sanitize_provider_url(req.base_url)
    resolved_api_key = _resolve_api_key(req.api_key, req.base_url)

    try:
        if req.mode == "replay":
            if req.replay_claims is None:
                raise HTTPException(status_code=422, detail="replay_claims is required when mode='replay'")
            runtime = create_runtime(
                replay_steps=[req.replay_claims],
                replay_classification_steps=(
                    [req.replay_proposals] if req.replay_proposals is not None else None
                ),
                classify=req.classify,
            )
        else:
            if not req.model or not req.model.strip():
                raise HTTPException(status_code=422, detail="model is required when mode='llm'")
            runtime = create_runtime(
                model=req.model,
                base_url=req.base_url,
                api_key=resolved_api_key,
                timeout=req.timeout,
                structured_output=req.structured_output,
                classify=req.classify,
            )
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc

    t_ext_start = time.perf_counter()
    run = runtime.ingest(req.text)
    extraction_ms = round((time.perf_counter() - t_ext_start) * 1000.0, 1)

    outcomes_data = [
        {
            "assertion_id": o.assertion.id,
            "assertion_type": o.assertion.assertion_type,
            "subject": o.assertion.subject,
            "subject_type": o.assertion.subject_type,
            "predicate": o.assertion.predicate,
            "object": o.assertion.object,
            "object_type": o.assertion.object_type,
            "subject_entity_id": o.subject_entity.id,
            "object_entity_id": o.object_entity.id if o.object_entity else None,
            "relationship_id": o.relationship.id if o.relationship else None,
        }
        for o in run.outcomes
    ]

    classification_data: dict[str, Any] | None = None
    classification_ms: float | None = None
    if run.observation is not None:
        t_cls_start = time.perf_counter()
        branch = runtime.classify_isolated(run.observation)
        if branch is not None:
            classification_ms = round((time.perf_counter() - t_cls_start) * 1000.0, 1)
            classification_data = _serialize_classification_branch(branch)

    snapshot = _snapshot_payload()
    total_ms = round((time.perf_counter() - t_total_start) * 1000.0, 1)
    error_str = f"{type(run.error).__name__}: {run.error}" if run.error else None
    telemetry = _record_log(
        {
            "timestamp": _iso(datetime.now(timezone.utc)),
            "event": "ingest_voice_commit" if req.voice_provider else "ingest_text",
            "status": "ok" if run.status == "ok" else "failed",
            "mode": req.mode,
            "model": req.model or "replay",
            "provider_url": sanitized_provider if req.mode == "llm" else "replay",
            "voice_provider": req.voice_provider,
            "observation_id": run.observation.id if run.observation else None,
            "text_preview": req.text.strip()[:80],
            "accepted_count": len(outcomes_data),
            "normalization_drops": run.normalization_drops,
            "validation_drops": run.validation_drops,
            "provider_attempts": run.provider_attempts,
            "stt_ms": req.stt_ms,
            "extraction_ms": extraction_ms,
            "classification_ms": classification_ms,
            "total_ms": total_ms,
            "error": error_str,
        }
    )

    return {
        "reality": {
            "status": "ok" if run.status == "ok" else "failed",
            "error": error_str,
            "observation": {
                "id": run.observation.id,
                "raw_text": run.observation.raw_text,
                "created_at": _iso(run.observation.created_at),
            }
            if run.observation
            else None,
            "outcomes": outcomes_data,
            "normalization_drops": run.normalization_drops,
            "validation_drops": run.validation_drops,
            "provider_attempts": run.provider_attempts,
        },
        "classification_side_branch": classification_data,
        "telemetry": telemetry,
        "snapshot": snapshot,
    }


@app.post("/api/preview/classify")
def api_preview_classify(req: PreviewClassifyRequest) -> dict[str, Any]:
    """
    Isolated side-branch preview BEFORE committing an Observation.
    Writes ZERO rows to Reality DB or Audit DB (RFC-004 I-31 / I-32).
    """
    if not req.text.strip():
        raise HTTPException(status_code=422, detail="Text must not be blank")

    t0 = time.perf_counter()
    sanitized_provider = _sanitize_provider_url(req.base_url)
    resolved_api_key = _resolve_api_key(req.api_key, req.base_url)

    try:
        if req.mode == "replay":
            runtime = create_runtime(
                replay_steps=[[]],
                replay_classification_steps=[
                    req.replay_proposals if req.replay_proposals is not None else []
                ],
                classify=True,
            )
        else:
            if not req.model or not req.model.strip():
                raise HTTPException(status_code=422, detail="model is required when mode='llm'")
            runtime = create_runtime(
                model=req.model,
                base_url=req.base_url,
                api_key=resolved_api_key,
                timeout=req.timeout,
                structured_output=req.structured_output,
                classify=True,
            )
    except ValueError as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc

    # Ephemeral draft Observation (id=0, never persisted to SQLite).
    draft_obs = Observation(id=0, raw_text=req.text.strip())
    branch = runtime.classify_isolated(draft_obs)
    classification_ms = round((time.perf_counter() - t0) * 1000.0, 1)
    serialized = _serialize_classification_branch(branch)

    telemetry = _record_log(
        {
            "timestamp": _iso(datetime.now(timezone.utc)),
            "event": "preview_classify",
            "status": "ok" if branch and branch.status == "ok" else "failed",
            "mode": req.mode,
            "model": req.model or "replay",
            "provider_url": sanitized_provider if req.mode == "llm" else "replay",
            "observation_id": None,
            "text_preview": req.text.strip()[:80],
            "accepted_count": len(branch.accepted) if branch else 0,
            "normalization_drops": 0,
            "validation_drops": len(branch.dropped) if branch else 0,
            "provider_attempts": branch.calls if branch else 0,
            "stt_ms": None,
            "extraction_ms": None,
            "classification_ms": classification_ms,
            "total_ms": classification_ms,
            "error": branch.error_type if branch and branch.error_type else None,
        }
    )

    return {
        "text": req.text.strip(),
        "isolated": True,
        "stored": False,
        "classification_side_branch": serialized,
        "classification_ms": classification_ms,
        "telemetry": telemetry,
    }


@app.post("/api/voice/transcribe")
def api_voice_transcribe(
    file: UploadFile = File(...),
    provider: str = Form("auto"),
    language: str = Form("auto"),
    noise_reduction: bool = Form(True),
    whisper_model: str = Form(DEFAULT_WHISPER_MODEL),
    gemini_model: str = Form(DEFAULT_GEMINI_AUDIO_MODEL),
    api_key: str | None = Form(None),
) -> dict[str, Any]:
    """
    Stage-1 Voice STT endpoint (Preview-before-Commit).
    Transcribes uploaded 16-bit PCM WAV via pluggable VoiceService without
    touching Reality DB so the user can review/edit before committing.
    """
    t0 = time.perf_counter()
    wav_bytes = file.file.read()
    clean_key = api_key.strip() if api_key and api_key.strip() else None

    try:
        result = _VOICE_SERVICE.transcribe(
            wav_bytes,
            provider=provider,
            language=language,
            noise_reduction=noise_reduction,
            api_key=clean_key,
            whisper_model=whisper_model,
            gemini_model=gemini_model,
        )
    except STTInvalidAudio as exc:
        _record_log(
            {
                "timestamp": _iso(datetime.now(timezone.utc)),
                "event": "voice_transcribe",
                "status": "failed",
                "mode": "voice",
                "model": whisper_model,
                "provider_url": provider,
                "voice_provider": provider,
                "observation_id": None,
                "text_preview": "",
                "accepted_count": 0,
                "normalization_drops": 0,
                "validation_drops": 0,
                "provider_attempts": 0,
                "stt_ms": round((time.perf_counter() - t0) * 1000.0, 1),
                "extraction_ms": None,
                "classification_ms": None,
                "total_ms": round((time.perf_counter() - t0) * 1000.0, 1),
                "error": str(exc),
            }
        )
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except STTProviderUnavailable as exc:
        _record_log(
            {
                "timestamp": _iso(datetime.now(timezone.utc)),
                "event": "voice_transcribe",
                "status": "failed",
                "mode": "voice",
                "model": whisper_model,
                "provider_url": provider,
                "voice_provider": provider,
                "observation_id": None,
                "text_preview": "",
                "accepted_count": 0,
                "normalization_drops": 0,
                "validation_drops": 0,
                "provider_attempts": 1,
                "stt_ms": round((time.perf_counter() - t0) * 1000.0, 1),
                "extraction_ms": None,
                "classification_ms": None,
                "total_ms": round((time.perf_counter() - t0) * 1000.0, 1),
                "error": str(exc),
            }
        )
        raise HTTPException(status_code=503, detail=str(exc)) from exc

    total_ms = round((time.perf_counter() - t0) * 1000.0, 1)
    telemetry = _record_log(
        {
            "timestamp": _iso(datetime.now(timezone.utc)),
            "event": "voice_transcribe",
            "status": "ok",
            "mode": "voice",
            "model": result.model,
            "provider_url": result.provider_used,
            "voice_provider": result.provider_used,
            "fallback_reason": result.fallback_reason,
            "observation_id": None,
            "text_preview": result.text[:80],
            "accepted_count": 0,
            "normalization_drops": 0,
            "validation_drops": 0,
            "provider_attempts": len(result.raw_attempts) or 1,
            "stt_ms": result.stt_ms,
            "extraction_ms": None,
            "classification_ms": None,
            "total_ms": total_ms,
            "error": None,
        }
    )

    return {
        **_serialize_transcription(result),
        "telemetry": telemetry,
    }


@app.post("/api/ingest/voice")
def api_ingest_voice(
    file: UploadFile = File(...),
    voice_provider: str = Form("auto"),
    language: str = Form("auto"),
    noise_reduction: bool = Form(True),
    whisper_model: str = Form(DEFAULT_WHISPER_MODEL),
    gemini_model: str = Form(DEFAULT_GEMINI_AUDIO_MODEL),
    mode: str = Form("llm"),
    model: str | None = Form(None),
    base_url: str = Form("http://127.0.0.1:11434/v1"),
    api_key: str | None = Form(None),
    timeout: float = Form(180.0),
    structured_output: bool = Form(True),
    classify: bool = Form(False),
) -> dict[str, Any]:
    """
    One-shot hands-free Voice -> STT -> Reality Engine -> Snapshot pipeline.
    Preserves full per-stage telemetry (stt_ms, extraction_ms, classification_ms, total_ms).
    """
    t_total_start = time.perf_counter()
    wav_bytes = file.file.read()
    clean_key = api_key.strip() if api_key and api_key.strip() else None

    try:
        stt_result = _VOICE_SERVICE.transcribe(
            wav_bytes,
            provider=voice_provider,
            language=language,
            noise_reduction=noise_reduction,
            api_key=clean_key,
            whisper_model=whisper_model,
            gemini_model=gemini_model,
        )
    except STTInvalidAudio as exc:
        raise HTTPException(status_code=422, detail=str(exc)) from exc
    except STTProviderUnavailable as exc:
        raise HTTPException(status_code=503, detail=str(exc)) from exc

    if not stt_result.text.strip():
        raise HTTPException(
            status_code=422,
            detail="No speech detected in audio clip (empty transcript).",
        )

    ingest_res = api_ingest(
        IngestRequest(
            text=stt_result.text,
            mode=mode,
            model=model,
            base_url=base_url,
            api_key=clean_key,
            timeout=timeout,
            structured_output=structured_output,
            classify=classify,
            stt_ms=stt_result.stt_ms,
            voice_provider=stt_result.provider_used,
        )
    )
    # Keep end-to-end wall clock accurate in the returned payload too.
    ingest_res["telemetry"]["total_ms"] = round((time.perf_counter() - t_total_start) * 1000.0, 1)
    return {
        "transcription": _serialize_transcription(stt_result),
        **ingest_res,
    }


@app.post("/api/demo/seed")
def api_demo_seed(reset: bool = True) -> dict[str, Any]:
    """
    Demo-only endpoint: optionally resets local demo DB files and runs a
    curated bilingual (EN + FA) showcase through create_runtime(), including
    valid claims, attribute evolution, and firewall drops.
    """
    if reset:
        for path in (Path(db.DB_PATH), audit_path_for()):
            if path.exists():
                path.unlink()
    db.initialize_database()

    demo_script = [
        (
            "Mehrsan studies at Urmia University.",
            [
                {
                    "assertion_type": "relationship",
                    "subject_text": "Mehrsan",
                    "subject_type": "Person",
                    "predicate": "studies_at",
                    "object_text": "Urmia University",
                    "object_type": "University",
                },
                "malformed_string_fragment",
                {
                    "assertion_type": "relationship",
                    "subject_text": "Mehrsan",
                    "subject_type": "Person",
                    "predicate": "studies_at",
                    "object_text": "Fake",
                    "object_type": "University",
                    "entity_uuid": "smuggled-authority-id",
                },
            ],
        ),
        (
            "Mehrsan is happy about the Reality Engine progress.",
            [
                {
                    "assertion_type": "attribute",
                    "subject_text": "Mehrsan",
                    "subject_type": "Person",
                    "predicate": "mood",
                    "object_text": "happy",
                }
            ],
        ),
        (
            "Mehrsan is focused before the thesis defense.",
            [
                {
                    "assertion_type": "attribute",
                    "subject_text": "Mehrsan",
                    "subject_type": "Person",
                    "predicate": "mood",
                    "object_text": "focused",
                },
                {
                    "assertion_type": "unsupported_kind",
                    "subject_text": "Mehrsan",
                    "subject_type": "Person",
                    "predicate": "x",
                    "object_text": "y",
                },
            ],
        ),
        (
            "سارا در شرکت آکمه کار می‌کند و با مهرسان همکار است.",
            [
                {
                    "assertion_type": "relationship",
                    "subject_text": "سارا",
                    "subject_type": "Person",
                    "predicate": "works_at",
                    "object_text": "شرکت آکمه",
                    "object_type": "Company",
                },
                {
                    "assertion_type": "relationship",
                    "subject_text": "سارا",
                    "subject_type": "Person",
                    "predicate": "collaborates_with",
                    "object_text": "Mehrsan",
                    "object_type": "Person",
                },
            ],
        ),
    ]

    runtime = create_runtime(replay_steps=[claims for _, claims in demo_script])
    for sentence, _ in demo_script:
        runtime.ingest(sentence)

    return _snapshot_payload()
