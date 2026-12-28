# AI Call Notes for Android

**Version 2.2.1 · Android 12 or newer · ARM64 phone installer**

Record conversations with consent, import audio or text you are authorized to use, and keep your archive encrypted on your phone. The Library works without an account. AI Call Notes records this phone’s microphone. Use an authorized export to bring in audio from calls or meeting apps.

[Open the 2.3.0 test release](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/releases/tag/v2.3.0) · [Version 2.3.0 notes](docs/releases/v2.3.0.md) · [Open the 2.2.1 release](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/releases/tag/v2.2.1) · [Offline user guide](docs/index.html) · [Version 2.2.1 notes](docs/releases/v2.2.1.md)

## Install

Open the signed **AI_Call_Notes_2.2.1_ARM64.apk** from the GitHub release on an Android 12 or newer ARM64 phone. If Android declines the update, keep the existing app and its data and report the warning through the issue tracker.

The installer uses package `com.purpleindustries.aicallnotes` and version code `2`. Its SHA256 is `d6e2ed50889b1742188764fabc4d0fcec684cb30e4ebd072167e13e99aef5024`. The release notes list the signing fingerprint and test evidence.

## Use the Library

1. To bring in an existing recording, tap **Import audio** and choose its source. To import shared audio or text, use **Share** in the source app and choose **AI Call Notes**.
2. To make a microphone recording, tap **Record with consent**. In version 2.2.1, inform everyone and complete all three confirmations after obtaining the required consent. If Android asks for microphone access, return to Library and confirm consent again after granting access.
3. Tap **Stop recording**. Find the saved item in **Library**, open it, and tap **Play**. You can search titles, contacts, tags, notes and transcripts.
4. Review your destination before exporting. The exported audio or transcript is a readable copy. Deleting a local record removes the local copy while any cloud copy remains separate.

## Settings and privacy

Use **Settings** for language, retention, optional result notifications and optional cellular call detection. Cellular detection saves an entry without collecting audio. The app has a recording indicator and a Stop control during recording.

Version 2.3.0 is a test release. It installs over 2.2.1 and keeps the recordings. It adds **Notifications and indicators** to Settings: a switch for a detailed or a quiet recording notification, and a button that opens the page where Android turns off all notifications of the app. **Record with consent** starts with **In person** and asks only for your own consent. **Phone call on speaker** asks for the consent of everybody on the call. See [Las Vegas use](../docs/Las_Vegas_Use.md) for the consent rules in Nevada.

Version 2.3.0 also gets speech to text with one button, writes transcripts by itself and can write notes with your ChatGPT plan. See [Simple setup](../docs/Simple_Setup.md).

Google Drive backup is optional and requires a configured build and connection. Keep a portable recovery key and its passphrase separate if you use encrypted backup. The passphrase is masked in the app. Store it privately and use the Android picker to choose a destination. If the picker is unavailable, the app displays an error and leaves your archive intact.

In version 2.2.1, local transcription needs compatible `encoder.onnx`, `decoder.onnx` and `tokens.txt` files from a verified model release. Check the model instructions before importing them.

## What we verified

Twenty six unit tests passed. The signed x86_64 build from the same source passed a clean Android emulator install and 13 checks, including consent, recording, Library persistence, and both unavailable picker paths. Playback entered the playing state with host audio disabled. Accessibility nodes were checked. Spoken TalkBack navigation, physical ARM64 phones, a successful recovery key round trip, Google Drive and speech recognition remain unverified.

## Support and privacy

[Privacy and maintenance wiki](docs/privacy_and_maintenance.md) · [Documentation index](docs/doc_index.md)

## Feedback

Use the public repository’s **Issues** tab and choose **Android bug report** or **Android feature request**. Include the app version, Android version, and steps using fictional examples. Leave recordings, transcripts, screenshots with private details, recovery keys and passphrases out of the report.
