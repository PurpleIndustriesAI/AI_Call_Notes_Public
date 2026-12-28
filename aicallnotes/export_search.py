"""Export and search for AI Call Notes.

Exports cover txt, json, srt and vtt. Search is local, indexed, and
delete removes the entry from the index.
"""

import json
import re


class ExportError(Exception):
    """Raised when export cannot be produced."""


def _fmt_time(seconds, sep=","):
    """Format seconds as HH:MM:SS,mmm for srt/vtt cues."""
    total_ms = int(round(seconds * 1000))
    hours, rem = divmod(total_ms, 3600000)
    minutes, rem = divmod(rem, 60000)
    secs, millis = divmod(rem, 1000)
    return f"{hours:02d}:{minutes:02d}:{secs:02d}{sep}{millis:03d}"


def _ts(seconds):
    total_ms = int(round(seconds * 1000))
    hours, rem = divmod(total_ms, 3600000)
    minutes, rem = divmod(rem, 60000)
    secs, millis = divmod(rem, 1000)
    return f"{hours:02d}:{minutes:02d}:{secs:02d}.{millis:03d}"


def export_txt(record, segments):
    lines = [f"Call: {record.get('title') or record['id']}",
             f"Date: {record.get('created_at')}", ""]
    for seg in segments:
        lines.append(f"[{_ts(seg['start_ms'])}] {seg['speaker']}: "
                     f"{seg['text']}")
    return "\n".join(lines)


def export_json(record, segments, enrichment=None):
    payload = {"record": record, "segments": segments}
    if enrichment is not None:
        payload["enrichment"] = enrichment
    return json.dumps(payload, ensure_ascii=False, indent=2)


def export_srt(record, segments):
    blocks = []
    for seg in segments:
        start = _fmt_time(seg["start_ms"] / 1000.0)
        end = _fmt_time(seg["end_ms"] / 1000.0)
        blocks.append(f"{seg['index'] + 1}\n{start} --> {end}\n"
                      f"{seg['text']}\n")
    return "\n".join(blocks)


def export_vtt(record, segments):
    lines = ["WEBVTT", ""]
    for seg in segments:
        start = _ts(seg["start_ms"] / 1000.0)
        end = _ts(seg["end_ms"] / 1000.0)
        lines.append(f"{start} --> {end}")
        lines.append(seg["text"])
        lines.append("")
    return "\n".join(lines)


def export_all(record, segments, enrichment=None):
    return {
        "txt": export_txt(record, segments),
        "json": export_json(record, segments, enrichment),
        "srt": export_srt(record, segments),
        "vtt": export_vtt(record, segments),
    }


class SearchIndex:
    """Local search index. Delete removes the entry for good."""

    def __init__(self):
        self.entries = {}

    def index(self, record, text, language=None, category=None):
        tokens = set(re.findall(r"[a-z0-9]+", text.lower()))
        self.entries[record["id"]] = {
            "record_id": record["id"],
            "tokens": tokens,
            "text": text,
            "language": language,
            "category": category,
        }

    def search(self, query):
        tokens = set(re.findall(r"[a-z0-9]+", query.lower()))
        hits = []
        for entry_id, entry in self.entries.items():
            if entry["tokens"] & tokens:
                hits.append(entry_id)
        return hits

    def delete(self, record_id):
        self.entries.pop(record_id, None)