# Screens reference

Everything here is in `wasl.android`. The screens take their look from `MaterialTheme`.

## WaslScreen

```kotlin title="Signature"
@Composable
fun WaslScreen(
    wasl: Wasl,
    title: String,
    modifier: Modifier = Modifier,
    greeting: String? = null,
    suggestions: List<String> = emptyList(),
    onBack: (() -> Unit)? = null,
    content: @Composable (Modifier) -> Unit = { WaslChat(wasl, it, greeting, suggestions) },
)
```

A full screen with a top bar and a menu. It leaves room for the system bars and the keyboard.

`content` replaces the chat under the bar. Apply the `Modifier` that it gets, and pass the greeting and the suggestions to your own `WaslChat`.

## WaslChat

```kotlin title="Signature"
@Composable
fun WaslChat(
    wasl: Wasl,
    modifier: Modifier = Modifier,
    greeting: String? = null,
    suggestions: List<String> = emptyList(),
    assistantContent: @Composable (String) -> Unit = { MarkdownText(it) },
    toolContent: @Composable (ToolCall, ToolResult?) -> Unit = { call, result ->
        WaslToolLine(wasl.titleOf(call), result)
    },
    connectContent: @Composable (WaslConnection) -> Unit = { WaslConnectCard(it, wasl::connect) },
    composer: @Composable () -> Unit = { WaslMessageField(wasl) },
)
```

The messages, the connect card, the message field and the approval card. Needs a limited height. `connectContent` is not drawn while an account is connected.

## WaslMessageField

```kotlin title="Signature"
@Composable
fun WaslMessageField(
    wasl: Wasl,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.wasl_message),
)
```

A text field with a Send button. The button works while an account is connected and no answer is running. The text survives a rotation.

## WaslConnectCard

```kotlin title="Signature"
@Composable
fun WaslConnectCard(connection: WaslConnection, onConnect: () -> Unit, modifier: Modifier = Modifier)
```

A sentence and a button for each state. Without TensorPass, the button opens Google Play. Draws nothing for `Connected`.

## WaslToolLine

```kotlin title="Signature"
@Composable
fun WaslToolLine(title: String, result: ToolResult?, modifier: Modifier = Modifier)
```

One line such as "Add expense: done".

## MarkdownText

```kotlin title="Signature"
@Composable
fun MarkdownText(text: String, modifier: Modifier = Modifier)
```

Draws headings, lists, bold text, inline code and code blocks. The user can select the text. Each paragraph takes its direction from its own words, and code is always left to right.

`markdownOf(text)` in `wasl.core` returns the same text as a list of `MarkdownBlock`, if you want to draw it yourself.

## ApprovalSheet

```kotlin title="Signature"
@Composable
fun ApprovalSheet(card: OpenCard?, onAnswer: (OpenCard, Boolean) -> Unit, bottomCover: Dp = 0.dp)
```

The approval card. `WaslChat` includes it. Add it yourself when you use `ChatPane` or draw your own chat. `bottomCover` lifts the card above a window that covers the bottom of the app.

## ChatPane

```kotlin title="Signature"
@Composable
fun ChatPane(
    controller: ChatController,
    toolContent: @Composable (ToolCall, ToolResult?) -> Unit,
    composer: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    assistantContent: @Composable (String) -> Unit,
    footer: (@Composable () -> Unit)? = null,
)
```

The list of messages with the Stop button, and no connect or approval card. `WaslChat` is built on it. By default, `assistantContent` shows plain text.

## AccountScreen and EngineSurface

For [`WebViewAiEngine`](../guides/engines.md#sign-in-inside-the-app-without-tensorpass). `AccountScreen` shows an `EngineState` with sign-in and sign-out buttons. `EngineSurface` keeps the `WebView` on the screen under your content, because Android slows down a `WebView` that is not shown.

## WaslStrings

`WaslStrings.failure(code)` returns the string resource for an [error code](../errors.md).

## WalletApp

`WalletApp.isInstalled(context)` says whether the TensorPass from Google Play is on the phone. `WalletApp.STORE_PAGE` is its address on Google Play.
