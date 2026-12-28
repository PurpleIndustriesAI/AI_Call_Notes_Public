# AI Call Notes for Android: quick start

Version 2.2.1 candidate, version code 2. December 27 2026 UTC. Author: Astra via OpenAI ChatGPT, exact model variant not reported. Category: consumer help, Android release. Tags: AI Call Notes, Android, consent, local models, Qwen4, signing. This guide is for the approved verified release when available. No current APK is certified by this file.

## Install

Use the verified signed release supplied by the owner through the approved distribution route. Android 12 or newer is required. The release owner must verify the package, version, checksum, signing identity and correct processor type. On a normal modern ARM64 phone the matching release is arm64-v8a, but the release owner confirms the actual device ABI. If Android refuses, the signature differs or the package is not clearly verified, stop and ask for the correct installer. Do not turn off device protection, force a downgrade, or uninstall an existing app and risk losing records.

## First use

1. Open AI Call Notes. You do not need an account or cloud backup to use the local library.
2. To add an existing recording, tap Import audio or use the app's share option. Only import a recording or transcript you are authorized to use. Imported consent stays unknown unless documented separately.
3. To record a conversation, tap Record with consent. Make sure everyone has been informed and all required participants consented. It records this phone's microphone only and shows a visible recording indicator. It does not capture the audio of phone calls or WhatsApp, Discord, Teams or Zoom.
4. If Android requests microphone permission, grant it only if you want to record. The permission result is not consent. Return to the Library and tap Record with consent again, checking the confirmations again to begin. If you cancel, deny permission, rotate, background or recreate the app, a fresh confirmation is needed. This is the intended reviewed source behavior and must be verified on the release.
5. Tap Stop recording when finished or if consent is withdrawn. Select the saved item in Library, play it, add a title or notes, and export a copy only if you intend to share or store it elsewhere. Exported copies are unencrypted; local deletion does not delete cloud backups.
6. Sources explains what the app supports. Settings controls optional notices, language, local retention and supported optional backup. Mandatory recording indicators are not optional. Cellular detection is optional, does not record calls, and should stay off unless you specifically want it. Cloud backup is not necessary for the local library and remains unverified until the release owner tests it.

## Add speech to text later

Local transcription requires a compatible and independently verified Whisper model set. The actual files the app asks for are encoder.onnx, decoder.onnx and tokens.txt. The release owner must provide three matched files from one trusted model release, exact publisher provenance and SHA256 checksums before installation. No verified specific model artifact or expected digest for these three files is established in this review. Do not download an arbitrary file, rename mismatched files or rely on a social link.
After the release owner supplies the verified set, use Settings, Speech to text on this phone, and import each matching file with its corresponding button. The app checks stored file integrity against hashes computed when importing, which is not independent verification of upstream origin or recognition quality. Verify that the expected model set and language are suitable before transcribing. If no verified set is available, recording, import and editing can still be used when actual app acceptance passes, but transcription stays pending. Google Drive setup and actual local speech accuracy are separate acceptance gates.

## Release owner checklist

Candidate base b92232e5346e0e43242f660ac310f825095d3f0c tree14feb8676dd0fc125928c3d0a880249534a36294. Android package com.purpleindustries.aicallnotes unchanged, versionName2.2.1 versionCode2, minSdk31 target36, existing ABI split and signing configuration unchanged. Prior older APK 2.2.0 code1 reported by Miku worker, not reverified here. Require exact reviewed build source, fresh consent lifecycle tests, correct SDK and AAR independently verified by assigned worker, release signing identity continuity and approved artifact verification. User data preservation and rollback remain required. No build, signing, native send or distribution in this source lane.

Qwen 4 35B: confirm five exact preimages match the published consent candidate. Apply only version identity pair and documentation changes. Verify package, SDK, ABI, signing and permission sources unchanged. Run ordinary source regression and new consent tests in the verified build environment, then disposable emulator acceptance. Never report 2.2.1 installed from source version alone. Attach actual package digest, version code, signer public fingerprint, ABI and verification receipt only via approved operations. Index this guide and newly integrated source files through the existing authorized index builder; TABLE_OF_CONTENTS.md is generated, not manually edited. The generator is not established in this lane, so generated index refresh remains pending.

Map: source version identity > verified signed build > approved install > local library > informed consent > optional microphone permission > fresh consent > visible recording > verified model source for optional transcription. No new capability or security configuration.

Independent Orion review verified all five preimage blob identities and confirmed exact reversal of the two version fields restores the complete previous Gradle configuration. No build or install acceptance is asserted.
