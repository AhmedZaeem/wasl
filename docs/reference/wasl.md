# Wasl and its settings

## rememberWasl

```kotlin title="Signature"
@Composable
fun rememberWasl(
    key: String = "main",
    saveAs: String? = null,
    configure: WaslBuilder.() -> Unit,
): Wasl
```

Creates a `Wasl` that answers through the user's wallet, and keeps it until the activity finishes. In a `@Preview` it returns an empty demo.

| Parameter | |
| --- | --- |
| `key` | Names the chat. The same key in the same activity gives the same `Wasl` |
| `saveAs` | The name of the file that keeps the chat. `null` keeps it in memory only. Letters, digits, `_` and `-`, up to 64 |
| `configure` | The [settings](#waslbuilder). Runs once for each key |

Package `wasl.android`. Throws `IllegalStateException` outside a `ComponentActivity`.

## Wasl.wallet

```kotlin title="Signature"
fun Wasl.Companion.wallet(
    context: Context,
    saveAs: String? = null,
    configure: WaslBuilder.() -> Unit,
): Wasl
```

The same outside Compose, for a `ViewModel`. Keeps only the application context. Call `close()` when you are done, or pass the object to `addCloseable`.

Package `wasl.android`, so import both `wasl.core.Wasl` and `wasl.android.wallet`.

## Wasl.demo

```kotlin title="Signature"
fun Wasl.Companion.demo(
    scope: CoroutineScope,
    script: DemoScript,
    configure: WaslBuilder.() -> Unit = {},
): Wasl
```

A `Wasl` that plays a script and is always connected. See [Demo mode and tests](../guides/demo-and-testing.md).

`demoScript { }` builds the script from `answer(text)` and `answer { }`. An `answer` block has `say(text)`, `wait(duration)`, `call(tool, args, ifDeclined)` and `args { }`, which builds a `JsonObject`.

## Wasl

One chat, its connection and its tools. Call it from the main thread.

| Property | Type | |
| --- | --- | --- |
| `connection` | `StateFlow<WaslConnection>` | [The state of the connection](#waslconnection) |
| `chat` | `StateFlow<ChatUi>` | [What the chat shows](#chatui) |
| `controller` | `ChatController` | For [`ChatPane`](ui.md#chatpane) |
| `link` | `WaslLink` | [The way it connects](engines.md#wasllink) |

| Function | |
| --- | --- |
| `connect()` | Opens TensorPass, or shows it again. Does nothing if TensorPass is missing |
| `disconnect()` | Stops the answer and disconnects the account |
| `refresh()` | Checks again whether TensorPass is installed. The ready screens do it when the app comes back |
| `send(text)` | Asks a question in the chat. Ignored if the text is blank or an answer is running |
| `retry()` | Asks the last question again, in place of the failed answer |
| `stop()` | Stops the answer and declines an open card |
| `clear()` | Starts an empty chat, also in the saved file |
| `answerCard(card, approved)` | Answers the open card. A second answer to the same card is ignored |
| `titleOf(call)` | The title of the tool behind a call, for display |
| `suspend ask(prompt, instructions = "")` | Asks once, outside the chat and without tools, and returns the answer. Throws `WaslException` |
| `close()` | Ends everything. The object cannot be used again |

`Wasl.attach(activity)`, in `wasl.android`, gives Wasl the activity that it opens TensorPass from. `rememberWasl` and `WaslChat` call it for you. Calling it again does no harm.

## WaslBuilder

The receiver of the `configure` block.

| Setting | Default | |
| --- | --- | --- |
| `instructions: String` | Empty | What the model should know and how it should behave |
| `instructions { }` | | The same, written anew before each question. Wins over the property |
| `sentQuestions: Int` | 10 | How many earlier questions go to the model, with their answers. 0 or more |
| `keptQuestions: Int` | 50 | How many questions a saved chat keeps. 1 or more |
| `approvalTimeout: Duration` | 10 minutes | How long a card waits before it counts as declined |
| `allowedLinkHosts: List<String>` | Empty | Hosts that an answer may link to, such as `"example.com"`. See [Links in answers](../guides/chat.md#let-answers-link-to-websites) |
| `store: ChatStore?` | The file named in `saveAs` | Where the chat is kept |
| `onStoreError: (Exception) -> Unit` | Does nothing | Called when `store` throws. The chat goes on |
| `receipts: ReceiptStore` | In memory | [Remembers finished calls](../guides/approvals.md#tools-that-finished-are-not-run-twice) |

| Function | |
| --- | --- |
| `tool(name, description) { }` | Writes a tool and registers it |
| `tools(vararg tools)` | Registers tools that you already have |
| `tools { }` | Registers a block that returns a list. Called for each question and each call |

You can call each of them more than once. Two tools with one name throw `IllegalArgumentException`.

## WaslConnection

| State | |
| --- | --- |
| `Off` | Not connected |
| `Unavailable` | TensorPass is not installed |
| `Connecting` | Waiting for the page or for the user |
| `Connected(provider, model)` | Ready. `model` is `null` when the wallet does not tell it |
| `Failed(code)` | See [Error codes](../errors.md#connection) |

## ChatUi

| Property | Type | |
| --- | --- | --- |
| `items` | `List<ChatItem>` | What to draw, oldest first |
| `transcript` | `List<ChatMessage>` | Finished questions and answers, as the model sees them |
| `isAnswering` | `Boolean` | True from a question until its answer ends |
| `card` | `OpenCard?` | The card that waits for the user |
| `failure` | `ChatFailure?` | The `code` and `message` of the last answer, if it failed |

`ChatItem` is `User(text)`, `Assistant(text)` or `Tool(call, result)`. A tool's `result` is `null` while it runs. After a restart, a saved chat shows its texts and not its tool calls.

## ChatStore

```kotlin title="Signature"
interface ChatStore {
    suspend fun load(): List<ChatMessage>
    suspend fun save(messages: List<ChatMessage>)
}
```

Wasl calls `load` once, before the first question, and `save` after each finished answer. After `clear()`, `save` gets an empty list. `ChatMessage` is `@Serializable`.

`FileChatStore(file)` keeps one chat in a JSON file. It replaces the file in one step, so a crash leaves the old or the new version. A file that it cannot read is renamed to end in `.broken`.

## WaslException

Thrown by `ask`. Has a `code` from [Error codes](../errors.md#answers).
