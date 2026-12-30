package com.zehn.app

import com.zehn.app.data.AsyncJobStatusDto
import com.zehn.app.data.EntityCategory
import com.zehn.app.data.GraphEdgeDto
import com.zehn.app.data.GraphNodeDto
import com.zehn.app.data.HealthResponse
import com.zehn.app.data.IngestRequestDto
import com.zehn.app.data.IngestResponse
import com.zehn.app.data.MergeResponse
import com.zehn.app.data.PendingOutboxEntry
import com.zehn.app.data.PreviewClassifyResponse
import com.zehn.app.data.RetractResponse
import com.zehn.app.data.ServerLogsResponse
import com.zehn.app.data.SnapshotResponse
import com.zehn.app.data.TraceResponse
import com.zehn.app.data.TranscribeResponse
import com.zehn.app.data.displayString
import com.zehn.app.data.extractServerErrorDetail
import com.zehn.app.data.localSearchSnapshot
import com.zehn.app.data.normalizeBilingualQuery
import com.zehn.app.data.normalizeServerUrl
import com.zehn.app.ui.components.formatCompactTimestamp
import com.zehn.app.ui.components.formatElapsedTimer
import com.zehn.app.ui.graph.ForceDirectedLayout
import com.zehn.app.ui.graph.ObsidianGraphPhysics
import com.zehn.app.ui.graph.Vec2
import com.zehn.app.ui.theme.toPersianDigits
import com.zehn.app.voice.computeNormalizedRms
import com.zehn.app.voice.encodePcm16AsWav
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndCategoryTest {
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    @Test
    fun entityCategoryMappingCoversCommonTypesAndPreservesUnknownAsOther() {
        assertEquals(EntityCategory.PEOPLE, EntityCategory.fromEntityType("Person"))
        assertEquals(EntityCategory.PLACES_ORGS, EntityCategory.fromEntityType("University"))
        assertEquals(EntityCategory.PLACES_ORGS, EntityCategory.fromEntityType("Company"))
        assertEquals(EntityCategory.PROJECTS_TOPICS, EntityCategory.fromEntityType("Course"))
        assertEquals(EntityCategory.PROJECTS_TOPICS, EntityCategory.fromEntityType("Project"))
        assertEquals(EntityCategory.EVENTS, EntityCategory.fromEntityType("Meeting"))
        assertEquals(EntityCategory.OTHER, EntityCategory.fromEntityType("Spacecraft"))
    }

    @Test
    fun normalizeServerUrlHandlesBareHostAndTrailingSlash() {
        assertEquals("http://127.0.0.1:8000", normalizeServerUrl("127.0.0.1:8000/"))
        assertEquals("http://192.168.1.12:8000", normalizeServerUrl("http://192.168.1.12:8000///"))
        assertEquals("http://127.0.0.1:8000", normalizeServerUrl("   "))
    }

    @Test
    fun bilingualNormalizationMatchesPersianAndArabicVariants() {
        val a = normalizeBilingualQuery("شرکت\u200cآکمه")
        val b = normalizeBilingualQuery("شر\u0643ت آ\u0643مه")
        assertEquals("شرکت آکمه", a)
        assertEquals(a, b)
    }

    @Test
    fun deserializesRealSnapshotAndRunsOfflineBilingualSearch() {
        val raw = """
            {
              "counts": {
                "observations": 2,
                "assertions": 3,
                "entities": 3,
                "relationships": 1,
                "audit_drops": 1,
                "fragmentation_clusters": 1
              },
              "graph": {
                "nodes": [
                  {"id": 1, "name": "Mehrsan", "entity_type": "Person", "attributes": {"mood": "focused"}, "in_degree": 0, "out_degree": 1},
                  {"id": 2, "name": "شرکت آکمه", "entity_type": "Company", "attributes": {}, "in_degree": 1, "out_degree": 0}
                ],
                "edges": [
                  {
                    "relationship_id": 1,
                    "source_id": 1,
                    "target_id": 2,
                    "relation_type": "works_at",
                    "assertion_id": 1,
                    "observation_id": 1,
                    "observation_text": "مهرسان در شرکت آکمه کار می‌کند."
                  }
                ]
              },
              "profiles": [
                {
                  "entity": {"id": 1, "name": "Mehrsan", "entity_type": "Person", "attributes": {"mood": "focused"}, "created_at": "2026-12-28T10:15:29+00:00", "updated_at": "2026-12-28T10:15:29+00:00"},
                  "attributes": [
                    {
                      "key": "mood",
                      "current_value": "focused",
                      "latest_assertion_id": 3,
                      "latest_observation_id": 2,
                      "latest_observation_text": "Mehrsan is focused.",
                      "history": [
                        {"assertion_id": 2, "observation_id": 1, "observation_text": "Mehrsan is happy.", "value": "happy", "asserted_at": "2026-12-28T10:15:29+00:00"},
                        {"assertion_id": 3, "observation_id": 2, "observation_text": "Mehrsan is focused.", "value": "focused", "asserted_at": "2026-12-28T10:16:29+00:00"}
                      ]
                    }
                  ],
                  "outgoing": [
                    {
                      "relationship_id": 1,
                      "relation_type": "works_at",
                      "source_entity_id": 1,
                      "source_entity_name": "Mehrsan",
                      "target_entity_id": 2,
                      "target_entity_name": "شرکت آکمه",
                      "assertion_id": 1,
                      "observation_id": 1,
                      "observation_text": "مهرسان در شرکت آکمه کار می‌کند.",
                      "created_at": "2026-12-28T10:15:29+00:00"
                    }
                  ],
                  "incoming": [],
                  "supporting_observation_ids": [1, 2]
                },
                {
                  "entity": {"id": 2, "name": "شرکت آکمه", "entity_type": "Company", "attributes": {}, "created_at": "2026-12-28T10:15:29+00:00", "updated_at": "2026-12-28T10:15:29+00:00"},
                  "attributes": [],
                  "outgoing": [],
                  "incoming": [],
                  "supporting_observation_ids": [1]
                }
              ],
              "timeline": [
                {
                  "observation": {"id": 1, "raw_text": "مهرسان در شرکت آکمه کار می‌کند.", "created_at": "2026-12-28T10:15:29+00:00"},
                  "assertions": [
                    {"id": 1, "assertion_type": "relationship", "subject": "Mehrsan", "subject_type": "Person", "predicate": "works_at", "object": "شرکت آکمه", "object_type": "Company", "created_at": "2026-12-28T10:15:29+00:00"}
                  ]
                }
              ],
              "fragmentation": [
                {"entity_type": "Person", "entity_ids": [1, 10], "names": ["Mehrsan", "mehrsan"], "normalized_key": "mehrsan"}
              ],
              "audit": {
                "total_drops": 1,
                "records": [
                  {
                    "id": 1,
                    "recorded_at": "2026-12-28T10:15:29+00:00",
                    "observation_id": 1,
                    "stage": "normalization",
                    "reason_preview": "Fragment is not a dictionary.",
                    "reason_truncated": false,
                    "reason_hash": "abc",
                    "payload_preview": "{\"value\":\"bad\"}",
                    "payload_truncated": false,
                    "payload_hash": "def",
                    "snapshot_version": 1
                  }
                ]
              }
            }
        """.trimIndent()

        val snap = json.decodeFromString<SnapshotResponse>(raw)
        assertEquals(2, snap.counts.observations)
        assertEquals(1, snap.audit.records.size)
        assertEquals("focused", snap.profiles.first().attributes.first().currentValue.displayString())
        assertEquals(2, snap.profiles.first().attributes.first().history.size)

        val searchFa = localSearchSnapshot(snap, "شر\u0643ت")
        assertTrue(searchFa.entities.any { it.name == "شرکت آکمه" })
        assertEquals(1, searchFa.relationships.size)
        assertEquals(1, searchFa.observations.size)
    }

    @Test
    fun deserializesHealthTraceAndIsolatedClassificationSideBranch() {
        val health = json.decodeFromString<HealthResponse>(
            """{"status":"ok","service":"zehn-api","api_version":"0.5.0","core_tag":"v1.0-thesis","default_model":"gemma3:4b","voice_enabled":false,"counts":{"observations":4,"assertions":5,"entities":4,"relationships":3}}""",
        )
        assertEquals("ok", health.status)
        assertFalse(health.voiceEnabled)

        val ingest = json.decodeFromString<IngestResponse>(
            """
            {
              "reality": {
                "status": "ok",
                "error": null,
                "observation": {"id": 1, "raw_text": "Sara works at Acme", "created_at": "2026-12-28T10:00:00+00:00"},
                "outcomes": [
                  {"assertion_id": 1, "assertion_type": "relationship", "subject": "Sara", "subject_type": "Person", "predicate": "works_at", "object": "Acme", "object_type": "Company", "subject_entity_id": 1, "object_entity_id": 2, "relationship_id": 1}
                ],
                "normalization_drops": 0,
                "validation_drops": 0,
                "provider_attempts": 1
              },
              "classification_side_branch": {
                "status": "ok",
                "isolated": true,
                "stored": false,
                "error_type": null,
                "accepted": [
                  {"semantic_type": "Fact", "subject": "Sara", "predicate": "works_at", "object_text": "Acme", "confidence": 0.92, "derivation_type": "explicit", "engine": "gemma3:4b", "temporal_markers": []}
                ],
                "dropped": []
              },
              "snapshot": {}
            }
            """.trimIndent(),
        )
        assertEquals("ok", ingest.reality.status)
        assertTrue(ingest.classificationSideBranch!!.isolated)
        assertFalse(ingest.classificationSideBranch!!.stored)
        assertEquals(0.92, ingest.classificationSideBranch!!.accepted.first().confidence!!, 0.001)

        val trace = json.decodeFromString<TraceResponse>(
            """
            {
              "relationship": {"id": 1, "source_entity_id": 1, "target_entity_id": 2, "relation_type": "works_at", "assertion_id": 1, "created_at": "2026-12-28T10:00:00+00:00"},
              "assertion": {"id": 1, "observation_id": 1, "assertion_type": "relationship", "subject": "Sara", "subject_type": "Person", "predicate": "works_at", "object": "Acme", "object_type": "Company", "metadata": null, "created_at": "2026-12-28T10:00:00+00:00"},
              "observation": {"id": 1, "raw_text": "Sara works at Acme", "created_at": "2026-12-28T10:00:00+00:00"}
            }
            """.trimIndent(),
        )
        assertEquals("Sara works at Acme", trace.observation.rawText)
    }

    @Test
    fun ingestRequestAlwaysSerializesDefaultModelAndModeFields() {
        val req = IngestRequestDto(
            text = "متین یکی از دوستای صمیمی من هستش",
            mode = "llm",
            model = "gemma3:4b",
            baseUrl = "http://127.0.0.1:11434/v1",
            classify = false,
        )
        val encoded = json.encodeToString(req)
        assertTrue(encoded.contains("\"model\":\"gemma3:4b\""))
        assertTrue(encoded.contains("\"mode\":\"llm\""))
        assertTrue(encoded.contains("\"base_url\":\"http://127.0.0.1:11434/v1\""))
        assertTrue(encoded.contains("\"classify\":false"))
    }

    @Test
    fun deserializesTelemetryAndServerLogsResponse() {
        val raw = """
            {
              "total": 1,
              "logs": [
                {
                  "id": 7,
                  "timestamp": "2026-12-29T10:00:00+00:00",
                  "event": "ingest_text",
                  "status": "ok",
                  "mode": "llm",
                  "model": "gemini-2.5-flash",
                  "provider_url": "https://generativelanguage.googleapis.com/v1beta/openai",
                  "observation_id": 15,
                  "text_preview": "Matin studies at Sharif",
                  "accepted_count": 1,
                  "normalization_drops": 0,
                  "validation_drops": 0,
                  "provider_attempts": 1,
                  "stt_ms": null,
                  "extraction_ms": 842.5,
                  "classification_ms": null,
                  "total_ms": 861.2,
                  "error": null
                }
              ]
            }
        """.trimIndent()
        val parsed = json.decodeFromString<ServerLogsResponse>(raw)
        assertEquals(1, parsed.total)
        assertEquals("gemini-2.5-flash", parsed.logs.first().model)
        assertEquals(842.5, parsed.logs.first().extractionMs!!, 0.01)
    }

    @Test
    fun persianDigitsHelperFormatsUiNumbersCleanly() {
        assertEquals("۱۴", 14.toPersianDigits())
        assertEquals("۲۰۲۶-۱۲-۲۹ · ۱۳:۲۰", "2026-12-29 · 13:20".toPersianDigits())
        assertEquals("00:06", formatElapsedTimer(6_400L))
        assertEquals("01:05", formatElapsedTimer(65_000L))
    }

    @Test
    fun wavEncoderWritesValidRiffPcm16HeaderAndRmsComputesBounds() {
        val pcm = ByteArray(3200) // 0.1s @ 16kHz 16-bit mono
        val wav = encodePcm16AsWav(pcm, sampleRate = 16_000, channels = 1, bitsPerSample = 16)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val buf = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(36 + pcm.size, buf.getInt(4))
        assertEquals(1.toShort(), buf.getShort(20)) // PCM format
        assertEquals(1.toShort(), buf.getShort(22)) // mono
        assertEquals(16_000, buf.getInt(24)) // sample rate
        assertEquals(16.toShort(), buf.getShort(34)) // bits per sample
        assertEquals(pcm.size, buf.getInt(40)) // data size

        val silence = ShortArray(160) { 0 }
        assertEquals(0f, computeNormalizedRms(silence, silence.size), 0.0001f)
        val speech = ShortArray(160) { 4000 }
        val speechRms = computeNormalizedRms(speech, speech.size)
        assertTrue(speechRms > 0.3f && speechRms <= 1.0f)
    }

    @Test
    fun deserializesTranscribeAndPreviewClassifyResponses() {
        val tr = json.decodeFromString<TranscribeResponse>(
            """
            {
              "transcript": "امروز با علی جلسه داشتم",
              "language": "fa",
              "language_probability": 0.98,
              "provider_used": "faster-whisper",
              "model": "faster-whisper/small",
              "stt_ms": 612.4,
              "audio_duration_s": 2.3,
              "noise_reduced": true,
              "fallback_reason": "gemini key not configured; routed to local faster-whisper",
              "raw_attempts": [{"provider": "faster-whisper", "status": "ok", "stt_ms": 612.4}]
            }
            """.trimIndent(),
        )
        assertEquals("امروز با علی جلسه داشتم", tr.transcript)
        assertEquals("faster-whisper", tr.providerUsed)
        assertTrue(tr.noiseReduced)
        assertEquals(612.4, tr.sttMs, 0.01)

        val preview = json.decodeFromString<PreviewClassifyResponse>(
            """
            {
              "text": "امروز با علی جلسه داشتم",
              "isolated": true,
              "stored": false,
              "classification_ms": 395.0,
              "classification_side_branch": {
                "status": "ok",
                "isolated": true,
                "stored": false,
                "accepted": [
                  {"semantic_type": "Event", "subject": "علی", "predicate": "met_with", "object_text": "من", "confidence": 0.9}
                ],
                "dropped": []
              }
            }
            """.trimIndent(),
        )
        assertTrue(preview.isolated)
        assertFalse(preview.stored)
        assertEquals(1, preview.classificationSideBranch!!.accepted.size)
    }

    @Test
    fun forceDirectedLayoutSeparates22NodesWithoutOverlapAndScalesHubRadii() {
        val nodes = (1..22).map { i ->
            val deg = when (i) {
                1 -> 6
                2 -> 4
                else -> if (i <= 16) 1 else 0
            }
            GraphNodeDto(id = i, name = "Entity$i", entityType = "Person", inDegree = deg / 2, outDegree = deg - deg / 2)
        }
        val edges = listOf(
            GraphEdgeDto(1, 1, 2, "knows", 1, 1),
            GraphEdgeDto(2, 1, 3, "studies_at", 2, 2),
            GraphEdgeDto(3, 1, 4, "works_at", 3, 3),
            GraphEdgeDto(4, 1, 5, "friends_with", 4, 4),
            GraphEdgeDto(5, 2, 6, "met_at", 5, 5),
            GraphEdgeDto(6, 2, 7, "collaborates_with", 6, 6),
            GraphEdgeDto(7, 8, 9, "part_of", 7, 7),
            GraphEdgeDto(8, 9, 10, "located_in", 8, 8),
        )

        val layout1 = ForceDirectedLayout.compute(nodes, edges, 1000f, 1000f)
        val layout2 = ForceDirectedLayout.compute(nodes, edges, 1000f, 1000f)
        assertEquals(nodes.size, layout1.size)
        // Deterministic across runs
        assertEquals(layout1, layout2)

        // Hub node radius > leaf node radius
        assertTrue(ForceDirectedLayout.nodeRadius(nodes[0]) > ForceDirectedLayout.nodeRadius(nodes[20]))

        // Zero overlapping circles across all pairs
        for (i in nodes.indices) {
            for (j in i + 1 until nodes.size) {
                val a = layout1[nodes[i].id]!!
                val b = layout1[nodes[j].id]!!
                val dist = hypot(a.x - b.x, a.y - b.y)
                val minCircleSum = ForceDirectedLayout.nodeRadius(nodes[i]) + ForceDirectedLayout.nodeRadius(nodes[j])
                assertTrue("Nodes ${nodes[i].id} and ${nodes[j].id} overlapped (dist=$dist)", dist >= minCircleSum)
            }
        }
    }

    @Test
    fun serverErrorDetailParserAndBiDiSafeTimestampWorkCleanly() {
        val raw = """{"detail":"Experimental provider 'tinyasr' is not installed."}"""
        assertEquals("Experimental provider 'tinyasr' is not installed.", extractServerErrorDetail(raw, "fallback"))
        assertEquals("Plain server text", extractServerErrorDetail("Plain server text", "fallback"))

        val ts = formatCompactTimestamp("2026-12-30T00:11:00+00:00")
        assertTrue(ts.startsWith("\u2066"))
        assertTrue(ts.endsWith("\u2069"))
    }

    @Test
    fun obsidianPhysicsDragsConnectedNeighborsAndRemainsBounded() {
        val nodes = listOf(
            GraphNodeDto(1, "مهرسان", "Person", inDegree = 0, outDegree = 1),
            GraphNodeDto(2, "متین", "Person", inDegree = 1, outDegree = 0),
            GraphNodeDto(3, "کافه", "Location", inDegree = 0, outDegree = 0),
        )
        val edges = listOf(GraphEdgeDto(1, 1, 2, "friends_with", 1, 1))
        val initial = ForceDirectedLayout.compute(nodes, edges, 640f, 640f)
        val physics = ObsidianGraphPhysics(nodes, edges, initial)

        val before2 = physics.positionOf(2)!!
        repeat(25) { step ->
            physics.step(
                dtSec = 0.016f,
                elapsedSec = step * 0.016f,
                draggedNodeId = 1,
                draggedWorldPos = Vec2(560f, 320f),
            )
        }
        val after1 = physics.positionOf(1)!!
        val after2 = physics.positionOf(2)!!
        assertEquals(560f, after1.x, 0.01f)
        // Connected neighbor #2 must move toward the dragged hub #1 along the Hooke spring!
        assertTrue("Expected neighbor #2 to follow dragged hub #1", after2.x > before2.x + 8f)
        assertFalse(after2.x.isNaN() || after2.y.isNaN())
    }

    @Test
    fun deserializesAsyncJobsCurationResponsesAndOutboxRoundTrip() {
        val job = json.decodeFromString<AsyncJobStatusDto>(
            """
            {
              "job_id": "abc12345",
              "client_request_id": "uuid-1",
              "status": "running",
              "stage_code": "extracting",
              "stage_label": "استخراج حقایق توسط مدل",
              "progress_percent": 54,
              "elapsed_ms": 4200.5,
              "result": null,
              "error": null
            }
            """.trimIndent(),
        )
        assertEquals("abc12345", job.jobId)
        assertEquals(54, job.progressPercent)

        val mergeRes = json.decodeFromString<MergeResponse>(
            """
            {
              "merge": {
                "id": 3,
                "source_entity_id": 10,
                "source_name": "mehrsan",
                "source_type": "Person",
                "target_entity_id": 1,
                "target_name": "Mehrsan",
                "moved_relationship_ids": [4, 5],
                "reason": "manual",
                "merged_at": "2026-12-30T10:00:00+00:00",
                "undone_at": null
              },
              "snapshot": {}
            }
            """.trimIndent(),
        )
        assertEquals(3, mergeRes.merge.id)
        assertEquals(2, mergeRes.merge.movedRelationshipIds.size)

        val retractRes = json.decodeFromString<RetractResponse>(
            """
            {
              "retraction": {
                "id": 9,
                "assertion_id": 42,
                "reason": "wrong",
                "retracted_at": "2026-12-30T10:00:00+00:00",
                "restored_at": null
              },
              "snapshot": {}
            }
            """.trimIndent(),
        )
        assertEquals(42, retractRes.retraction.assertionId)

        val outbox = PendingOutboxEntry(
            clientRequestId = "req-99",
            text = "متن طولانی ذخیره شده در صف آفلاین",
            createdAtIso = "2026-12-30T10:00:00+00:00",
            serverJobId = "job-77",
        )
        val decoded = json.decodeFromString<PendingOutboxEntry>(json.encodeToString(outbox))
        assertEquals(outbox, decoded)
    }
}
