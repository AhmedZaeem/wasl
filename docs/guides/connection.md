# Connection

A user connects your app to the account they keep in TensorPass. The ready screens handle all of it. Read this guide to build your own button, or to know what the user goes through.

## The states

`wasl.connection` is a `StateFlow<WaslConnection>`:

| State | Meaning | What to offer |
| --- | --- | --- |
| `Off` | Not connected | `wasl.connect()` |
| `Unavailable` | TensorPass is not on this phone | `WalletApp.STORE_PAGE`, its Google Play page |
| `Connecting` | TensorPass is open, or the user has not approved yet | `wasl.connect()` shows TensorPass again |
| `Connected` | Ready for questions. Has the `provider`, and the `model` if the wallet tells it | `wasl.disconnect()` |
| `Failed` | Something ended the connection. Has a `code` | `wasl.connect()` |

## Build your own connect button

```kotlin
@Composable
fun ConnectButton(wasl: Wasl) {
    val connection by wasl.connection.collectAsStateWithLifecycle()
    when (val now = connection) {
        WaslConnection.Off -> Button(wasl::connect) { Text("Connect") }
        WaslConnection.Unavailable -> Text("Install TensorPass first")
        WaslConnection.Connecting -> TextButton(wasl::connect) { Text("Open TensorPass") }
        is WaslConnection.Connected -> TextButton(wasl::disconnect) { Text("Disconnect ${now.provider}") }
        is WaslConnection.Failed -> Column {
            Text(stringResource(WaslStrings.failure(now.code)))
            Button(wasl::connect) { Text("Connect again") }
        }
    }
}
```

`WaslStrings.failure` turns a code into a sentence for the user. [Error codes](../errors.md) lists them.

Call `connect()` from a tap. It covers your app with TensorPass, so a user who did not ask for it will be surprised.

## What the user goes through

1. They tap **Connect TensorPass**. TensorPass opens a page that your app serves.
2. TensorPass asks them to approve the connection. The address it shows starts with `127.0.0.1`, which is the phone itself.
3. Your app comes back to the front.

Some phones freeze an app a few seconds after another one covers it. If the user takes longer to approve, they go back by themselves or with the page's **Back to the app** button. The connection then finishes in a moment.

With TensorPass 0.2.5, each new start of your app needs a new approval. Plan your screens for that: let the app be useful before the user connects, and do not connect on launch.

During a long answer, or after some minutes away, TensorPass can show for about a second. Android pauses pages that nobody sees, and Wasl has to show the page to wake it.

## Ask without a chat

`wasl.ask` sends one question and returns the whole answer. It has no tools and does not touch the chat.

```kotlin
scope.launch {
    summary = try {
        wasl.ask("Summarize this note in one line:\n$note")
    } catch (error: WaslException) {
        "No summary: ${error.code}"
    }
}
```

The second parameter takes instructions for this question only. If another answer is running, `ask` throws the code `busy`. Do not call it from inside a tool, because the chat's own answer is still running then.

## Who pays, and who picks the model

The user's own account answers, and its limits apply. The user picks the account and the model in TensorPass, so test your instructions and tools with more than one model.
