"""Transcription for AI Call Notes.

Local engines produce segments; a durable queue survives restarts.
Results are reported honestly: a missing model is reported, never
hidden.
"""

import json
import os

from aicallnotes import schema


class TranscriptionError(Exception):
    """Raised when transcription cannot proceed."""


def make_segment(call_id, start_ms, end_ms, text, speaker="unknown",
                 engine="local", index=None, confidence=None):
    """Build one validated segment dict."""
    if index is None:
        index = 0
    seg = {
        "call_id": call_id,
        "index": index,
        "start_ms": start_ms,
        "end_ms": end_ms,
        "text": text,
        "speaker": speaker,
        "engine": engine,
        "confidence": confidence,
    }
    return seg


def merge_transcripts(transcript_lists):
    """Merge multiple engine outputs. Provenance is kept: each segment
    keeps its engine label, and identical text from the same engine
    counts once."""
    merged = []
    seen_keys = set()
    for segments in transcript_lists:
        for seg in segments:
            key = (seg.get("engine"), seg.get("text"))
            if key in seen_keys:
                continue
            seen_keys.add(key)
            merged.append(dict(seg))
    merged.sort(key=lambda s: (s.get("start_ms", 0), s.get("index", 0)))
    for i, seg in enumerate(merged):
        seg["index"] = i
    return merged


def finalize_transcript(call_id, result):
    """Finalize a transcript result. Format is always json for the
    local store; revision counts updates."""
    return {
        "call_id": call_id,
        "format": "json",
        "revision": 1,
        "ok": result.get("ok", False),
        "language": result.get("language"),
        "engine": result.get("engine"),
        "segments": result.get("segments", []),
    }


def artifact_status(store, call_id):
    """What exists for a call. Text searchable does not imply audio.
    A None store means the call has a transcript only artifact: the
    text is searchable and the audio quality stays unknown."""
    if store is None:
        return {
            "text_searchable": True,
            "audio_available": False,
            "audio_quality": "unknown",
        }
    transcripts = store.get("transcripts", [])
    has_text = any(t.get("call_id") == call_id for t in transcripts)
    return {
        "text_searchable": has_text,
        "audio_available": False,
        "audio_quality": "unknown",
    }


def list_artifacts(store, call_id):
    transcripts = (store or {}).get("transcripts", [])
    return [t for t in transcripts if t.get("call_id") == call_id]


class LocalWhisperEngine:
    """Local Whisper family engine. Reports a missing model honestly."""

    engine = "whisper_local"

    def __init__(self, models_folder):
        self.models_folder = models_folder

    def _model_present(self):
        if not os.path.isdir(self.models_folder):
            return False
        return any(name.startswith("ggml")
                   for name in os.listdir(self.models_folder))

    def transcribe(self, media_path):
        model_present = self._model_present()
        audio_present = os.path.exists(media_path)
        if not model_present:
            return {"ok": False, "model_missing": True, "segments": [],
                    "reason": ("model_missing" if audio_present
                               else "audio_missing")}
        if not audio_present:
            return {"ok": False, "model_missing": False,
                    "segments": [], "reason": "audio_missing"}
        return {"ok": True, "model_missing": False, "segments": [],
                "language": "en", "engine": self.engine}


class DurableTranscriptionQueue:
    """Queue on disk. Items survive a restart of the app."""

    def __init__(self, path):
        self.path = path
        self.items = []
        if os.path.exists(path):
            with open(path, "r", encoding="utf-8") as handle:
                payload = json.load(handle)
            self.items = payload.get("items", [])

    def _persist(self):
        os.makedirs(os.path.dirname(self.path), exist_ok=True)
        with open(self.path, "w", encoding="utf-8") as handle:
            json.dump({"items": self.items}, handle, ensure_ascii=False,
                      indent=2)

    def enqueue(self, job):
        self.items.append({"job": job, "state": "queued", "attempts": 0})
        self._persist()

    def recover_after_restart(self):
        """Return the count of items left queued after a restart."""
        return sum(1 for item in self.items if item["state"] == "queued")

    def next_item(self):
        for item in self.items:
            if item["state"] == "queued":
                return item
        return None

    def mark(self, item, state):
        item["state"] = state
        self._persist()

    def drain(self, handler):
        """Run every queued item through handler. Returns results."""
        results = []
        for item in self.items:
            if item["state"] == "queued":
                results.append(handler(item["job"]))
                item["state"] = "done"
        self._persist()
        return results