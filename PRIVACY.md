# Privacy, AI Call Notes

## Storage
* All call data stays local first. The default sync mode is local only.
* If the user turns on sync, it is encrypted end to end with keys from the
  user vault. The repository and the app never contain real keys.
* Original audio bytes are stored as they are and never replaced by
  processed output.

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