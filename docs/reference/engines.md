# Engines reference

You need this page only to answer in [another way than the wallet](../guides/engines.md).

## The Wasl constructor

```kotlin title="Signature"
class Wasl(
    scope: CoroutineScope,
    configure: WaslBuilder.() -> Unit,
    link: (WaslSetup) -> WaslLink,
)
```

`WaslSetup` has the `tools: ToolHost` and the `allowedLinkHosts` that your engine needs. `scope` should run on the main thread.

## WaslLink

| Member | |
| --- | --- |
| `engine: AiEngine` | Gets the answers |
| `isAvailable: Boolean` | Whether `connect()` can work now. `true` by default |
| `isAlwaysOn: Boolean` | Whether there is nothing to connect. `false` by default |
| `open()` | Called by `connect()` |
| `showApp()` | Called when the engine becomes ready, to bring the app back to the front |
| `close()` | Called by `Wasl.close()` |

Implement `ActivityLink`, in `wasl.android`, if you also need the activity. Its `attach(activity)` can be called several times with the same one.

## AiEngine

| Member | |
| --- | --- |
| `state: StateFlow<EngineState>` | `Loading`, `NeedsAccount(failure, keyPage)`, `SigningIn(account)`, `Ready(providerName, model)` or `Broken(message)`, where `message` is an error code |
| `ask(request): Flow<TurnEvent>` | Answers one question. Cancelling the collection stops the answer |
| `signIn(account)`, `cancelSignIn()`, `signOut()` | For engines with accounts |

`TurnRequest` has the `turnId`, the `system` instructions, the `history` and the `userText`.

The events are `Text(delta)`, `ToolStarted(call)`, `ToolFinished(call, result)`, and one of `Done(added)` or `Failed(code, message)` at the end.

## ToolHost

Runs tools and enforces the approvals.

| Function | |
| --- | --- |
| `specs()` | The tools to offer to the model |
| `suspend callWithCard(call)` | Asks if the tool needs it, runs it and returns the result |
| `suspend authorize(call)` | Only asks. `true` if the call may go on |
| `suspend call(call)` | Only runs. A `WRITE` without an approval returns `not_approved` |
| `revoke(turnId)` | Drops unused approvals of an answer that ended |

## ChatController

Turns engine events into a `ChatUi`. `Wasl` has one. Create your own to use an engine without `Wasl`.

| Function | |
| --- | --- |
| `send(request)`, `retry(request)` | Start an answer |
| `stop()` | Stops it |
| `replace(history)` | Stops the answer and shows other messages |
| `answerCard(card, approved)` | Answers the open card |

## BrowserTabEngine

The engine behind `Wasl.wallet`. `BrowserTabEngine.local(context, config, tools)` serves the page from the app. The constructor with a `SheetConfig` opens a page on your own domain.

`EngineConfig(model, siteKey, linkHosts)` configures the page. The wallet ignores `model`.

## KeystoreSealedStore

Encrypts rows of your own database with a key in the Android Keystore. It is separate from the chat, and Wasl does not use it by itself. `seal(context, bytes)` returns the encrypted bytes. `open(context, bytes)` returns `null` if they were changed or moved to another row.
