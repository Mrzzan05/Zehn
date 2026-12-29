# Zehn Graph Context

Generated from Graphify. Component-based retrieval context.

## Overview

- Total graph nodes: 823
- Total graph edges: 606

## Components

### CLI Runner

Purpose:
- Structural component extracted from Graphify.

Files:
- (not yet indexed in graph.json; run graphify update)

Core Symbols:

Related Components:
- None detected

Tests:
- See Test Coverage Map.

### LLM Providers

Purpose:
- Structural component extracted from Graphify.

Files:
- (not yet indexed in graph.json; run graphify update)

Core Symbols:

Related Components:
- None detected

Tests:
- See Test Coverage Map.

### Extraction Pipeline

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/extraction/__init__.py
- reality/extraction/audit.py
- reality/extraction/contracts.py
- reality/extraction/errors.py
- reality/extraction/normalization.py
- reality/extraction/pipeline.py
- reality/extraction/provider.py
- reality/extraction/validation.py

Core Symbols:
- AuditSink
- DroppedClaim
- ExtractionError
- ExtractionInternalError
- ExtractionMalformedOutput
- NormalizationMalformed
- NormalizationSuccess
- NormalizedClaim
- NullAuditSink
- Provider
- ValidationRejected
- ValidationSuccess
- extract()
- normalize()
- validate()

Related Components:
- Domain Schemas
- Orchestrator
- Shared Neutral Contracts

Tests:
- See Test Coverage Map.

### Classification Layer

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/classification/adapters.py
- reality/classification/contracts.py
- reality/classification/exceptions.py
- reality/classification/normalization.py
- reality/classification/pipeline.py
- reality/classification/schemas.py
- reality/classification/semantic_rules.py

Core Symbols:
- CandidateAttribute
- CandidateSubjectDescriptor
- ClassificationError
- ClassificationInternalError
- ClassificationObservation
- ClassificationProvider
- ClassificationResult
- DerivationMetadata
- DroppedProposal
- ErrorDetail
- MetadataEntry
- SemanticProposal
- TemporalMarker
- apply_semantic_rules()
- check_proposal()
- classify_observation()
- create_drop()
- normalize_classification()
- to_classification_observation()
- utc_now()

Related Components:
- Domain Schemas
- Shared Neutral Contracts

Tests:
- See Test Coverage Map.

### Reality Engine

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/engine.py

Core Symbols:
- AssertionContractViolation
- AssertionResult
- ContradictoryTypeField
- MissingTypeField
- UnsupportedAssertionType
- get_full_trace()
- process_assertion()
- process_observation()

Related Components:
- Database Layer
- Domain Schemas
- Orchestrator
- Repository Layer
- Shared Neutral Contracts

Tests:
- See Test Coverage Map.

### Orchestrator

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/orchestrator.py

Core Symbols:
- OrchestrationResult
- ingest_observation()

Related Components:
- Domain Schemas
- Extraction Pipeline
- Reality Engine
- Shared Neutral Contracts

Tests:
- See Test Coverage Map.

### Audit Store & Diagnostics

Purpose:
- Structural component extracted from Graphify.

Files:
- (not yet indexed in graph.json; run graphify update)

Core Symbols:

Related Components:
- None detected

Tests:
- See Test Coverage Map.

### Shared Neutral Contracts

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/bounded_snapshot.py
- reality/provider_errors.py
- reality/vocabulary.py

Core Symbols:
- ProviderError
- ProviderInvalidResponse
- ProviderTimeout
- ProviderUnavailable
- TypeFieldRule
- project()
- snapshot()

Related Components:
- Classification Layer
- Extraction Pipeline
- Orchestrator
- Reality Engine

Tests:
- See Test Coverage Map.

### Repository Layer

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/repository.py

Core Symbols:
- create_assertion()
- create_entity()
- create_observation()
- create_relationship()
- find_assertion()
- find_entity_by_name_and_type()
- get_assertion_by_id()
- get_entity_by_id()
- get_observation_by_id()
- get_relationship_by_assertion()
- get_relationships_for_entity()
- trace_relationship_to_observation()
- update_entity_attributes()

Related Components:
- Domain Schemas
- Reality Engine

Tests:
- See Test Coverage Map.

### Domain Schemas

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/schemas.py

Core Symbols:
- Assertion
- Entity
- Observation
- Relationship
- ZehnBaseModel
- utc_now()

Related Components:
- Classification Layer
- Extraction Pipeline
- Orchestrator
- Reality Engine
- Repository Layer

Tests:
- See Test Coverage Map.

### Database Layer

Purpose:
- Structural component extracted from Graphify.

Files:
- reality/db.py

Core Symbols:
- get_connection()
- initialize_database()
- transaction()

Related Components:
- Reality Engine

Tests:
- See Test Coverage Map.

## Test Coverage Map

### tests/classification/test_adapters.py
- test_canonical_observation_is_projected_not_duplicated()
- test_unpersisted_observation_is_refused()

### tests/classification/test_immutability.py
- test_every_model_is_frozen_strict_and_forbids_extras()
- test_no_model_field_holds_a_mutable_container()
- test_the_guard_actually_finds_the_models()
- test_the_guard_detects_mutable_containers()

### tests/e2e/test_acceptance.py
- test_e1_canonical_observation_to_traceable_reality_effect()
- test_e2_attribute_evolution_keeps_history_and_attributes_the_latest_assertion()
- test_e3_a_mixed_batch_applies_the_valid_claims_and_audits_every_drop()
- test_e4a_the_same_text_twice_is_two_events_with_shared_entities()
- test_e4b_the_same_claim_twice_in_one_batch_is_a_replay_no_op()
- test_e5_a_transient_failure_then_success_leaves_exactly_one_effect()
- test_e6_exhausted_retries_leave_only_the_observation_and_resubmission_is_a_new_one()
- test_e7_malformed_provider_output_leaves_only_observations_and_is_not_retried()
- test_e8_an_engine_failure_mid_batch_keeps_the_applied_prefix_and_rolls_back_the_failing_unit()
- test_e9_smuggled_authority_fields_are_dropped_at_normalization_and_never_reach_reality()

### tests/e2e/test_orchestrator.py
- test_a_none_collaborator_is_rejected_before_any_action()
- test_a_normalization_drop_is_counted_and_audited_and_the_valid_sibling_is_applied()
- test_a_retryable_failure_then_success_takes_two_attempts_and_persists_once()
- test_a_valid_empty_output_is_a_completed_run_not_a_failure()
- test_a_validation_rejection_is_counted_and_audited_and_the_batch_continues()
- test_an_already_persisted_observation_is_rejected_before_any_action()
- test_an_audit_sink_failure_is_terminal_and_not_retried()
- test_an_engine_contract_violation_aborts_the_rest_of_the_batch()
- test_an_unexpected_engine_failure_aborts_unchanged_and_is_not_retried()
- test_drops_reach_the_sink_stamped_with_the_persisted_observation_id_and_counts_are_unchanged()

### tests/e2e/test_spine.py
- test_spine_attribute_from_observation_to_stored_state_with_assertion_provenance()
- test_spine_relationship_from_observation_to_traceable_stored_effect()

### tests/persistence/test_engine_scenarios.py
- test_attribute_overwrites_by_key_and_preserves_other_keys()
- test_contract_violation_hierarchy()
- test_contract_violation_is_raised_before_any_write()
- test_failure_during_attribute_application_rolls_everything_back()
- test_failure_mid_processing_rolls_everything_back()
- test_metadata_never_decides_entity_identity()
- test_metadata_only_difference_is_a_replay_and_first_metadata_wins()
- test_processing_the_same_relationship_twice_is_a_noop()
- test_relationship_creates_both_entities_and_a_traceable_edge()
- test_reprocessing_an_old_attribute_does_not_overwrite_newer_state()

### tests/persistence/test_repository_roundtrip.py
- test_absent_types_are_stored_as_empty_string_never_null()
- test_database_rejects_a_duplicate_identity_key_but_allows_a_different_type()
- test_database_uniqueness_holds_when_object_type_is_absent()
- test_metadata_is_stored_but_never_promoted_to_typed_fields()
- test_observation_assertion_roundtrip()
- test_reading_a_row_written_by_sql_does_not_depend_on_the_create_path()
- test_trace_carries_the_typed_fields()
- test_trace_returns_what_was_stored()
- test_typed_fields_roundtrip()

### tests/persistence/test_validation_engine_agreement.py
- test_every_declaration_validation_rejects_the_engine_also_refuses()
- test_everything_validation_admits_the_engine_accepts()

### tests/test_assertion_schema.py
- test_types_default_to_not_declared_and_a_declared_type_is_never_blank()

### tests/test_bounded_snapshot.py
- test_classification_holds_no_second_copy_of_the_snapshot_logic()
- test_classification_still_exports_the_same_limits_and_names()
- test_constants_and_version_are_pinned()
- test_create_drop_stores_exactly_the_snapshot()
- test_golden_snapshots_are_identical_to_the_pre_move_behavior()
- test_module_imports_only_the_standard_library_allowlist()
- test_preview_is_bounded_and_the_flag_marks_only_a_cut_preview()
- test_previews_are_pure_ascii_and_hashes_are_sha256_hex()
- test_public_surface_is_pinned()
- test_snapshot_matches_an_independent_recomputation_of_the_canonical_form()

### tests/test_provider_errors.py
- test_classification_reexports_are_the_very_same_objects()
- test_dependency_direction()
- test_extraction_pipeline_uses_the_neutral_family()
- test_provider_failures_form_one_neutral_family_outside_both_pipeline_families()

### tests/test_support_doubles.py
- test_calling_beyond_the_script_fails_loudly()
- test_every_observation_received_is_recorded_in_order()
- test_recording_sink_keeps_the_same_drop_objects_in_order()
- test_scripted_failures_raise_the_very_same_exception_object_in_sequence()
- test_scripted_provider_satisfies_the_provider_contract_and_touches_no_storage()
- test_scripted_values_are_returned_by_identity_and_never_repaired()

### tests/test_vocabulary.py
- test_closed_vocabulary_is_exactly_attribute_and_relationship()
- test_engine_uses_the_shared_vocabulary_not_a_copy()
- test_type_field_rules_cover_every_supported_type_and_encode_section_9()

## Architecture Edges

- reality_bounded_snapshot_snapshot → reality_bounded_snapshot_project
- reality_classification_adapters_to_classification_observation → reality_classification_schemas_classificationobservation
- reality_classification_normalization_create_drop → reality_bounded_snapshot_snapshot
- reality_classification_normalization_create_drop → reality_classification_contracts_droppedproposal
- reality_classification_normalization_details_from_validation_error → reality_classification_contracts_errordetail
- reality_classification_normalization_details_from_validation_error → reality_classification_normalization_bound_loc
- reality_classification_normalization_is_json_domain → reality_classification_normalization_walk_domain
- reality_classification_normalization_normalize_classification → reality_classification_normalization_create_drop
- reality_classification_normalization_normalize_classification → reality_classification_normalization_is_json_domain
- reality_classification_normalization_normalize_classification → reality_classification_normalization_details_from_validation_error
- reality_classification_normalization_normalize_classification → reality_classification_contracts_errordetail
- reality_classification_normalization_normalize_classification → reality_classification_contracts_classificationresult
- reality_classification_pipeline_classify_observation → reality_classification_normalization_normalize_classification
- reality_classification_pipeline_classify_observation → reality_classification_semantic_rules_apply_semantic_rules
- reality_classification_pipeline_classify_observation → reality_classification_exceptions_classificationinternalerror
- reality_classification_semantic_rules_apply_semantic_rules → reality_classification_semantic_rules_check_proposal
- reality_classification_semantic_rules_apply_semantic_rules → reality_classification_normalization_create_drop
- reality_classification_semantic_rules_apply_semantic_rules → reality_classification_contracts_classificationresult
- reality_classification_semantic_rules_rule_descriptor → reality_classification_semantic_rules_blank
- reality_classification_semantic_rules_rule_descriptor → reality_classification_semantic_rules_violation
- reality_classification_semantic_rules_rule_object_text → reality_classification_semantic_rules_violation
- reality_classification_semantic_rules_rule_object_text → reality_classification_semantic_rules_blank
- reality_classification_semantic_rules_rule_predicate → reality_classification_semantic_rules_blank
- reality_classification_semantic_rules_rule_predicate → reality_classification_semantic_rules_violation
- reality_classification_semantic_rules_rule_temporal_markers → reality_classification_semantic_rules_blank
- reality_classification_semantic_rules_rule_temporal_markers → reality_classification_semantic_rules_violation
- reality_classification_semantic_rules_violation → reality_classification_contracts_errordetail
- reality_db_initialize_database → reality_db_get_connection
- reality_db_transaction → reality_db_get_connection
- reality_engine_apply_attribute → reality_repository_update_entity_attributes
- reality_engine_check_contract → reality_engine_unsupportedassertiontype
- reality_engine_check_contract → reality_engine_missingtypefield
- reality_engine_check_contract → reality_engine_contradictorytypefield
- reality_engine_get_full_trace → reality_db_transaction
- reality_engine_get_full_trace → reality_repository_trace_relationship_to_observation
- reality_engine_process_assertion → reality_repository_get_entity_by_id
- reality_engine_process_assertion → reality_engine_assertionresult
- reality_engine_process_assertion → reality_engine_apply_attribute
- reality_engine_process_assertion → reality_engine_check_contract
- reality_engine_process_assertion → reality_db_transaction
- reality_engine_process_assertion → reality_repository_find_assertion
- reality_engine_process_assertion → reality_engine_rebuild_result
- reality_engine_process_assertion → reality_repository_create_assertion
- reality_engine_process_assertion → reality_engine_resolve_or_create_entity
- reality_engine_process_assertion → reality_repository_create_relationship
- reality_engine_process_assertion → reality_schemas_relationship
- reality_engine_process_observation → reality_db_transaction
- reality_engine_process_observation → reality_repository_create_observation
- reality_engine_rebuild_result → reality_repository_find_entity_by_name_and_type
- reality_engine_rebuild_result → reality_repository_get_relationship_by_assertion

## Graph Rules

- Graph is navigation layer only.
- Runtime reality remains authoritative.
- Generated context must not modify architecture.
