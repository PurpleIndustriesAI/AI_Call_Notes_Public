# AI Call Notes

AI Call Notes records conversations and keeps call notes on your own device. It is made primarily for use in Las Vegas, Nevada. You decide which notifications and indicators the app shows. Setup is one tap: **Get speech to text**. ChatGPT can write the notes if you connect it.

[Download Android 2.3.0, test release](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/releases/tag/v2.3.0) · [Android 2.2.1](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/releases/tag/v2.2.1) · [Simple setup](docs/Simple_Setup.md) · [Android guide](android/README.md) · [Las Vegas recording rules](docs/Las_Vegas_Use.md) · [Offline rules page](docs/Las_Vegas_Use.html) · [Install](INSTALL.md) · [Privacy](PRIVACY.md) · [Change log](CHANGELOG.md)

The setup, the ChatGPT connection and the controls below are in version 2.3.0. It is a test release from the `dev` branch and was not tested on a physical phone yet. The 2.2.1 installer can turn off result notifications only.

## Recording in Las Vegas

| Conversation | Consent needed in Nevada |
| --- | --- |
| In person | At least one person in the conversation |
| Phone call | Everybody on the call |

Your notification choices do not change these rules. Read [Las Vegas use](docs/Las_Vegas_Use.md) for the statutes and their limits.

## Your controls

| Control | Where | Default |
| --- | --- | --- |
| Result notifications | Android, Settings | On |
| Detailed recording notification with a timer | Android, Settings | On |
| All notifications of the app | Android, Settings, **Turn off all notifications in Android** | Your choice in Android |
| Transcripts by themselves, on the phone | Android, Settings | On |
| Notes by ChatGPT | Android, Settings | Not connected |
| Recording indicator preference | Desktop, `settings` command | On |
| Consent notice, beep tone, visible prompt and message to participants | Desktop, `settings` command | Off |

Recording also works when all notifications are off. Two things are outside the control of the app: the microphone dot that Android shows while any app records, and the announcements that Zoom, Teams and other providers make.

## Android

The app records the microphone of the phone after you confirm consent. In person is the default and needs only your own consent. For a phone call on speaker, you confirm that everybody on the call agreed. It also imports audio and text that you may use. It cannot record the sound of phone calls or of other call apps. It needs Android 12 or newer on an ARM64 phone.

| Step | What happens | Where |
| --- | --- | --- |
| Transcript | Written by itself after a recording, once speech to text is set up | On the phone |
| Notes by ChatGPT | A title, a summary and a to do list with your own Plus or Pro plan. Only the text is sent | At OpenAI, only if you connect it |
| Send to Claude | Opens your own Claude app with the transcript. Anthropic does not allow a Claude sign in inside other apps | In your Claude app |

## Desktop reference implementation

The desktop part is a command line reference for the archive. It does not record.

| Part | Status |
| --- | --- |
| Import with a SHA256 hash, queue, report and notice settings | Works from the command line |
| Search, export, categories, action items and encryption | Library code with tests, no command yet |
| Speech to text | Not implemented. `process` clears the queue and makes no transcript |
| Caller notices | The app stores your choices. It does not play or send notices |

Use Python 3.10 or newer on Windows, macOS or Linux.

    python -m pip install .
    python -m aicallnotes.app report
    python -m aicallnotes.app import call.mp3 --source phone_android --direction incoming --consent granted
    python -m aicallnotes.app settings
    python -m aicallnotes.app settings --set recording_indicator=off --set beep_tone=off

Run the tests:

    python -m unittest discover -s tests

## Organization

[Source and documentation index](TABLE_OF_CONTENTS.md) · [Offline index](TABLE_OF_CONTENTS.html) · [Mind map](Mind_Map.canvas) · [Who changed what](docs/Who_Changed_What.md)

Releases are on `main`. New work goes to `dev` first.

## Feedback

Use the [issue forms](https://github.com/PurpleIndustriesAI/AI_Call_Notes_Public/issues/new/choose). Write fictional examples. Do not include recordings, transcripts or account details.
