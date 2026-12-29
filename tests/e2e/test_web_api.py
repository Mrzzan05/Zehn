"""
Tests for Zehn's lightweight FastAPI visualization & demo server (web/app.py).
Lives in tests/e2e/ to inherit the isolated temp SQLite database fixture.
"""

import ast
import json
from pathlib import Path

from fastapi.testclient import TestClient

from reality import db
from tests.support.stub_llm_server import StubLLMServer, chat_completion
from voice import TranscriptionResult, VoiceService, make_sine_wav
import web.app as web_app_module
from web.app import app

WEB_SOURCE = Path(__file__).resolve().parents[2] / "web" / "app.py"


def _imported_modules(path: Path) -> set[str]:
    tree = ast.parse(path.read_text(encoding="utf-8"))
    modules: set[str] = set()
    for node in ast.walk(tree):
        if isinstance(node, ast.Import):
            modules.update(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom) and node.module:
            modules.add(node.module)
    return modules


def test_index_and_empty_snapshot_render_cleanly():
    client = TestClient(app)

    home = client.get("/")
    assert home.status_code == 200
    assert "Zehn — Personal Reality Explorer" in home.text

    snap = client.get("/api/snapshot")
    assert snap.status_code == 200
    assert snap.json()["counts"] == {
        "observations": 0,
        "assertions": 0,
        "entities": 0,
        "relationships": 0,
        "audit_drops": 0,
        "fragmentation_clusters": 0,
    }


def test_demo_seed_populates_reality_provenance_attribute_history_and_audit():
    client = TestClient(app)

    seeded = client.post("/api/demo/seed?reset=true")
    assert seeded.status_code == 200
    data = seeded.json()
    assert data["counts"]["observations"] == 4
    assert data["counts"]["relationships"] == 3
    assert data["counts"]["audit_drops"] == 3

    # Inspect entity profile for Mehrsan (#1): mood evolved happy -> focused.
    profile = client.get("/api/entities/1")
    assert profile.status_code == 200
    mood = next(a for a in profile.json()["attributes"] if a["key"] == "mood")
    assert mood["current_value"] == "focused"
    assert [h["value"] for h in mood["history"]] == ["happy", "focused"]

    # Inspect Relationship -> Assertion -> Observation trace.
    trace = client.get("/api/trace/1")
    assert trace.status_code == 200
    assert trace.json()["observation"]["raw_text"] == "Mehrsan studies at Urmia University."

    # Audit endpoint returns persisted drops read-only.
    audit = client.get("/api/audit")
    assert audit.status_code == 200
    assert audit.json()["total_drops"] == 3


def test_ingest_over_stub_llm_server_with_isolated_classification_side_branch():
    client = TestClient(app)
    rel = {
        "assertion_type": "relationship",
        "subject_text": "Sara",
        "subject_type": "Person",
        "predicate": "works_at",
        "object_text": "Acme",
        "object_type": "Company",
    }
    proposal = {
        "source_observation_id": "1",
        "semantic_type": "Fact",
        "candidate_subject_descriptor": {"label": "Sara", "attributes": []},
        "predicate": "works_at",
        "object_text": "Acme",
        "temporal_markers": [],
        "classification_confidence": 0.9,
        "derivation_metadata": {"derivation_type": "explicit", "engine": "qwen-stub"},
    }

    with StubLLMServer() as server:
        server.add_json(chat_completion(json.dumps({"claims": [rel]})))
        server.add_json(chat_completion(json.dumps({"proposals": [proposal]})))

        res = client.post(
            "/api/ingest",
            json={
                "text": "Sara works at Acme",
                "mode": "llm",
                "model": "qwen-stub",
                "base_url": server.base_url,
                "classify": True,
            },
        )

    assert res.status_code == 200
    body = res.json()
    assert body["reality"]["status"] == "ok"
    assert len(body["reality"]["outcomes"]) == 1
    assert body["classification_side_branch"]["isolated"] is True
    assert body["classification_side_branch"]["stored"] is False
    assert len(body["classification_side_branch"]["accepted"]) == 1
    assert body["snapshot"]["counts"]["relationships"] == 1


def test_web_app_is_strictly_a_thin_presentation_layer():
    imported = _imported_modules(WEB_SOURCE)
    forbidden = (
        "sqlite3",
        "reality.repository",
        "reality.orchestrator",
        "reality.audit_store",
        "reality.providers",
        "reality.classification",
        "reality.extraction",
    )
    offenders = sorted(
        m for m in imported if any(m == f or m.startswith(f + ".") for f in forbidden)
    )
    assert offenders == []


def test_health_and_bilingual_read_only_search():
    client = TestClient(app)

    health = client.get("/api/health")
    assert health.status_code == 200
    hbody = health.json()
    assert hbody["status"] == "ok"
    assert hbody["api_version"] == "0.6.0"
    assert hbody["core_tag"] == "v1.0-thesis"
    assert hbody["default_model"] == "gemma3:4b"
    assert hbody["default_voice_provider"] == "auto"
    provider_ids = {p["id"] for p in hbody["voice_providers"]}
    assert {"auto", "faster-whisper", "gemini", "tinyasr"}.issubset(provider_ids)
    assert hbody["counts"]["observations"] == 0

    # Empty search returns empty lists cleanly.
    empty = client.get("/api/search?q=   ")
    assert empty.status_code == 200
    assert empty.json()["entities"] == []
    assert empty.json()["relationships"] == []
    assert empty.json()["observations"] == []

    # Seed bilingual showcase and test EN + Persian Arabic-variant search.
    client.post("/api/demo/seed?reset=true")

    en = client.get("/api/search?q=focused")
    assert en.status_code == 200
    en_body = en.json()
    assert any(e["name"] == "Mehrsan" for e in en_body["entities"])
    assert any("focused" in o["raw_text"] for o in en_body["observations"])

    # Search using Arabic Kaf/Yeh (\u0643 / \u064a) to verify normalized Persian matching.
    fa = client.get("/api/search", params={"q": "شر\u0643ت"})
    assert fa.status_code == 200
    fa_body = fa.json()
    assert any(e["name"] == "شرکت آکمه" for e in fa_body["entities"])
    assert any(r["relation_type"] == "works_at" for r in fa_body["relationships"])
    assert len(fa_body["observations"]) >= 1


def test_ingest_records_stage_telemetry_and_logs_without_leaking_api_key():
    client = TestClient(app)
    client.delete("/api/logs")

    secret = "TEST-SECRET-API-KEY-DO-NOT-LEAK"
    rel = {
        "assertion_type": "relationship",
        "subject_text": "Matin",
        "subject_type": "Person",
        "predicate": "studies_at",
        "object_text": "Sharif University",
        "object_type": "University",
    }

    with StubLLMServer() as server:
        server.add_json(chat_completion(json.dumps({"claims": [rel]})))
        res = client.post(
            "/api/ingest",
            json={
                "text": "Matin studies at Sharif University",
                "mode": "llm",
                "model": "gemini-2.5-flash",
                "base_url": server.base_url,
                "api_key": secret,
            },
        )

    assert res.status_code == 200
    body = res.json()
    tel = body["telemetry"]
    assert tel["status"] == "ok"
    assert tel["model"] == "gemini-2.5-flash"
    assert tel["extraction_ms"] >= 0.0
    assert tel["total_ms"] >= tel["extraction_ms"]
    assert tel["classification_ms"] is None
    assert tel["accepted_count"] == 1
    assert secret not in json.dumps(body)

    logs_res = client.get("/api/logs")
    assert logs_res.status_code == 200
    logs_body = logs_res.json()
    assert logs_body["total"] >= 1
    assert logs_body["logs"][0]["model"] == "gemini-2.5-flash"
    assert secret not in json.dumps(logs_body)

    # Blank api_key string is sanitized cleanly to None (never raises ValueError).
    with StubLLMServer() as server:
        server.add_json(chat_completion(json.dumps({"claims": [rel]})))
        res_blank = client.post(
            "/api/ingest",
            json={
                "text": "Matin studies at Sharif University",
                "mode": "llm",
                "model": "gemma3:4b",
                "base_url": server.base_url,
                "api_key": "   ",
            },
        )
    assert res_blank.status_code == 200


class _FakeVoiceSTT:
    name = "faster-whisper"

    def __init__(self, text: str) -> None:
        self._text = text

    def is_available(self) -> bool:
        return True

    def transcribe(self, wav_bytes: bytes, *, language=None, prompt=None) -> TranscriptionResult:
        return TranscriptionResult(
            text=self._text,
            language=language or "fa",
            language_probability=0.99,
            provider_used=self.name,
            model="faster-whisper/small",
            stt_ms=128.4,
            audio_duration_s=0.6,
        )


def test_voice_transcribe_preview_classify_and_one_shot_voice_ingest(monkeypatch):
    client = TestClient(app)
    client.delete("/api/logs")
    fake_service = VoiceService(
        providers={"faster-whisper": _FakeVoiceSTT("سارا در شرکت آکمه کار می‌کند")}
    )
    monkeypatch.setattr(web_app_module, "_VOICE_SERVICE", fake_service)

    wav = make_sine_wav(duration_s=0.6)
    secret = "VOICE-SECRET-SHOULD-NEVER-APPEAR"

    # 1. Stage-1 Voice Transcribe (Preview before Commit): MUST NOT touch Reality DB.
    tr = client.post(
        "/api/voice/transcribe",
        files={"file": ("clip.wav", wav, "audio/wav")},
        data={
            "provider": "auto",
            "language": "fa",
            "noise_reduction": "true",
            "api_key": secret,
        },
    )
    assert tr.status_code == 200
    tr_body = tr.json()
    assert tr_body["transcript"] == "سارا در شرکت آکمه کار می‌کند"
    assert tr_body["provider_used"] == "faster-whisper"
    assert tr_body["noise_reduced"] is True
    assert tr_body["stt_ms"] == 128.4
    assert secret not in json.dumps(tr_body)
    assert client.get("/api/snapshot").json()["counts"]["observations"] == 0

    # 2. Isolated Side-Branch Preview BEFORE Commit: MUST NOT write to Reality DB.
    proposal = {
        "source_observation_id": "0",
        "semantic_type": "Fact",
        "candidate_subject_descriptor": {"label": "سارا", "attributes": []},
        "predicate": "works_at",
        "object_text": "شرکت آکمه",
        "temporal_markers": [],
        "classification_confidence": 0.91,
        "derivation_metadata": {"derivation_type": "explicit", "engine": "qwen-stub"},
    }
    with StubLLMServer() as server:
        server.add_json(chat_completion(json.dumps({"proposals": [proposal]})))
        prev = client.post(
            "/api/preview/classify",
            json={
                "text": tr_body["transcript"],
                "mode": "llm",
                "model": "qwen-stub",
                "base_url": server.base_url,
                "api_key": secret,
            },
        )
    assert prev.status_code == 200
    prev_body = prev.json()
    assert prev_body["isolated"] is True
    assert prev_body["stored"] is False
    assert len(prev_body["classification_side_branch"]["accepted"]) == 1
    assert secret not in json.dumps(prev_body)
    assert client.get("/api/snapshot").json()["counts"]["observations"] == 0

    # 3. One-shot Voice Ingest -> Reality Engine -> Snapshot with unified telemetry.
    rel = {
        "assertion_type": "relationship",
        "subject_text": "سارا",
        "subject_type": "Person",
        "predicate": "works_at",
        "object_text": "شرکت آکمه",
        "object_type": "Company",
    }
    with StubLLMServer() as server:
        server.add_json(chat_completion(json.dumps({"claims": [rel]})))
        ing = client.post(
            "/api/ingest/voice",
            files={"file": ("clip.wav", wav, "audio/wav")},
            data={
                "voice_provider": "auto",
                "language": "fa",
                "model": "qwen-stub",
                "base_url": server.base_url,
                "api_key": secret,
            },
        )
    assert ing.status_code == 200
    ing_body = ing.json()
    assert ing_body["transcription"]["transcript"] == "سارا در شرکت آکمه کار می‌کند"
    assert ing_body["reality"]["status"] == "ok"
    assert ing_body["telemetry"]["stt_ms"] == 128.4
    assert ing_body["telemetry"]["extraction_ms"] >= 0.0
    assert ing_body["snapshot"]["counts"]["observations"] == 1
    assert ing_body["snapshot"]["counts"]["relationships"] == 1
    assert secret not in json.dumps(ing_body)
    assert secret not in json.dumps(client.get("/api/logs").json())
