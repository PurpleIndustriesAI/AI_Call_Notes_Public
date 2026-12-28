"""Archive store for AI Call Notes.

The store is the single place records are committed. Nothing is written
until the record passes schema validation. Records live in JSON files,
one per call, under the owner's data folder.
"""

import json
import os

from aicallnotes import schema

STORE_VERSION = 1


class StoreError(Exception):
    """Raised when a record or file cannot be committed."""


def commit_record(record, folder):
    """Validate and write one record. Returns the path written."""
    problems = schema.validate_call_record(record)
    if problems:
        raise StoreError("; ".join(problems))
    os.makedirs(folder, exist_ok=True)
    path = os.path.join(folder, record["id"] + ".json")
    payload = {"schema_version": STORE_VERSION, "record": record}
    with open(path, "w", encoding="utf-8") as handle:
        json.dump(payload, handle, ensure_ascii=False, indent=2)
    return path


def load_record(path):
    with open(path, "r", encoding="utf-8") as handle:
        payload = json.load(handle)
    return payload["record"]