# Install, AI Call Notes

AI Call Notes runs on Windows, macOS, Linux and Android. iOS is planned for
a later release. The app is local first: all call data stays on your device
unless you turn on encrypted sync in settings.

## What you need
* Python 3.10 or newer. On Windows get it from the Microsoft Store or from
  python.org. On macOS and Linux use your normal package manager.
* The `cryptography` package. `python -m pip install .` installs it.

## Install on Windows
1. Copy the AI Call Notes folder to a drive of your choice.
2. Run `python -m pip install .` in that folder.
3. Run `run_ai_call_notes.bat report` in a terminal.

## Install on macOS and Linux
1. Copy the folder somewhere you keep your files.
2. Run `python3 -m pip install .` in that folder.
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

After the installation, tap **Get speech to text** once. This needs version 2.3.0. See [Simple setup](docs/Simple_Setup.md).

## Use it
* Import a recording: `python -m aicallnotes.app --root data --models models import yourfile.m4a --title "Team call"`.
* List the queue: `python -m aicallnotes.app --root data --models models queue`.
* Show your notice choices: `python -m aicallnotes.app --root data settings`.
* Change one: `python -m aicallnotes.app --root data settings --set recording_indicator=off`.
* See the report: `python -m aicallnotes.app --root data --models models report`.

## Consent and your notifications

* On Android, an in person recording needs your own consent. A phone call on speaker needs the consent of everybody on it. The app requests microphone permission at the recording step.
* Android cannot capture another app's call audio. Import only recordings or transcripts that you are authorized to use.
* Version 2.3.0 lets you choose the notifications in Settings. Notifications are not consent. Read [Las Vegas use](docs/Las_Vegas_Use.md) for the rules in Nevada.
* If consent is withdrawn, stop recording.
