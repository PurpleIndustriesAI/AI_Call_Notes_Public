"""Versioned record schema for AI Call Notes.

Every stored call record, segment and quality object validates against
these shapes before it is committed to the archive store. Unknown extra
fields are rejected so downstream readers never guess.
"""

RECORD_FIELDS = {
    "id": str,
    "source_app": str,
    "provider_event_id": (str, type(None)),
    "direction": (str, type(None)),
    "title": (str, type(None)),
    "detection_state": str,
    "capture_state": str,
    "consent": dict,
    "quality": dict,
    "tags": list,
    "notes": (str, type(None)),
    "created_at": str,
    "updated_at": str,
}

DIRECTIONS = ("incoming", "outgoing", "unknown")
DETECTION_STATES = ("suspected", "confirmed", "ended", "unknown")
CAPTURE_STATES = ("not_started", "imported", "recorded", "failed",
                  "unsupported", "unknown")
CONSENT_STATUS = ("granted", "refused", "unknown", "mandatory_notice")

SEGMENT_FIELDS = {
    "call_id": str,
    "index": int,
    "start_ms": (int, float),
    "end_ms": (int, float),
    "text": str,
    "speaker": str,
    "engine": str,
    "confidence": (int, float, type(None)),
}

QUALITY_FIELDS = {
    "state": str,
    "sha256": (str, type(None)),
    "byte_count": (int, type(None)),
    "coverage": str,
    "warnings": list,
    "confidence": (int, float, type(None)),
}

QUALITY_STATES = ("VERIFYING", "VERIFIED", "PARTIAL", "FAILED")


def new_call_record(call_id, source_app):
    """Build a fresh record. Consent starts unknown, never assumed."""
    import datetime
    now = datetime.datetime.now(datetime.timezone.utc).isoformat()
    return {
        "id": call_id,
        "source_app": source_app,
        "provider_event_id": None,
        "direction": "unknown",
        "title": None,
        "detection_state": "suspected",
        "capture_state": "not_started",
        "consent": {"status": "unknown", "notice_mode": None,
                    "jurisdiction": None},
        "quality": {"state": "VERIFYING", "sha256": None,
                    "byte_count": None, "coverage": "unknown_coverage",
                    "warnings": [], "confidence": None},
        "tags": [],
        "notes": None,
        "created_at": now,
        "updated_at": now,
    }


def _check_fields(obj, fields, label, problems):
    for key in obj:
        if key not in fields:
            problems.append(f"unknown {label} field: {key}")
    for key, expected in fields.items():
        if key not in obj:
            problems.append(f"missing {label} field: {key}")
            continue
        value = obj[key]
        if isinstance(expected, tuple):
            if not isinstance(value, expected):
                problems.append(f"{label} field {key} has wrong type")
        elif not isinstance(value, expected):
            problems.append(f"{label} field {key} has wrong type")


def validate_call_record(record):
    """Return a list of problems. Empty list means valid."""
    problems = []
    if not isinstance(record, dict):
        return ["record must be a dict"]
    _check_fields(record, RECORD_FIELDS, "record", problems)
    if record.get("direction") not in DIRECTIONS:
        problems.append(f"direction must be one of {DIRECTIONS}")
    if record.get("detection_state") not in DETECTION_STATES:
        problems.append("detection_state invalid")
    if record.get("capture_state") not in CAPTURE_STATES:
        problems.append("capture_state invalid")
    consent = record.get("consent")
    if isinstance(consent, dict):
        if consent.get("status") not in CONSENT_STATUS:
            problems.append("consent status invalid")
    else:
        problems.append("consent must be a dict")
    quality = record.get("quality")
    if isinstance(quality, dict):
        if quality.get("state") not in QUALITY_STATES:
            problems.append("quality state invalid")
    else:
        problems.append("quality must be a dict")
    return problems


def validate_segment(segment):
    problems = []
    if not isinstance(segment, dict):
        return ["segment must be a dict"]
    _check_fields(segment, SEGMENT_FIELDS, "segment", problems)
    return problems


def validate_quality(quality):
    problems = []
    if not isinstance(quality, dict):
        return ["quality must be a dict"]
    _check_fields(quality, QUALITY_FIELDS, "quality", problems)
    return problems


def validate_consent(consent):
    problems = []
    if not isinstance(consent, dict):
        return ["consent must be a dict"]
    if consent.get("status") not in CONSENT_STATUS:
        problems.append("consent status invalid")
    return problems