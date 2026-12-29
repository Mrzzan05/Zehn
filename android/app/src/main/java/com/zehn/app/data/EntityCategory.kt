package com.zehn.app.data

/**
 * Pure, display-only UX grouping over backend Entity.entity_type strings.
 *
 * This NEVER alters Reality Engine ontology; the UI always renders the exact
 * backend ``entity_type`` badge alongside any category filter.
 */
enum class EntityCategory(val label: String) {
    PEOPLE("People"),
    PLACES_ORGS("Places & Orgs"),
    PROJECTS_TOPICS("Projects & Topics"),
    EVENTS("Events"),
    OTHER("Other");

    companion object {
        private val PEOPLE_TYPES = setOf(
            "person", "people", "human", "contact", "friend", "family", "colleague", "user",
        )
        private val PLACE_ORG_TYPES = setOf(
            "place", "location", "city", "country", "university", "school", "company",
            "organization", "organisation", "org", "workplace", "institution", "office",
            "building", "neighborhood", "cafe", "restaurant",
        )
        private val PROJECT_TOPIC_TYPES = setOf(
            "project", "course", "topic", "skill", "hobby", "interest", "book", "movie",
            "concept", "product", "software", "app", "system", "research", "thesis",
            "field", "subject", "language", "tool", "goal", "task",
        )
        private val EVENT_TYPES = setOf(
            "event", "meeting", "appointment", "trip", "conference", "session", "exam",
            "defense", "milestone", "deadline", "holiday",
        )

        fun fromEntityType(entityType: String): EntityCategory {
            val normalized = entityType.trim().lowercase()
            return when {
                normalized in PEOPLE_TYPES -> PEOPLE
                normalized in PLACE_ORG_TYPES -> PLACES_ORGS
                normalized in PROJECT_TOPIC_TYPES -> PROJECTS_TOPICS
                normalized in EVENT_TYPES -> EVENTS
                else -> OTHER
            }
        }
    }
}

/**
 * Mirrors ``reality.projections.normalize_entity_label`` for pure client-side
 * fallback filtering when offline (read-only display helper only).
 */
fun normalizeBilingualQuery(text: String): String {
    val cleaned = text.trim().lowercase()
        .replace('\u064a', '\u06cc') // Arabic Yeh -> Persian Yeh
        .replace('\u0643', '\u06a9') // Arabic Kaf -> Persian Kaf
        .replace('\u200c', ' ')      // ZWNJ -> space
        .replace("\u0640", "")       // Tatweel
    return cleaned.split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
}

fun localSearchSnapshot(snapshot: SnapshotResponse, query: String): SearchResponse {
    val needle = normalizeBilingualQuery(query)
    if (needle.isEmpty()) return SearchResponse(query = query)

    val nameById = snapshot.graph.nodes.associate { it.id to it.name }

    val entities = snapshot.profiles.mapNotNull { prof ->
        val matched = mutableListOf<String>()
        if (normalizeBilingualQuery(prof.entity.name).contains(needle)) matched += "name"
        if (normalizeBilingualQuery(prof.entity.entityType).contains(needle)) matched += "type"
        for (attr in prof.attributes) {
            if (
                normalizeBilingualQuery(attr.key).contains(needle) ||
                normalizeBilingualQuery(attr.currentValue.displayString()).contains(needle)
            ) {
                matched += "attribute:${attr.key}"
            }
        }
        if (matched.isEmpty()) {
            null
        } else {
            SearchEntityHitDto(
                id = prof.entity.id,
                name = prof.entity.name,
                entityType = prof.entity.entityType,
                attributes = prof.entity.attributes,
                outgoingCount = prof.outgoing.size,
                incomingCount = prof.incoming.size,
                supportingObservationsCount = prof.supportingObservationIds.size,
                matchedIn = matched,
            )
        }
    }

    val relationships = snapshot.graph.edges.mapNotNull { edge ->
        val src = nameById[edge.sourceId].orEmpty()
        val tgt = nameById[edge.targetId].orEmpty()
        val hit = normalizeBilingualQuery(edge.relationType).contains(needle) ||
            normalizeBilingualQuery(src).contains(needle) ||
            normalizeBilingualQuery(tgt).contains(needle) ||
            normalizeBilingualQuery(edge.observationText).contains(needle)
        if (!hit) {
            null
        } else {
            SearchRelationshipHitDto(
                relationshipId = edge.relationshipId,
                sourceEntityId = edge.sourceId,
                sourceEntityName = src,
                relationType = edge.relationType,
                targetEntityId = edge.targetId,
                targetEntityName = tgt,
                assertionId = edge.assertionId,
                observationId = edge.observationId,
                observationText = edge.observationText,
            )
        }
    }

    val observations = snapshot.timeline.mapNotNull { entry ->
        val hit = normalizeBilingualQuery(entry.observation.rawText).contains(needle) ||
            entry.assertions.any { a ->
                normalizeBilingualQuery(a.subject).contains(needle) ||
                    normalizeBilingualQuery(a.predicate).contains(needle) ||
                    normalizeBilingualQuery(a.objectValue).contains(needle)
            }
        if (!hit) {
            null
        } else {
            SearchObservationHitDto(
                id = entry.observation.id,
                rawText = entry.observation.rawText,
                createdAt = entry.observation.createdAt,
                assertions = entry.assertions,
            )
        }
    }

    return SearchResponse(
        query = query,
        entities = entities,
        relationships = relationships,
        observations = observations,
    )
}
