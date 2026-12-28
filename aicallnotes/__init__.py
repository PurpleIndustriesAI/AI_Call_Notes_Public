"""Package init for AI Call Notes. Re-exports the public API."""

from aicallnotes.schema import (new_call_record, validate_call_record,
                                validate_segment, validate_quality,
                                validate_consent)
from aicallnotes.consent import (CALLER_NOTICE_OPTIONS, ConsentPolicy,
                                 ConsentSettings)
from aicallnotes.quality import (analyze_samples, finalize_quality,
                                 coverage_assessment, bounded_media_check,
                                 verify_integrity)
from aicallnotes.sources import source_matrix, dedup_events, correlate
from aicallnotes.transcription import (LocalWhisperEngine, make_segment,
                                       merge_transcripts,
                                       finalize_transcript,
                                       DurableTranscriptionQueue,
                                       artifact_status, list_artifacts)
from aicallnotes.enrichment import SmallLMEnricher, PipelineQueue
from aicallnotes.sync import (encrypt_blob, decrypt_blob, reconcile_upload,
                              apply_remote_change, account_isolation_ok,
                              local_only_policy)
from aicallnotes.export_search import (export_txt, export_json, export_srt,
                                       export_vtt, export_all, SearchIndex)
from aicallnotes.archive import ArchiveStore
from aicallnotes.app import build_app, import_call, process_queue

__all__ = [
    "new_call_record", "validate_call_record", "validate_segment",
    "validate_quality", "validate_consent",
    "CALLER_NOTICE_OPTIONS", "ConsentPolicy", "ConsentSettings",
    "analyze_samples", "finalize_quality", "coverage_assessment",
    "bounded_media_check", "verify_integrity",
    "source_matrix", "dedup_events", "correlate",
    "LocalWhisperEngine", "make_segment", "merge_transcripts",
    "finalize_transcript", "DurableTranscriptionQueue", "artifact_status",
    "list_artifacts",
    "SmallLMEnricher", "PipelineQueue",
    "encrypt_blob", "decrypt_blob", "reconcile_upload",
    "apply_remote_change", "account_isolation_ok", "local_only_policy",
    "export_txt", "export_json", "export_srt", "export_vtt",
    "export_all", "SearchIndex",
    "ArchiveStore", "build_app", "import_call", "process_queue",
]