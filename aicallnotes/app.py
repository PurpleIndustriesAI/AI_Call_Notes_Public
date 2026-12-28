"""App wiring for AI Call Notes.

build_app assembles the store, policy and queue. import_call takes an
audio file, validates it, and produces a record. process_queue drains
the transcription queue. main is the command line entry point:
report, import, queue and process commands.
"""

import argparse
import json
import os

from aicallnotes.archive import ArchiveStore
from aicallnotes.consent import ConsentPolicy
from aicallnotes.enrichment import PipelineQueue
from aicallnotes.quality import finalize_quality
from aicallnotes.schema import new_call_record
from aicallnotes.sources import source_matrix
from aicallnotes.sync import local_only_policy
from aicallnotes.transcription import DurableTranscriptionQueue

APP_NAME = "AI Call Notes"
VERSION = "2.1.0"


class AppError(Exception):
    """Raised when the app cannot complete an operation."""


def build_app(root, models_folder=None):
    """Assemble the app around a data folder on the owner's drive."""
    store = ArchiveStore(os.path.join(root, "archive"))
    policy = ConsentPolicy()
    queue = DurableTranscriptionQueue(os.path.join(root, "queue.json"))
    pipeline = PipelineQueue({"queue": []})
    return {
        "root": root,
        "store": store,
        "policy": policy,
        "queue": queue,
        "pipeline": pipeline,
        "sync": local_only_policy(),
        "models_folder": models_folder or os.path.join(root, "models"),
    }


def import_call(app, audio_path, source="phone", direction=None,
                title=None, consent_choice=None):
    """Import one audio file. A missing file fails with a reason.
    The source defaults to phone when the caller does not name one."""
    if not os.path.exists(audio_path):
        return {"ok": False, "reason": "file_missing"}
    call_id = os.path.splitext(os.path.basename(audio_path))[0]
    record = new_call_record(call_id, source)
    if direction is not None:
        record["direction"] = direction
    if title is not None:
        record["title"] = title
    if consent_choice is not None:
        record["consent"]["status"] = consent_choice
    byte_count = os.path.getsize(audio_path)
    record["quality"] = finalize_quality(
        {"state": "VERIFYING", "warnings": []},
        sha256="imported", byte_count=byte_count)
    record["capture_state"] = "imported"
    app["store"].save_json(call_id, f"{call_id}.json", record)
    app["queue"].enqueue({"call_id": call_id, "audio": audio_path})
    app["pipeline"].enqueue(call_id, "transcribe")
    return {"ok": True, "record": record}


def process_queue(app):
    """Drain the queue through the local engine stand in."""
    return app["queue"].drain(lambda job: {"status": "processed",
                                           "call_id": job["call_id"]})


def build_report(app):
    """The app state as a JSON ready report: version, sync mode,
    consent notification plan and the source capability matrix."""
    plan = app["policy"].notification_plan()
    sources = {}
    for row in source_matrix():
        sources[row["source"]] = {
            "source_app": row["source"],
            "capabilities": row["capabilities"],
            "providers_disabled_by_default": True,
        }
    return {
        "app": APP_NAME,
        "version": VERSION,
        "sync_mode": app["sync"]["storage"],
        "consent_notification": {
            "default_state": plan["default_state"],
            "optional_consent_notification":
                plan["optional_consent_notification"],
            "mandatory_recording_indicator":
                plan["mandatory_recording_indicator"],
            "provider_announcements_respected":
                plan["provider_announcements_respected"],
        },
        "sources": sources,
    }


def main(argv=None):
    """Command line entry. Commands: report (JSON state), import
    (add an audio file), queue (pending jobs), process (drain the
    queue)."""
    parser = argparse.ArgumentParser(
        prog="ai_call_notes",
        description="AI Call Notes: local first call intelligence.")
    parser.add_argument("command", choices=["report", "import", "queue",
                                            "process"],
                        help="report prints state; import adds an audio "
                             "file; queue lists pending jobs; process "
                             "drains the queue")
    parser.add_argument("--root", default=None,
                        help="data folder for your local archive")
    parser.add_argument("--models", default=None,
                        help="models folder (default: root\\models)")
    parser.add_argument("--audio", default=None,
                        help="audio file path for import")
    parser.add_argument("--source", default="phone",
                        help="source system name for import")
    args = parser.parse_args(argv)
    root = args.root or os.path.join(os.path.dirname(
        os.path.dirname(os.path.abspath(__file__))), "data")
    app = build_app(root, args.models)
    if args.command == "report":
        print(json.dumps(build_report(app), indent=2))
    elif args.command == "import":
        result = import_call(app, args.audio or "", source=args.source)
        print(json.dumps(result, indent=2))
    elif args.command == "queue":
        print(json.dumps(app["queue"].items, indent=2))
    elif args.command == "process":
        print(json.dumps(process_queue(app), indent=2))


if __name__ == "__main__":
    main()