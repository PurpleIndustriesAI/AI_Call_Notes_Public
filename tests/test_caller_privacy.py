"""Acceptance tests: caller privacy by default.

Verifies the two acceptance rows for the new rule:
1. With default settings a detected or recorded call produces no caller
   facing notification. The app is silent; the mandatory recording notice
   stays on and is not an extra notification.
2. Every opt in caller notice takes effect only when the user turns it on.
"""

import os
import shutil
import tempfile
import unittest

from aicallnotes.app import build_app, import_call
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

    def test_mandatory_notices_stay_on(self):
        plan = ConsentPolicy().notification_plan()
        self.assertTrue(plan["mandatory_recording_indicator"])
        self.assertTrue(plan["provider_announcements_respected"])
        self.assertTrue(plan["mandatory_notices"]["recording_indicator"])
        self.assertTrue(plan["mandatory_notices"]["provider_announcements"])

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
            # the only caller facing signal is the mandatory recording notice
            self.assertTrue(plan["mandatory_recording_indicator"])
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

    def test_all_options_on_keeps_mandatory_notices(self):
        settings = ConsentSettings(show_consent_notice=True, beep_tone=True,
                                   visible_prompt=True,
                                   message_to_participants=True)
        plan = ConsentPolicy(settings).notification_plan()
        self.assertEqual(plan["default_state"], "user_selected")
        self.assertTrue(all(plan["extra_caller_notifications"].values()))
        self.assertTrue(plan["mandatory_recording_indicator"])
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


def policy_extra_any(plan):
    return any(plan["extra_caller_notifications"].values())


if __name__ == "__main__":
    unittest.main()