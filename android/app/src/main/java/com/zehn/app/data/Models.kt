package com.zehn.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

fun JsonElement?.displayString(): String = when (this) {
    null, is JsonNull -> "—"
    is JsonPrimitive -> this.contentOrNull ?: this.toString()
    else -> this.toString()
}

@Serializable
data class HealthCounts(
    val observations: Int = 0,
    val assertions: Int = 0,
    val entities: Int = 0,
    val relationships: Int = 0,
)

@Serializable
data class VoiceProviderCapabilityDto(
    val id: String,
    val label: String,
    val kind: String = "",
    val available: Boolean = false,
)

@Serializable
data class HealthResponse(
    val status: String = "unknown",
    val service: String = "zehn-api",
    @SerialName("api_version") val apiVersion: String = "",
    @SerialName("core_tag") val coreTag: String = "",
    @SerialName("default_model") val defaultModel: String = "gemma3:4b",
    @SerialName("voice_enabled") val voiceEnabled: Boolean = false,
    @SerialName("async_jobs_enabled") val asyncJobsEnabled: Boolean = false,
    @SerialName("curation_enabled") val curationEnabled: Boolean = false,
    @SerialName("default_voice_provider") val defaultVoiceProvider: String = "auto",
    @SerialName("voice_providers") val voiceProviders: List<VoiceProviderCapabilityDto> = emptyList(),
    @SerialName("gemini_env_key_configured") val geminiEnvKeyConfigured: Boolean = false,
    val counts: HealthCounts = HealthCounts(),
)

@Serializable
data class SnapshotCounts(
    val observations: Int = 0,
    val assertions: Int = 0,
    val entities: Int = 0,
    val relationships: Int = 0,
    @SerialName("audit_drops") val auditDrops: Int = 0,
    @SerialName("fragmentation_clusters") val fragmentationClusters: Int = 0,
)

@Serializable
data class GraphNodeDto(
    val id: Int,
    val name: String,
    @SerialName("entity_type") val entityType: String,
    val attributes: Map<String, JsonElement> = emptyMap(),
    @SerialName("in_degree") val inDegree: Int = 0,
    @SerialName("out_degree") val outDegree: Int = 0,
)

@Serializable
data class GraphEdgeDto(
    @SerialName("relationship_id") val relationshipId: Int,
    @SerialName("source_id") val sourceId: Int,
    @SerialName("target_id") val targetId: Int,
    @SerialName("relation_type") val relationType: String,
    @SerialName("assertion_id") val assertionId: Int,
    @SerialName("observation_id") val observationId: Int,
    @SerialName("observation_text") val observationText: String = "",
)

@Serializable
data class GraphProjectionDto(
    val nodes: List<GraphNodeDto> = emptyList(),
    val edges: List<GraphEdgeDto> = emptyList(),
)

@Serializable
data class EntityDto(
    val id: Int,
    val name: String,
    @SerialName("entity_type") val entityType: String,
    val attributes: Map<String, JsonElement> = emptyMap(),
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class AttributeHistoryEntryDto(
    @SerialName("assertion_id") val assertionId: Int,
    @SerialName("observation_id") val observationId: Int,
    @SerialName("observation_text") val observationText: String = "",
    val value: String,
    @SerialName("asserted_at") val assertedAt: String = "",
)

@Serializable
data class AttributeProvenanceDto(
    val key: String,
    @SerialName("current_value") val currentValue: JsonElement? = null,
    @SerialName("latest_assertion_id") val latestAssertionId: Int? = null,
    @SerialName("latest_observation_id") val latestObservationId: Int? = null,
    @SerialName("latest_observation_text") val latestObservationText: String? = null,
    val history: List<AttributeHistoryEntryDto> = emptyList(),
)

@Serializable
data class RelationshipViewDto(
    @SerialName("relationship_id") val relationshipId: Int,
    @SerialName("relation_type") val relationType: String,
    @SerialName("source_entity_id") val sourceEntityId: Int,
    @SerialName("source_entity_name") val sourceEntityName: String,
    @SerialName("target_entity_id") val targetEntityId: Int,
    @SerialName("target_entity_name") val targetEntityName: String,
    @SerialName("assertion_id") val assertionId: Int,
    @SerialName("observation_id") val observationId: Int,
    @SerialName("observation_text") val observationText: String = "",
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class EntityProfileDto(
    val entity: EntityDto,
    val attributes: List<AttributeProvenanceDto> = emptyList(),
    val outgoing: List<RelationshipViewDto> = emptyList(),
    val incoming: List<RelationshipViewDto> = emptyList(),
    @SerialName("supporting_observation_ids") val supportingObservationIds: List<Int> = emptyList(),
)

@Serializable
data class ObservationDto(
    val id: Int,
    @SerialName("raw_text") val rawText: String,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class AssertionDto(
    val id: Int,
    @SerialName("assertion_type") val assertionType: String,
    val subject: String,
    @SerialName("subject_type") val subjectType: String,
    val predicate: String,
    @SerialName("object") val objectValue: String,
    @SerialName("object_type") val objectType: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class TimelineEntryDto(
    val observation: ObservationDto,
    val assertions: List<AssertionDto> = emptyList(),
)

@Serializable
data class FragmentationClusterDto(
    @SerialName("entity_type") val entityType: String,
    @SerialName("entity_ids") val entityIds: List<Int> = emptyList(),
    val names: List<String> = emptyList(),
    @SerialName("normalized_key") val normalizedKey: String = "",
)

@Serializable
data class AuditRecordDto(
    val id: Int,
    @SerialName("recorded_at") val recordedAt: String = "",
    @SerialName("observation_id") val observationId: Int,
    val stage: String,
    @SerialName("reason_preview") val reasonPreview: String = "",
    @SerialName("reason_truncated") val reasonTruncated: Boolean = false,
    @SerialName("reason_hash") val reasonHash: String = "",
    @SerialName("payload_preview") val payloadPreview: String = "",
    @SerialName("payload_truncated") val payloadTruncated: Boolean = false,
    @SerialName("payload_hash") val payloadHash: String = "",
    @SerialName("snapshot_version") val snapshotVersion: Int = 1,
)

@Serializable
data class AuditBundleDto(
    @SerialName("total_drops") val totalDrops: Int = 0,
    val records: List<AuditRecordDto> = emptyList(),
)

@Serializable
data class SnapshotResponse(
    val counts: SnapshotCounts = SnapshotCounts(),
    val graph: GraphProjectionDto = GraphProjectionDto(),
    val profiles: List<EntityProfileDto> = emptyList(),
    val timeline: List<TimelineEntryDto> = emptyList(),
    val fragmentation: List<FragmentationClusterDto> = emptyList(),
    val audit: AuditBundleDto = AuditBundleDto(),
)

@Serializable
data class TraceRelationshipDto(
    val id: Int,
    @SerialName("source_entity_id") val sourceEntityId: Int,
    @SerialName("target_entity_id") val targetEntityId: Int,
    @SerialName("relation_type") val relationType: String,
    @SerialName("assertion_id") val assertionId: Int,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class TraceAssertionDto(
    val id: Int,
    @SerialName("observation_id") val observationId: Int,
    @SerialName("assertion_type") val assertionType: String,
    val subject: String,
    @SerialName("subject_type") val subjectType: String,
    val predicate: String,
    @SerialName("object") val objectValue: String,
    @SerialName("object_type") val objectType: String? = null,
    val metadata: Map<String, JsonElement>? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class TraceResponse(
    val relationship: TraceRelationshipDto,
    val assertion: TraceAssertionDto,
    val observation: ObservationDto,
)

@Serializable
data class SearchEntityHitDto(
    val id: Int,
    val name: String,
    @SerialName("entity_type") val entityType: String,
    val attributes: Map<String, JsonElement> = emptyMap(),
    @SerialName("outgoing_count") val outgoingCount: Int = 0,
    @SerialName("incoming_count") val incomingCount: Int = 0,
    @SerialName("supporting_observations_count") val supportingObservationsCount: Int = 0,
    @SerialName("matched_in") val matchedIn: List<String> = emptyList(),
)

@Serializable
data class SearchRelationshipHitDto(
    @SerialName("relationship_id") val relationshipId: Int,
    @SerialName("source_entity_id") val sourceEntityId: Int,
    @SerialName("source_entity_name") val sourceEntityName: String,
    @SerialName("relation_type") val relationType: String,
    @SerialName("target_entity_id") val targetEntityId: Int,
    @SerialName("target_entity_name") val targetEntityName: String,
    @SerialName("assertion_id") val assertionId: Int,
    @SerialName("observation_id") val observationId: Int,
    @SerialName("observation_text") val observationText: String = "",
)

@Serializable
data class SearchObservationHitDto(
    val id: Int,
    @SerialName("raw_text") val rawText: String,
    @SerialName("created_at") val createdAt: String = "",
    val assertions: List<AssertionDto> = emptyList(),
)

@Serializable
data class SearchResponse(
    val query: String = "",
    val entities: List<SearchEntityHitDto> = emptyList(),
    val relationships: List<SearchRelationshipHitDto> = emptyList(),
    val observations: List<SearchObservationHitDto> = emptyList(),
)

@Serializable
data class IngestRequestDto(
    val text: String,
    val mode: String = "llm",
    val model: String?,
    @SerialName("base_url") val baseUrl: String = "http://127.0.0.1:11434/v1",
    @SerialName("api_key") val apiKey: String? = null,
    val timeout: Double = 180.0,
    @SerialName("structured_output") val structuredOutput: Boolean = true,
    val classify: Boolean = false,
    @SerialName("stt_ms") val sttMs: Double? = null,
    @SerialName("voice_provider") val voiceProvider: String? = null,
    @SerialName("self_entity_name") val selfEntityName: String? = null,
    @SerialName("client_request_id") val clientRequestId: String? = null,
)

@Serializable
data class AsyncJobStatusDto(
    @SerialName("job_id") val jobId: String,
    @SerialName("client_request_id") val clientRequestId: String? = null,
    val status: String = "running", // "running" | "completed" | "failed"
    @SerialName("stage_code") val stageCode: String = "queued",
    @SerialName("stage_label") val stageLabel: String = "",
    @SerialName("progress_percent") val progressPercent: Int = 0,
    @SerialName("elapsed_ms") val elapsedMs: Double = 0.0,
    val result: IngestResponse? = null,
    val error: String? = null,
)

@Serializable
data class MergeEntitiesRequestDto(
    @SerialName("source_entity_id") val sourceEntityId: Int,
    @SerialName("target_entity_id") val targetEntityId: Int,
    val reason: String = "",
)

@Serializable
data class MergeRecordDto(
    val id: Int,
    @SerialName("source_entity_id") val sourceEntityId: Int,
    @SerialName("source_name") val sourceName: String = "",
    @SerialName("source_type") val sourceType: String = "",
    @SerialName("target_entity_id") val targetEntityId: Int,
    @SerialName("target_name") val targetName: String = "",
    @SerialName("moved_relationship_ids") val movedRelationshipIds: List<Int> = emptyList(),
    val reason: String = "",
    @SerialName("merged_at") val mergedAt: String = "",
    @SerialName("undone_at") val undoneAt: String? = null,
)

@Serializable
data class MergeResponse(
    val merge: MergeRecordDto,
    val snapshot: SnapshotResponse = SnapshotResponse(),
)

@Serializable
data class RetractAssertionRequestDto(
    val reason: String = "",
)

@Serializable
data class RetractionRecordDto(
    val id: Int,
    @SerialName("assertion_id") val assertionId: Int,
    val reason: String = "",
    @SerialName("retracted_at") val retractedAt: String = "",
    @SerialName("restored_at") val restoredAt: String? = null,
)

@Serializable
data class RetractResponse(
    val retraction: RetractionRecordDto,
    val snapshot: SnapshotResponse = SnapshotResponse(),
)

@Serializable
data class PendingOutboxEntry(
    val clientRequestId: String,
    val text: String,
    val createdAtIso: String,
    val sttMs: Double? = null,
    val voiceProvider: String? = null,
    val classify: Boolean = false,
    val serverJobId: String? = null,
    val lastError: String? = null,
    val attempts: Int = 0,
)

@Serializable
data class PreviewClassifyRequestDto(
    val text: String,
    val mode: String = "llm",
    val model: String?,
    @SerialName("base_url") val baseUrl: String = "http://127.0.0.1:11434/v1",
    @SerialName("api_key") val apiKey: String? = null,
    val timeout: Double = 180.0,
    @SerialName("structured_output") val structuredOutput: Boolean = true,
)

@Serializable
data class VoiceAttemptDto(
    val provider: String = "",
    val status: String = "",
    @SerialName("stt_ms") val sttMs: Double? = null,
    val error: String? = null,
)

@Serializable
data class TranscribeResponse(
    val transcript: String = "",
    val language: String? = null,
    @SerialName("language_probability") val languageProbability: Double? = null,
    @SerialName("provider_used") val providerUsed: String = "",
    val model: String = "",
    @SerialName("stt_ms") val sttMs: Double = 0.0,
    @SerialName("audio_duration_s") val audioDurationS: Double = 0.0,
    @SerialName("noise_reduced") val noiseReduced: Boolean = false,
    @SerialName("fallback_reason") val fallbackReason: String? = null,
    @SerialName("raw_attempts") val rawAttempts: List<VoiceAttemptDto> = emptyList(),
    val telemetry: TelemetryEntryDto? = null,
)

@Serializable
data class PreviewClassifyResponse(
    val text: String = "",
    val isolated: Boolean = true,
    val stored: Boolean = false,
    @SerialName("classification_side_branch") val classificationSideBranch: ClassificationSideBranchDto? = null,
    @SerialName("classification_ms") val classificationMs: Double = 0.0,
    val telemetry: TelemetryEntryDto? = null,
)

@Serializable
data class VoiceIngestResponse(
    val transcription: TranscribeResponse = TranscribeResponse(),
    val reality: IngestRealityDto,
    @SerialName("classification_side_branch") val classificationSideBranch: ClassificationSideBranchDto? = null,
    val telemetry: TelemetryEntryDto? = null,
    val snapshot: SnapshotResponse = SnapshotResponse(),
)

@Serializable
data class IngestOutcomeDto(
    @SerialName("assertion_id") val assertionId: Int? = null,
    @SerialName("assertion_type") val assertionType: String,
    val subject: String,
    @SerialName("subject_type") val subjectType: String,
    val predicate: String,
    @SerialName("object") val objectValue: String,
    @SerialName("object_type") val objectType: String? = null,
    @SerialName("subject_entity_id") val subjectEntityId: Int? = null,
    @SerialName("object_entity_id") val objectEntityId: Int? = null,
    @SerialName("relationship_id") val relationshipId: Int? = null,
)

@Serializable
data class IngestRealityDto(
    val status: String,
    val error: String? = null,
    val observation: ObservationDto? = null,
    val outcomes: List<IngestOutcomeDto> = emptyList(),
    @SerialName("normalization_drops") val normalizationDrops: Int = 0,
    @SerialName("validation_drops") val validationDrops: Int = 0,
    @SerialName("provider_attempts") val providerAttempts: Int = 0,
)

@Serializable
data class TemporalMarkerDto(
    val label: String,
    val value: String,
)

@Serializable
data class ClassificationAcceptedDto(
    @SerialName("semantic_type") val semanticType: String,
    val subject: String? = null,
    val predicate: String,
    @SerialName("object_text") val objectText: String? = null,
    val confidence: Double? = null,
    @SerialName("derivation_type") val derivationType: String? = null,
    val engine: String? = null,
    @SerialName("temporal_markers") val temporalMarkers: List<TemporalMarkerDto> = emptyList(),
)

@Serializable
data class ClassificationDropDetailDto(
    val type: String = "",
    val loc: List<String> = emptyList(),
    val msg: String = "",
)

@Serializable
data class ClassificationDroppedDto(
    @SerialName("reason_code") val reasonCode: String,
    @SerialName("error_type") val errorType: String,
    val details: List<ClassificationDropDetailDto> = emptyList(),
)

@Serializable
data class ClassificationSideBranchDto(
    val status: String,
    val isolated: Boolean = true,
    val stored: Boolean = false,
    @SerialName("error_type") val errorType: String? = null,
    val accepted: List<ClassificationAcceptedDto> = emptyList(),
    val dropped: List<ClassificationDroppedDto> = emptyList(),
)

@Serializable
data class TelemetryEntryDto(
    val id: Int = 0,
    val timestamp: String = "",
    val event: String = "ingest_text",
    val status: String = "ok",
    val mode: String = "llm",
    val model: String = "",
    @SerialName("provider_url") val providerUrl: String = "",
    @SerialName("voice_provider") val voiceProvider: String? = null,
    @SerialName("fallback_reason") val fallbackReason: String? = null,
    @SerialName("observation_id") val observationId: Int? = null,
    @SerialName("text_preview") val textPreview: String = "",
    @SerialName("accepted_count") val acceptedCount: Int = 0,
    @SerialName("normalization_drops") val normalizationDrops: Int = 0,
    @SerialName("validation_drops") val validationDrops: Int = 0,
    @SerialName("provider_attempts") val providerAttempts: Int = 0,
    @SerialName("stt_ms") val sttMs: Double? = null,
    @SerialName("extraction_ms") val extractionMs: Double? = null,
    @SerialName("classification_ms") val classificationMs: Double? = null,
    @SerialName("total_ms") val totalMs: Double = 0.0,
    val error: String? = null,
)

@Serializable
data class ServerLogsResponse(
    val total: Int = 0,
    val logs: List<TelemetryEntryDto> = emptyList(),
)

@Serializable
data class IngestResponse(
    val reality: IngestRealityDto,
    @SerialName("classification_side_branch") val classificationSideBranch: ClassificationSideBranchDto? = null,
    val telemetry: TelemetryEntryDto? = null,
    val snapshot: SnapshotResponse = SnapshotResponse(),
)
