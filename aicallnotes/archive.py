"""Atomic archive store for AI Call Notes.

Writes are atomic: a record is validated, hashed and written through a
temporary file, then moved into place. Recovery after an interrupted
write is possible because the old file stays until the new one lands.
"""

import json
import os
import tempfile

from aicallnotes import schema
from aicallnotes.quality import sha256_of_file


class StoreError(Exception):
    """Raised when a record or file cannot be committed."""


class ArchiveStore:
    """One folder, JSON metadata plus media, validated before commit."""

    def __init__(self, folder):
        self.folder = folder
        os.makedirs(folder, exist_ok=True)

    def _atomic_write(self, filename, write_fn):
        path = os.path.join(self.folder, filename)
        fd, tmp = tempfile.mkstemp(dir=self.folder, suffix=".tmp")
        try:
            with os.fdopen(fd, "wb") as handle:
                write_fn(handle)
            os.replace(tmp, path)
        except Exception:
            if os.path.exists(tmp):
                os.unlink(tmp)
            raise
        return path

    def save_audio(self, call_id, filename, data, codec, container,
                   channels, sample_rate):
        """Store media bytes and return metadata with sha256 and size."""
        def write(handle):
            handle.write(data)
        path = self._atomic_write(filename, write)
        meta = {
            "call_id": call_id,
            "filename": filename,
            "sha256": sha256_of_file(path),
            "byte_count": len(data),
            "codec": codec,
            "container": container,
            "channels": channels,
            "sample_rate": sample_rate,
        }
        self.save_json(call_id, f"{call_id}_audio.json", meta)
        return meta

    def verify_audio(self, call_id, filename):
        """Check a stored file exists and is readable. A missing or
        unreadable file is not ok."""
        path = os.path.join(self.folder, filename)
        if not os.path.exists(path):
            return {"ok": False, "state": "failed",
                    "reason": "file_missing"}
        try:
            size = os.path.getsize(path)
        except OSError:
            return {"ok": False, "state": "failed", "reason": "unreadable"}
        return {"ok": True, "state": "verified", "byte_count": size,
                "sha256": sha256_of_file(path)}

    def save_json(self, call_id, filename, payload):
        """Validate then atomically write a JSON payload."""
        problems = schema.validate_call_record(payload) \
            if "id" in payload and "source_app" in payload else []
        if problems:
            raise StoreError("; ".join(problems))

        def write(handle):
            handle.write(json.dumps(payload, ensure_ascii=False,
                                    indent=2).encode("utf-8"))
        return self._atomic_write(filename, write)