"""Call detection for AI Call Notes.

Turns provider events into suspected or confirmed call records.
Detection is local: the app watches its own event source and never
guesses from content that has not arrived yet.
"""

from aicallnotes import schema

EVENT_STATES = {
    "call_started": "suspected",
    "call_confirmed": "confirmed",
    "call_ended": "ended",
    "call_unknown": "unknown",
}


class DetectionError(Exception):
    """Raised when an event cannot be mapped to a detection state."""


def event_to_detection_state(event_state):
    if event_state not in EVENT_STATES:
        raise DetectionError(f"unknown event state: {event_state}")
    return EVENT_STATES[event_state]


def detect_call(record, event_state):
    """Update a record's detection state from a provider event."""
    record["detection_state"] = event_to_detection_state(event_state)
    problems = schema.validate_call_record(record)
    if problems:
        raise DetectionError("; ".join(problems))
    return record