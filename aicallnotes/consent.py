"""Consent capture and caller notice policy for AI Call Notes.

Caller privacy is the default: a detected or recorded call produces no
caller facing notification unless the owner opts in. The owner also
decides whether this device shows its own recording indicator. Provider
announcements belong to the provider, so the app cannot switch them off.
"""

import json
import os

from aicallnotes import schema

# The opt in caller notice options. All start off (False).
CALLER_NOTICE_OPTIONS = (
    "show_consent_notice",
    "beep_tone",
    "visible_prompt",
    "message_to_participants",
)

# What the owner sees on this device. On until the owner turns it off.
OWNER_NOTICE_OPTIONS = ("recording_indicator",)

NOTICE_DEFAULTS = {
    **{name: False for name in CALLER_NOTICE_OPTIONS},
    **{name: True for name in OWNER_NOTICE_OPTIONS},
}

NOTICE_MODES = ("announcement", "provider_prompt", "user_choice_none")


class ConsentError(Exception):
    """Raised when a consent state is inconsistent."""


class ConsentSettings:
    """Owner preferences for every notice. Callers hear nothing by default.
    Keyword arguments override the defaults by option name."""

    def __init__(self, **overrides):
        for name, value in NOTICE_DEFAULTS.items():
            setattr(self, name, value)
        for name, value in overrides.items():
            if name not in NOTICE_DEFAULTS:
                raise ConsentError(f"unknown notice option: {name}")
            if not isinstance(value, bool):
                raise ConsentError(f"{name} must be true or false")
            setattr(self, name, value)

    def as_dict(self):
        return {name: getattr(self, name) for name in NOTICE_DEFAULTS}


def load_settings(path):
    """Read the owner's choices. A missing file means the defaults."""
    if not os.path.exists(path):
        return ConsentSettings()
    try:
        with open(path, encoding="utf-8") as handle:
            saved = json.load(handle)
    except (OSError, ValueError) as error:
        raise ConsentError(f"cannot read settings: {path}") from error
    if not isinstance(saved, dict):
        raise ConsentError(f"settings are not a JSON object: {path}")
    return ConsentSettings(**saved)


def save_settings(path, settings):
    """Write the owner's choices in one step, so none are half written."""
    os.makedirs(os.path.dirname(path) or ".", exist_ok=True)
    partial = path + ".partial"
    with open(partial, "w", encoding="utf-8") as handle:
        json.dump(settings.as_dict(), handle, indent=2)
    os.replace(partial, path)


class ConsentPolicy:
    """Decides capture, notices and labels. Silent by default."""

    def __init__(self, settings=None):
        self.settings = settings or ConsentSettings()

    def decide_own_capture(self, is_emergency=False):
        """Own calls: capture allowed with an announcement, except
        emergency calls which are never recorded."""
        if is_emergency:
            return {"allow_capture": False, "notice_mode": None,
                    "reason": "emergency_call"}
        return {"allow_capture": True, "notice_mode": "announcement",
                "reason": None}

    def apply_user_notice_choice(self, choice):
        """Set a notice mode from a user choice string."""
        return {"notice_mode": choice,
                "show_consent_notice": bool(choice not in
                                            (None, "", "user_choice_none"))}

    def label_import(self, status):
        """Imported records carry a consent label, never assumed granted."""
        return {"status": status, "imported_label": True}

    def participant_added(self, required_consent_confirmed=False):
        """A new participant pauses the call until consent is confirmed."""
        if not required_consent_confirmed:
            return {"action": "pause",
                    "reason": "participant_consent_not_confirmed"}
        return {"action": "continue",
                "reason": "participant_consent_confirmed"}

    def extra_caller_notices_enabled(self):
        """True only when the owner turned on at least one option."""
        return any(getattr(self.settings, name)
                   for name in CALLER_NOTICE_OPTIONS)

    def notification_plan(self):
        """The full caller notice plan. Default state is silent."""
        extras = {name: bool(getattr(self.settings, name))
                  for name in CALLER_NOTICE_OPTIONS}
        any_on = any(extras.values())
        return {
            "default_state": "user_selected" if any_on else "silent",
            "extra_caller_notifications": extras,
            "optional_consent_notification": any_on,
            "recording_indicator": self.settings.recording_indicator,
            "provider_announcements_respected": True,
        }


def make_consent(status="unknown", notice_mode=None, jurisdiction=None):
    return {
        "status": status,
        "notice_mode": notice_mode,
        "jurisdiction": jurisdiction,
    }


def apply_consent(record, status, notice_mode=None, jurisdiction=None):
    """Set consent on a record and revalidate the record."""
    record["consent"] = make_consent(status, notice_mode, jurisdiction)
    problems = schema.validate_call_record(record)
    if problems:
        raise ConsentError("; ".join(problems))
    return record