# Change log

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