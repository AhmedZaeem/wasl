# Chat screens

This guide shows how to place a chat, change its look and replace its parts.

## Show a full screen

`WaslScreen` has a top bar with a menu. The menu starts a new chat and disconnects the account.

```kotlin
@Composable
fun FullScreenChat(onBack: () -> Unit) {
    val wasl = rememberWasl { instructions = "You help people plan trips." }
    WaslScreen(
        wasl,
        title = "Trip helper",
        greeting = "Where would you like to go?",
        suggestions = listOf("Three days in Amman", "A weekend by the sea"),
        onBack = onBack,
    )
}
```

The greeting shows while the chat is empty. The suggestions join it once an account is connected, and a tap sends one. With `onBack`, the bar gets a back arrow.

## Put the chat inside your own screen

`WaslChat` draws the messages, the connect card, the message field and the approval card. It fills the height you give it.

```kotlin
@Composable
fun ChatInsideAScreen() {
    val wasl = rememberWasl { instructions = "You help people plan trips." }
    Column(Modifier.safeDrawingPadding().imePadding()) {
        Text("My trip", style = MaterialTheme.typography.headlineSmall)
        WaslChat(wasl, Modifier.weight(1f))
    }
}
```

!!! note
    `WaslChat` needs a limited height. Give it `weight(1f)`, `height(...)` or a parent that fills the screen. Inside a parent that scrolls vertically, set a fixed height. Unlike `WaslScreen`, it does not add space for the keyboard, so `imePadding()` is yours to add.

## Keep the chat when the screen goes away

`rememberWasl` stores the chat with the activity. It survives rotation and moving between the screens of that activity. Two calls with the same `key` return the same chat, so give each chat its own:

```kotlin
val trips = rememberWasl(key = "trips") { instructions = "You plan trips." }
val recipes = rememberWasl(key = "recipes") { instructions = "You suggest recipes." }
```

Each one has its own connection, and the user approves each one in TensorPass. If two screens need the same account, share one `Wasl`.

The block runs once for each key. Do not capture an activity or a view in it, because the chat outlives them. For values that change, see [Change the instructions with each question](#change-the-instructions-with-each-question).

To share a chat between screens or to use it with your own data, create it in a `ViewModel`:

```kotlin
class TripViewModel(app: Application) : AndroidViewModel(app) {
    val wasl = Wasl.wallet(app) {
        instructions = "You help people plan trips."
    }

    init {
        addCloseable(wasl)
    }
}
```

## Change the instructions with each question

Pass a block, and Wasl calls it before each question:

```kotlin
val wasl = rememberWasl {
    instructions { "You help people plan trips. Today is ${LocalDate.now()}." }
}
```

The block can suspend, so it can read a database.

## Save the chat

Without `saveAs`, a chat is gone when the app closes. With it, Wasl keeps the chat in a file:

```kotlin
val wasl = rememberWasl(saveAs = "trips") {
    instructions = "You help people plan trips."
    keptQuestions = 100
    sentQuestions = 20
}
```

- `keptQuestions` is how many questions stay in the file, with their answers. The default is 50.
- `sentQuestions` is how many of them go to the model with a new question. The default is 10. More of them give the model more to go on, and use more of the user's account.

The file is `wasl/trips.json` in the app's [no-backup folder](https://developer.android.com/reference/android/content/Context#getNoBackupFilesDir()). It is not encrypted. To keep chats in your own database, implement [`ChatStore`](../reference/wasl.md#chatstore) and set `store` in the block.

`wasl.clear()` empties the chat and deletes the file.

## Let answers link to websites

An instruction hidden in some text could make a model write a link that carries the user's data away. The TensorPass SDK therefore stops an answer that contains an unexpected address, and the chat shows the error `guard_stopped`.

An answer may contain:

- Links to the hosts that you list, with their subdomains. Set `allowedLinkHosts = listOf("example.com")` in the block. Write the host only, with no `https://` and no path.
- Links and email addresses that a tool returned. The address must be a whole field of an object or a list, not a part of a longer text.
- Email addresses that the user typed.

If your app answers questions about your website, list its host.

## Match your brand

The screens use the colors, type and shapes of the `MaterialTheme` around them.

```kotlin
@Composable
fun BrandedChat(wasl: Wasl) {
    MaterialTheme(lightColorScheme(primary = Color(0xFF006A60), secondaryContainer = Color(0xFFCCE8E3))) {
        WaslChat(wasl)
    }
}
```

| Part | Theme value |
| --- | --- |
| The user's messages | `primaryContainer`, `shapes.large` |
| Answers | `onSurface`, `typography.bodyLarge` |
| Code in answers | `surfaceContainerLowest`, `shapes.medium` |
| Connect card | `secondaryContainer`, `shapes.large` |
| Approve button | `primary` |
| Hold to approve | `errorContainer`, `error` |

## Change the words

Wasl has its texts in English and Arabic, and follows the language of the app. To change one, define a string with the same name in your app:

```xml title="res/values/strings.xml"
<string name="wasl_connect">Connect your AI</string>
<string name="wasl_approve">Yes, do it</string>
```

Do the same in `values-ar`, or in the folder of a language that Wasl does not have. All names are in `wasl-android/src/main/res/values/strings.xml`.

## Replace a part

Each part of `WaslChat` is a parameter. This chat draws one tool its own way, and has other words in the message field:

```kotlin
@Composable
fun ChatWithOwnParts(wasl: Wasl) {
    WaslChat(
        wasl,
        toolContent = { call, result ->
            if (call.name == "find_hotels" && result is ToolResult.Ok) {
                Card { Text(result.json) }
            } else {
                WaslToolLine(wasl.titleOf(call), result)
            }
        },
        composer = { WaslMessageField(wasl, placeholder = "Where to?") },
    )
}
```

| Parameter | What it draws | Default |
| --- | --- | --- |
| `assistantContent` | One answer | `MarkdownText` |
| `toolContent` | One tool call and its result | `WaslToolLine` |
| `connectContent` | What shows while no account is connected | `WaslConnectCard` |
| `composer` | The field under the messages | `WaslMessageField` |

`MarkdownText` draws headings, lists, bold text, inline code and code blocks. It shows tables, images and links as they were written.

## Draw everything yourself

`wasl.chat` and `wasl.connection` are `StateFlow`s, so you can write a chat with no Wasl screen at all:

```kotlin
@Composable
fun OwnChat(wasl: Wasl) {
    val chat by wasl.chat.collectAsStateWithLifecycle()
    Column {
        LazyColumn(Modifier.weight(1f)) {
            items(chat.items) { item ->
                when (item) {
                    is ChatItem.User -> Text("You: ${item.text}")
                    is ChatItem.Assistant -> Text(item.text)
                    is ChatItem.Tool -> Text(wasl.titleOf(item.call))
                }
            }
        }
        chat.failure?.let { Text(stringResource(WaslStrings.failure(it.code))) }
        ConnectButton(wasl)
        WaslMessageField(wasl)
    }
    ApprovalSheet(chat.card, wasl::answerCard)
}
```

Keep `ApprovalSheet`, or no tool that writes can ever run. `ConnectButton` is in [Connection](connection.md#build-your-own-connect-button).

If you create the `Wasl` in a `ViewModel` and use neither `rememberWasl` nor `WaslChat`, also call `wasl.attach(this)` in the activity's `onCreate`. Wasl uses the activity to open TensorPass.
