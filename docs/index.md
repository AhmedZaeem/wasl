# Wasl

<div class="lead" markdown>
<div markdown>

Wasl is a Kotlin library that adds an AI chat to an Android app. Each user answers with their own AI account, which they keep in the [TensorPass](https://tensorpass.app) app. Your app needs no API key and no server, and you pay nothing per answer.

```kotlin
val wasl = rememberWasl {
    instructions = "You help people plan trips. Keep answers short."
}
WaslScreen(wasl, title = "Trip helper")
```

These lines give you a chat screen with a connect button, streamed answers, Markdown, retry and stop, in English and Arabic.

[Get started](quickstart.md) [Installation](installation.md)

</div>
<figure>
<img src="images/expenses-card.png" width="270" alt="A card titled Add expense, with a name, an amount, a category and the buttons Approve and Decline">
<figcaption>The AI asked to add an expense. Nothing is saved until the user approves.</figcaption>
</figure>
</div>

Wasl is built on TensorPass's web SDK, [`@tensorpass/aiconnect`](https://www.npmjs.com/package/@tensorpass/aiconnect). It is an independent project. TensorPass does not make or endorse it.

## Start here

| If you want to | Read |
| --- | --- |
| Add Wasl to a project | [Installation](installation.md) |
| See a chat on your phone | [Quickstart](quickstart.md) |
| Build an app where the AI changes data | [Tutorial: an expense list](tutorial.md) |
| Look up a class or a parameter | [Reference](reference/index.md) |
| Fix something that does not work | [Troubleshooting](troubleshooting.md) |

## What is in the library

**Screens.** [`WaslScreen`](reference/ui.md#waslscreen) is a full screen with a top bar. [`WaslChat`](reference/ui.md#waslchat) is the chat alone, for a place inside your own screen. Both use your Material theme.

**Tools.** A [tool](guides/tools.md) is a Kotlin function that the model can call. You describe its parameters once. Wasl writes the JSON schema, checks the arguments and passes them to you with their types.

**Approvals.** A tool that changes something runs only after the user approves it on a [card](guides/approvals.md) drawn by your app. A model or a web page cannot approve for them.

**Demo mode.** You can [script the answers](guides/demo-and-testing.md) to design screens, take screenshots and run tests with no account and no network.

## How an answer travels

```mermaid
sequenceDiagram
    participant App as Your app
    participant Page as Wasl page in TensorPass
    participant AI as User's AI provider
    App->>Page: question, instructions and tools
    Page->>AI: request with the user's account
    AI-->>Page: a tool call
    Page-->>App: may I run this tool?
    App->>App: approval card, then your Kotlin code
    App-->>Page: result
    Page->>AI: result
    AI-->>App: answer, piece by piece
```

The app serves a small page from the phone itself and opens it in the browser inside TensorPass. The page holds the connection to the wallet. Your tools, your data and the approval stay in the app. [How Wasl works](how-it-works.md) has the details.

## Requirements

| | |
| --- | --- |
| Android | 10 or newer (API 29) |
| Kotlin | 2.2 or newer |
| Compose | Material 3 |
| On the user's phone | TensorPass from Google Play, with one AI account connected |

Version 0.1.0 is the first version. Its API can still change. [What has been tested](TESTED.md) lists the devices and versions.
