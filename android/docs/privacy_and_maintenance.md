# Android privacy and maintenance wiki

[Android guide](../README.md) · [Release notes](releases/v2.2.1.md) · [Documentation index](doc_index.md)

## Consent and storage

Record only after you have the required consent. In Nevada, an in person conversation needs one person in it, and a phone call needs everybody on it. Android microphone permission only enables the hardware. If Android prompts for it, return to the Library and confirm consent again. Stop when the conversation ends or anyone withdraws consent. AI Call Notes uses the phone microphone. Use an authorized export to bring in material from another app.

The archive is stored on the phone. Android cloud backup and device transfer rules exclude app storage. Optional Drive backup requires an explicit connection and an eligible consent confirmed item. Exports are readable files. Review where each file goes. Removing a local record does not remove copies already exported or backed up. Keep portable recovery files and recovery passphrases separate.

Before uninstalling or clearing storage, preserve the records you intend to keep. Test the copy before removing the app. If an update is rejected, keep the installed app and share only the error and Android version with the maintainer.

## Troubleshooting and feedback

| Symptom | What to check |
| --- | --- |
| Update is declined | Confirm Android 12 or newer, ARM64, and the signed release file. Keep the existing app and records. |
| Recording will not start | Confirm the microphone permission and fresh consent prompt. Close an active phone call before testing a microphone recording. |
| File picker unavailable | Use the Android file picker on a supported device. Report the error if it stays unavailable. |
| Speech to text is unavailable | Verify a matched encoder, decoder and tokens set before importing models in Settings. |
| Android accessibility issue | Describe which control you reached and what you heard or expected. Use a fictional example. |

Use [the issue forms](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/issues/new/choose) or reply to the person who supplied the installer. Include the app version, phone model, Android version, expected result and visible result. Keep private audio, transcripts, account information and passphrases out of reports.

## Release and security evidence

The signed APK, certificate, exact source and offline emulator checks appear in the [release receipt](releases/Release_Receipt.json) and [APK verification](releases/Apk_Verification.json). The [software bill of materials](releases/Runtime_SBOM.json) covers resolved Maven modules and packaged native files. The [advisory receipt](releases/Advisory_Summary.json) records the public OSV lookup. Embedded native dependency coverage is incomplete, and the private GitHub repository reported Dependabot alerts disabled.

The disposable test image returned solid black screenshots, including with software rendering. The documentation diagram represents the observed workflow. Physical ARM64 hardware, spoken TalkBack, an actual recovery key transfer, connected Drive and speech quality remain unverified.

## Qwen 4 maintenance

Start with the exact source, package and signing hashes. Reproduce a reported issue with fictional text, a fresh emulator and host audio disabled. Preserve permission checks, visible recording and existing notes. Report the outcome and relevant limitations alongside the test identity. Update the tagged index and map when adding a managed document. Codex GPT 6 performed the release validation with Codex review agents. An Astra documentation proposal supplied additional review notes. Its exact serving model was unavailable.
