"""Local, offline transcript engines for AI Call Notes.

Engines produce a segment list: a list of dicts with keys
call_id, index, start_ms, end_ms, text, speaker, engine, confidence.
Everything runs on the owner's machine; no audio leaves the device.
"""

import re


class TranscriptError(Exception):
    """Raised when an engine cannot process the media file."""


def normalize_text(text):
    """Basic cleanup kept engine agnostic."""
    if text is None:
        return ""
    text = re.sub(r"\s+", " ", str(text)).strip()
    return text


class WordTimestampEngine:
    """Word level timing stub used by the segment pipeline."""

    engine = "word_timestamp"

    def transcribe(self, media_path):
        raise NotImplementedError("engine not implemented in this build")


class WhisperEngine:
    """Local Whisper family engine. Produces segment dicts."""

    engine = "whisper"

    def transcribe(self, media_path):
        raise NotImplementedError("engine not implemented in this build")


def segment(call_id, index, start_ms, end_ms, text, speaker, engine,
            confidence=None):
    """Build one validated segment dict."""
    return {
        "call_id": call_id,
        "index": index,
        "start_ms": start_ms,
        "end_ms": end_ms,
        "text": text,
        "speaker": speaker,
        "engine": engine,
        "confidence": confidence,
    }


def merge_segments(segments):
    """Sort by start time, merge gaps below the default threshold."""
    segments = sorted(segments, key=lambda s: s["start_ms"])
    merged = []
    for seg in segments:
        if merged and seg["start_ms"] - merged[-1]["end_ms"] <= 500:
            merged[-1]["text"] = normalize_text(
                merged[-1]["text"] + " " + seg["text"])
            merged[-1]["end_ms"] = seg["end_ms"]
        else:
            merged.append(dict(seg))
    for i, seg in enumerate(merged):
        seg["index"] = i
    return merged