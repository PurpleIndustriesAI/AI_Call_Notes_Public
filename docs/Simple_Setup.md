# Simple setup

After you install the app, one tap makes it ready. ChatGPT is optional and needs one sign in.

Checked 28 December 2026 with version 2.3.0, a test release. It was not tested on a physical phone yet.

## Set up once

1. Open AI Call Notes and tap **Get speech to text**. It downloads 160 MB once. You can leave the app while it loads.
2. Optional: open **Settings**, tap **Continue with ChatGPT** and sign in on the page of OpenAI. You need a ChatGPT Plus or Pro plan. The app never sees your password.

No key, no file and no account with Purple Industries is needed.

## Record

1. Tap **Record with consent**. For an in person conversation, confirm that you are in it and agree. For a phone call on speaker, confirm that everybody on the call agreed.
2. The first time, Android asks for the microphone. Allow it, then tap **Record with consent** again.
3. Tap **Stop recording**. The transcript then appears by itself. With ChatGPT connected, a title, a summary and a to do list follow.

## What each part does

| Part | Where it works | What leaves the phone | How you turn it off |
| --- | --- | --- | --- |
| Speech to text | On the phone | Nothing | Settings, **Write transcripts automatically** |
| Notes by ChatGPT | At OpenAI, with your own plan | The text of the transcript, never the sound | Settings, **Write notes automatically** or **Disconnect ChatGPT** |
| Send to Claude | In your own Claude app | The transcript that you send | Do not tap it |

ChatGPT gets only transcripts that are made after you connect it. For an older one, open it and tap **Write notes with ChatGPT**.

## Why Claude works in a different way

Anthropic does not allow other apps to offer a Claude sign in or to use a Claude plan for their users. So the app opens your own Claude app with the transcript and a request for notes. You tap send there, and you can paste the answer into **Notes**.

OpenAI offers its sign in for free open source apps like this one. A paid or hosted version of this app needs the approval of OpenAI first.

## If something does not work

| What you see | What to do |
| --- | --- |
| Waiting for the internet | Connect to Wi-Fi. The download goes on by itself. |
| ChatGPT was not connected | Tap **Continue with ChatGPT** again and allow the use of your plan. |
| The limit of your ChatGPT plan is reached | Tap **Manage usage** in Settings. |
| The sign in page stays open | Go back to AI Call Notes. The connection is finished there. |

## Sources

* [OpenAI, ChatGPT plan use in open source apps](https://developers.openai.com/siwc/token-sharing-open-source)
* [Anthropic, rules for Claude sign in](https://code.claude.com/docs/en/legal-and-compliance)
* [The speech model](https://huggingface.co/csukuangfj/sherpa-onnx-whisper-base)
