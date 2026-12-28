"""Source matrix, dedup and correlation for AI Call Notes.

The matrix states what each source can do, honestly: no universal
capture claim. Dedup keeps one logical call per provider event.
"""

VALID_CAPABILITY_STATES = ("supported", "conditional", "unsupported")

# One row per source: (source name, detection, audio import).
SOURCE_ROWS = [
    ("phone_android", "conditional", "conditional"),
    ("phone_ios", "conditional", "conditional"),
    ("desktop_call_app", "unsupported", "conditional"),
    ("voip_provider", "conditional", "conditional"),
    ("video_call_provider", "conditional", "conditional"),
    ("carrier_notification", "conditional", "unsupported"),
    ("manual_import", "supported", "supported"),
    ("email_transcript", "unsupported", "unsupported"),
    ("calendar_event", "unsupported", "unsupported"),
    ("recording_app", "conditional", "supported"),
    ("voicemail", "conditional", "conditional"),
]

DEFAULT_SOURCES = [
    {"source": name, "detection": detection, "audio_import": audio}
    for name, detection, audio in SOURCE_ROWS
]


def source_matrix():
    """Return the source capability rows. Detection and audio_import
    are always in the allowed state set."""
    rows = []
    for entry in DEFAULT_SOURCES:
        caps = {"detection": entry["detection"],
                "audio_import": entry["audio_import"]}
        for key, value in caps.items():
            if value not in VALID_CAPABILITY_STATES:
                raise ValueError(f"invalid capability {key}: {value}")
        rows.append({"source": entry["source"], "capabilities": caps})
    return rows


def dedup_events(events):
    """One logical call per provider event id. Events with only time
    overlap never create a second call. Nothing is captured yet."""
    seen = set()
    calls = []
    for event in events:
        event_id = event.get("provider_event_id")
        if event_id is not None:
            if event_id in seen:
                continue
            seen.add(event_id)
        calls.append({"source": event.get("source"),
                      "provider_event_id": event_id,
                      "capture_state": "not_started"})
    return calls


def correlate(record, call):
    """Match a record to a call. A durable provider event id on both
    sides confirms; a missing id stays only a candidate."""
    rec_id = record.get("provider_event_id")
    call_id = call.get("provider_event_id")
    if rec_id is None:
        return "candidate_match"
    if rec_id == call_id:
        return "confirmed_match"
    return "no_match"