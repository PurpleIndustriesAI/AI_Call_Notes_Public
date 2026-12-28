# Privacy, AI Call Notes

## Storage
* All call data stays on the device until you connect ChatGPT, turn on a
  backup or share something. The default sync mode is local only.
* If the user turns on sync, it is encrypted end to end with keys from the
  user vault. The repository and the app never contain real keys.
* Original audio bytes are stored as they are and never replaced by
  processed output.

## Speech to text and AI notes on Android

* Speech to text runs on the phone. Its one time download comes from Hugging Face, which sees the internet address of the phone. No recording is sent.
* ChatGPT is off until you connect it. After that, the text of each new transcript goes to OpenAI by itself, with your own ChatGPT plan. The sound is not sent. The app asks OpenAI not to store the answer. The rules of your ChatGPT account and of OpenAI also apply.
* You can turn the automatic notes off or disconnect ChatGPT in Settings. Disconnecting removes the sign in from the phone and ends it at OpenAI.
* The app never sees your ChatGPT password. It keeps the sign in encrypted with a key that stays in the phone, outside Android backups.
* **Send to Claude** passes one transcript to your own Claude app, only when you tap it.
* A transcript can hold the words of other people. Send it only if you may share it.

## Consent and your notifications

* Android records only its own microphone after the user confirms consent. In person is the default and needs only the consent of the user, who must be in the conversation. A phone call on speaker needs the consent of everybody on it. The app stores the choice with the recording. You choose a detailed or a quiet recording notification, and you can turn off all notifications in Android. Android shows its own microphone dot. The app does not capture another app's call audio.
* An imported recording has unresolved consent unless separately documented. Import does not prove direct recording or consent.
* Notifications are different from consent. Turning them off does not give permission to record. The app does not suppress provider announcements.
* In Nevada, a phone call needs the consent of everybody on it. See [Las Vegas use](docs/Las_Vegas_Use.md).
* Stop recording if consent changes or is withdrawn. Follow the ordinary participant notice requirements that apply to the situation.

## Data rules
* No personal data, no credentials, no tokens in the repository or in logs.
* Example values in code and docs are placeholders only.
* Transcript text is untrusted data. The app never runs code or follows
  instructions found inside a transcript.
* The app performs no operating system security bypass of any kind.

## Logs
* Logs carry state names, counts and timings only. They never carry call
  content, participant names, phone numbers or credentials.