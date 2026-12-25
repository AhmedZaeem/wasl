# How Wasl works

You can use Wasl without this page. It explains what happens on the phone, which helps when you review the security or look for a bug.

## Why there is a page

TensorPass gives websites access to the user's AI account through its web SDK. It has no SDK for Android apps. Wasl therefore runs the web SDK in a page and keeps everything else in Kotlin.

The page comes from your app. When the user connects, Wasl starts a small server on `127.0.0.1`, an address that only the phone itself can reach, and opens it with TensorPass's own browser. No website takes part.

## The two sides

| In your app, in Kotlin | In the page, in TypeScript |
| --- | --- |
| Instructions, history, tools and data | The TensorPass SDK |
| The approval card | The connection to the wallet |
| The chat screen | The loop that passes tool calls and results to the model |

They exchange JSON messages over a WebSocket. Each side proves that it knows a secret token before the other listens, so another app on the phone cannot join.

## One question, step by step

1. `wasl.send(text)` builds a request with the instructions, the last questions and the current tools.
2. The page passes it to the wallet, which calls the AI provider with the user's account.
3. The answer comes back in pieces. `wasl.chat` updates with each one.
4. If the model calls a tool, the page first asks for permission. For a `WRITE`, the app opens the card.
5. An approval creates a one-time permission for that call and those arguments. The page asks for the tool to run, and the app uses the permission up.
6. The result goes back to the model, which goes on with its answer.

## Threads and lifecycle

- Call `Wasl` from the main thread. Your tools run there too, so move slow work to another dispatcher with `withContext`, as in any suspend function.
- `rememberWasl` ends the connection when its activity finishes, not when it rotates.
- `close()` stops the answer, the server and the page's connection. A closed `Wasl` cannot be used again.
- If Android ends your app in the background, the connection is gone. A chat with `saveAs` comes back and the user connects again.

## What leaves the phone

Each question sends the AI provider of the user's account your instructions, the last questions and answers, the results of tools in them, and the descriptions of your tools. Say so in your privacy policy.

Wasl itself collects nothing.

## Reading further

- [Security](SECURITY.md) has the threat model, the test behind each defence, and the known limits.
- [Decisions](DECISIONS.md) records why things are the way they are.
- [What has been tested](TESTED.md) and [phone checks](SPIKE.md) list the results, failures included.
