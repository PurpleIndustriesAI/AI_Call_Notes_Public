# Install, AI Call Notes

AI Call Notes runs on Windows, macOS, Linux and Android. iOS is planned for
a later release. The app is local first: all call data stays on your device
unless you turn on encrypted sync in settings.

## What you need
* Python 3.10 or newer. On Windows get it from the Microsoft Store or from
  python.org. On macOS and Linux use your normal package manager.
* About 1.1 GB of free space for the two bundled small models.

## Install on Windows
1. Copy the AI Call Notes folder to a drive of your choice. The default
   recommendation is the SleepyDrago drive, for example F:\Grok Bot.
2. Double click run_ai_call_notes.bat. It starts the app hidden, with no
   console window on your screen.
3. First run only: fetch the bundled models with
   `python fetch_models.py --models models`. The models are whisper tiny
   for transcription and a small language model for enrichment. Both files
   are safetensors only.

## Install on macOS and Linux
1. Copy the folder somewhere you keep your files.
2. Fetch the models once: `python3 fetch_models.py --models models`.
3. Run the app: `python3 -m aicallnotes.app --root data --models models report`
   to see the capability and privacy report.

## Install on Android
1. Use only the owner approved, verified signed Android release for your device.
   Confirm the package version, signing identity and checksum first. The source
   repository alone does not provide a verified installer.
2. Android 12 or newer is required. The app records only its own microphone
   session with informed consent and imports authorized recordings or text.
3. If Android refuses installation, stop and ask the release owner for a verified
   supported installation route. Do not change security settings to work around
   a refusal. android/README.md has build requirements, test reports and limits. See [Android quick start](android/Consumer_Quick_Start_2.2.1.md) after the verified 2.2.1 release is available.

## Use it
* Import a recording: `python -m aicallnotes.app --root data --models models import yourfile.m4a --title "Team call"`.
* Process the queue: `python -m aicallnotes.app --root data --models models queue`.
* See the report: `python -m aicallnotes.app --root data --models models report`.

## Consent and visible recording

* On Android, record a conversation only after all participants have been informed and any required consent obtained. The app requests microphone permission at the recording step and shows a recording indicator.
* Android cannot capture another app's call audio. Import only recordings or transcripts that you are authorized to use.
* Optional result notifications are not recording consent. Mandatory recording indicators and provider notices stay active. Turning off extra notices does not grant authority to record.
* If consent is withdrawn, stop recording.
