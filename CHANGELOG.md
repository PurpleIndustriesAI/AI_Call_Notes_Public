# Change log

## 2.3.0, 28 December 2026, test release

### Added
* Android: a switch for a detailed or a quiet recording notification. The quiet one is silent, has no timer and stays off the lock screen. A change also applies to a running recording.
* Android: a button that opens the notification page of the app in Android, where you can turn off all notifications.
* Android: in person recording needs only the consent of the user and is the default. A phone call on speaker needs the consent of everybody. Each recording stores which one applied.
* Android: one button gets speech to text. It downloads 160 MB, checks each file against a fixed SHA256 hash, continues after a lost connection and works while the app is closed. Nobody has to find model files.
* Android: transcripts are written by themselves after a recording or an import, and long ones continue where Android stopped them.
* Android: **Continue with ChatGPT** connects the ChatGPT plan of the user in the browser. New transcripts then get a title, a summary and a to do list. The sound is never sent.
* Android: **Send to Claude** opens the Claude app of the user with the transcript. Anthropic does not allow a Claude sign in inside other apps.
* [Simple setup](docs/Simple_Setup.md) for people who are not technical.
* Desktop: a `settings` command that shows and saves your notice choices, with the recording indicator as one of them.
* Las Vegas guide with the consent rules of Nevada.

### Fixed
* Android: text typed into a recording without a transcript was lost without a message. It is now saved.
* Android: an open recording now uses the whole phone screen and has a **Back to all recordings** button.
* Desktop import stored the word "imported" as the SHA256 hash and marked the record verified. It now stores the real hash of the file.
* The documented import command failed. A file path, `--title`, `--direction` and `--consent` now work.
* `cryptography` is now a declared dependency. A clean installation failed without it.
* The Windows launcher printed an error for its first line, and stopped when no command was given.
* The guides said that desktop speech to text works. It is not implemented, and the guides now say so.

### Changed
* The report uses `recording_indicator` in place of `mandatory_recording_indicator`, because the owner can change it.
* The public repository has the name `AI_Call_Notes_Public`.

### Tested
* 51 desktop tests, 46 Android unit tests and 13 tests on an Android 16 emulator passed.
* The signed release version was tested on the emulator: one tap setup, a spoken recording that became the correct text, and the update from 2.2.1 with a recording that stayed.
* The one button setup took 50 seconds on the emulator with the app in the background. A spoken test recording then became the correct text.
* The sign in page of OpenAI accepts the request of the app and shows its name. The rest of the ChatGPT path ran against a stand in for OpenAI: sign in, renewal, notes, limits and sign out. A real ChatGPT account and the Claude app were not tested.
* A recording with all notifications off was saved and verified on the emulator.
* Not tested: a physical phone, the look of the new settings, and the Android page that the new button opens. The emulator has no Settings app and returns black screenshots.

## 2.2.1, 27 December 2026, release candidate

* Android version code 2; unchanged package identity and signing configuration.
* Build base includes the separately reviewed fresh consent and privacy source changes; native acceptance remains pending.
* Source identity update only. Signed APK, device acceptance, speech model provenance and distribution are pending. Previous 2.2.0 test reports do not establish acceptance of this candidate.

## 2.2.0, 19 December 2026

### Added
* First Android app that builds, with a signed release, icons, plain words
  and six tests that drive the app on a phone. See android/README.md.

### Fixed
* A refused recording no longer ends the Android app.
* The warning about a long silence waits for 15 seconds, not for one.
* Google sign in and uploads call methods that exist.

## 2.1.0, 15 December 2026

### Added
* Caller privacy by default. Every caller facing notice is now an opt in
  user option that ships off: consent notice, beep tone, visible prompt and
  message to participants. Default state is silent.
* Acceptance tests in tests/test_caller_privacy.py that verify the silent
  default and the opt in behaviour with real results.
* Privacy policy file PRIVACY.md.

### Changed
* The app wiring in build_app now uses the silent default settings.
* notification_plan keeps its stable keys and adds a structured view with
  default_state, extra_caller_notifications and mandatory_notices.

### Kept
* Mandatory recording notices and provider announcements stay on in every
  mode. The new rule only governs extra notices beyond the required ones.

## 2.0.0, 14 December 2026

### Added
* First public reference core. Local first archive, durable transcription
  queue, bundled small language model enrichment with deterministic
  fallback, export in TXT JSON SRT and WebVTT, offline search, encrypted
  sync option.