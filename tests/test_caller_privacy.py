"""Acceptance tests: caller privacy by default.

Verifies the two acceptance rows for the new rule:
1. With default settings a detected or recorded call produces no caller
   facing notification. The app is silent.
2. Every opt in caller notice takes effect only when the user turns it on.
3. The owner can turn the recording indicator off, and the choice stays.
"""

import contextlib
import hashlib
import io
import json
import os
import shutil
import tempfile
import unittest

from aicallnotes.app import build_app, import_call, main
from aicallnotes.consent import (CALLER_NOTICE_OPTIONS, ConsentPolicy,
                                 ConsentSettings)

PROJECT_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SCRATCH = os.path.join(PROJECT_ROOT, "data", "privacy_tests")


def scratch_root():
    """Scratch folders stay on the project drive, never on C:."""
    os.makedirs(SCRATCH, exist_ok=True)
    return tempfile.mkdtemp(dir=SCRATCH)


class TestDefaultSilent(unittest.TestCase):
    def test_default_settings_are_silent(self):
        settings = ConsentSettings()
        for name in CALLER_NOTICE_OPTIONS:
            self.assertFalse(getattr(settings, name), name)

    def test_default_plan_is_silent(self):
        plan = ConsentPolicy().notification_plan()
        self.assertEqual(plan["default_state"], "silent")
        for name, value in plan["extra_caller_notifications"].items():
            self.assertFalse(value, name)

    def test_indicator_is_on_until_the_owner_turns_it_off(self):
        self.assertTrue(
            ConsentPolicy().notification_plan()["recording_indicator"])
        plan = ConsentPolicy(ConsentSettings(
            recording_indicator=False)).notification_plan()
        self.assertFalse(plan["recording_indicator"])
        self.assertEqual(plan["default_state"], "silent")
        # The provider makes these, so the app cannot claim to stop them.
        self.assertTrue(plan["provider_announcements_respected"])

    def test_recorded_call_default_produces_no_caller_notice(self):
        root = scratch_root()
        try:
            app = build_app(root, os.path.join(PROJECT_ROOT, "models"))
            audio = os.path.join(root, "sample_call.bin")
            with open(audio, "wb") as f:
                f.write(b"RIFFfakeaudiobytes")
            result = import_call(app, audio, title="sample call")
            self.assertTrue(result["ok"])
            plan = app["policy"].notification_plan()
            # default settings: the recorded call alerts no caller
            self.assertEqual(plan["default_state"], "silent")
            self.assertFalse(plan["optional_consent_notification"])
            self.assertFalse(policy_extra_any(plan))
            self.assertEqual(result["record"]["quality"]["sha256"],
                             hashlib.sha256(b"RIFFfakeaudiobytes").hexdigest())
        finally:
            shutil.rmtree(root, ignore_errors=True)


class TestOptInNotices(unittest.TestCase):
    def test_extra_notices_off_until_user_enables(self):
        policy = ConsentPolicy()
        self.assertFalse(policy.extra_caller_notices_enabled())

    def test_each_option_takes_effect_only_when_enabled(self):
        for name in CALLER_NOTICE_OPTIONS:
            settings = ConsentSettings()
            self.assertFalse(getattr(settings, name), name)
            setattr(settings, name, True)
            plan = ConsentPolicy(settings).notification_plan()
            self.assertTrue(plan["extra_caller_notifications"][name], name)
            self.assertEqual(plan["default_state"], "user_selected")

    def test_all_caller_options_on(self):
        settings = ConsentSettings(show_consent_notice=True, beep_tone=True,
                                   visible_prompt=True,
                                   message_to_participants=True)
        plan = ConsentPolicy(settings).notification_plan()
        self.assertEqual(plan["default_state"], "user_selected")
        self.assertTrue(all(plan["extra_caller_notifications"].values()))
        self.assertTrue(plan["provider_announcements_respected"])

    def test_app_wiring_uses_silent_defaults(self):
        root = scratch_root()
        try:
            app = build_app(root, os.path.join(PROJECT_ROOT, "models"))
            plan = app["policy"].notification_plan()
            self.assertEqual(plan["default_state"], "silent")
            self.assertEqual(app["sync"].mode, "local_only")
        finally:
            shutil.rmtree(root, ignore_errors=True)


class TestOwnerSettingsCommand(unittest.TestCase):
    def setUp(self):
        self.root = scratch_root()
        self.addCleanup(shutil.rmtree, self.root, ignore_errors=True)

    def run_app(self, *args):
        output = io.StringIO()
        with contextlib.redirect_stdout(output):
            main([*args, "--root", self.root])
        return json.loads(output.getvalue())

    def test_choices_stay_after_a_restart(self):
        self.run_app("settings", "--set", "recording_indicator=off",
                     "--set", "beep_tone=on")
        shown = self.run_app("settings")
        self.assertFalse(shown["recording_indicator"])
        self.assertTrue(shown["beep_tone"])
        self.assertFalse(
            self.run_app("report")["consent_notification"]
            ["recording_indicator"])

    def test_bad_choices_are_refused_and_change_nothing(self):
        for choice in ("beep_tone=maybe", "unknown=on", "beep_tone"):
            with self.assertRaises(SystemExit), \
                    contextlib.redirect_stderr(io.StringIO()):
                self.run_app("settings", "--set", choice)
        self.assertFalse(
            os.path.exists(os.path.join(self.root, "settings.json")))

    def test_damaged_settings_are_reported(self):
        path = os.path.join(self.root, "settings.json")
        for content in ("not json", "[]", '{"beep_tone": "off"}'):
            with open(path, "w", encoding="utf-8") as handle:
                handle.write(content)
            with self.assertRaises(SystemExit), \
                    contextlib.redirect_stderr(io.StringIO()):
                self.run_app("report")

    def test_documented_import_command_works(self):
        audio = os.path.join(self.root, "call.mp3")
        with open(audio, "wb") as handle:
            handle.write(b"example")
        result = self.run_app("import", audio, "--source", "phone_android",
                              "--direction", "incoming", "--title",
                              "Front desk", "--consent", "granted")
        record = result["record"]
        self.assertEqual(record["direction"], "incoming")
        self.assertEqual(record["title"], "Front desk")
        self.assertEqual(record["consent"]["status"], "granted")


def policy_extra_any(plan):
    return any(plan["extra_caller_notifications"].values())


if __name__ == "__main__":
    unittest.main()