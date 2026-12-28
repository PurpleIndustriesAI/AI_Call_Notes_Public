# Privacy, AI Call Notes

## Storage
* All call data stays local first. The default sync mode is local only.
* If the user turns on sync, it is encrypted end to end with keys from the
  user vault. The repository and the app never contain real keys.
* Original audio bytes are stored as they are and never replaced by
  processed output.

## Consent and visible recording

* Android records only its own microphone after the user confirms that all participants are informed and required consent is obtained. A visible recording indicator remains active. It does not capture another app's call audio.
* An imported recording has unresolved consent unless separately documented. Import does not prove direct recording or consent.
* Optional result notifications or extra notices are different from consent and mandatory recording indications. Turning off optional notices does not grant permission to record without informed consent. Provider announcements are never suppressed.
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