# AI Call Notes

## Android 2.2.1

Record with consent, import authorized audio or text, and keep an archive on your phone. Install the signed ARM64 release on Android 12 or newer.

[Download the signed Android release](https://github.com/PurpleIndustriesAI/AI-Call-Notes/releases/tag/v2.2.1) · [Android quick start](android/README.md) · [Offline guide](android/docs/index.html) · [Release evidence](android/docs/releases/v2.2.1.md)

For Android issues and feature requests, use the [public issue forms](https://github.com/PurpleIndustriesAI/AI-Call-Notes/issues/new/choose). Use fictional examples and keep recordings and account details out of reports.

The installer is a signed ARM64 build for Android 12 or newer. Please use fictional examples in public reports and keep recordings and account details private.

## Desktop reference implementation

AI Call Notes is a unified, local first call intelligence app. It detects
calls, imports recordings you already have, transcribes them with a bundled
small language model on your device, turns each call into links, summaries,
action items and categories, and keeps everything in a searchable archive.
Local only by default; cloud sync is opt in and encrypted.

Version 2.1.0.

## What it does

* Detects calls per source without forcing every source to record the same way.
* Imports authorized recordings from phone, Teams, Zoom, Discord and others.
* Transcribes with a bundled small whisper class model, on device, offline.
* Enriches each call with a bundled small language model (Qwen class 0.5B):
  links, emails, phone numbers, deadlines, action items, category, summary.
* Stores originals with SHA 256 hashes, atomic commits and a journal.
* Optional encrypted Google Drive style backup, local originals kept.
* Exact full text search over everything, offline.
* Caller privacy by default: the app is silent toward callers. Extra notices
  (consent notice, beep tone, visible prompt, message to participants) are
  user options that ship off and only take effect when you turn them on.
  Mandatory recording indicators and provider announcements always stay on.

## Requirements

* Python 3.10 or newer on Windows, Mac or Linux.
* Android: the mobile build uses the same core via the reference guide.
* No packages required; the core is standard library only.

## Install

1. Put the AI Call Notes folder in a location you control.
2. Optional, for the bundled small models: run
   `python fetch_models.py --models models`.
   The app also works without the models using the deterministic engine.
3. See INSTALL.md for the full guide for Windows, macOS, Linux and Android.

## Run

Windows: double click `run_ai_call_notes.bat`, or run:

    python -m aicallnotes.app --root data --models models report
    python -m aicallnotes.app --root data --models models import call.mp3 --source phone_android --direction incoming --consent granted

Commands: `import` a recording, `queue` to run the durable transcription
queue, `report` for the capability and privacy report.

## Tests

    python -m unittest discover -s tests

## Privacy

* Everything stays local by default.
* No credentials or personal data are stored in code or logs.
* Imports are labeled and never fabricate consent; unknown stays unknown.
* See PRIVACY.md for the full policy.

[Source and documentation index](TABLE_OF_CONTENTS.md) · [Offline index](TABLE_OF_CONTENTS.html)
