# Other ways to answer

`Wasl.wallet` is the way to answer that this documentation recommends. An `AiEngine` is what gets a question to an AI and brings the answer back, and you can use another one.

| Engine | Accounts | You need | State |
| --- | --- | --- | --- |
| Wallet page (`Wasl.wallet`) | Those in the user's TensorPass | Nothing | Works on a phone with a real account |
| `WebViewAiEngine` | OpenRouter, or the TensorPass plan with a site key | A domain that you link to the app | Sign-in has not been tried with a real domain |
| `BrowserSheet` | The user's own, in the SDK's chat in a browser sheet | A domain with the hosted pages | Messages tried on a phone, no answer yet |
| Your own | Anything | Your code | |

## Answer from your own server

Implement `AiEngine` to keep the tools, the cards and the screens with a backend of your own:

```kotlin
class ServerEngine(private val answer: suspend (String) -> String) : AiEngine {
    override val state = MutableStateFlow<EngineState>(EngineState.Ready("My server", null))

    override fun ask(request: TurnRequest): Flow<TurnEvent> = flow {
        val text = answer(request.userText)
        emit(TurnEvent.Text(text))
        emit(TurnEvent.Done(listOf(ChatMessage.Assistant(text))))
    }

    override suspend fun signIn(account: String) = Unit
    override suspend fun cancelSignIn() = Unit
    override suspend fun signOut() = Unit
}
```

Wrap it in a `WaslLink`, which tells Wasl how to connect. This one is always connected:

```kotlin
class ServerLink(override val engine: AiEngine) : WaslLink {
    override val isAlwaysOn get() = true

    override fun open() = Unit
    override fun showApp() = Unit
    override fun close() = Unit
}

fun serverWasl(
    scope: CoroutineScope,
    answer: suspend (String) -> String,
    configure: WaslBuilder.() -> Unit,
): Wasl = Wasl(scope, configure) { ServerLink(ServerEngine(answer)) }
```

This engine does not call tools. To support them, use the `ToolHost` that the `link` block gets as `setup.tools`. `specs()` lists the tools for your model, and `callWithCard(call)` shows the card, runs the tool and returns the result. Emit `ToolStarted` and `ToolFinished` around it so that the chat shows the call.

An answer ends with exactly one `Done` or `Failed`. The `added` list of `Done` holds the messages that the model needs to see next time.

## Sign in inside the app, without TensorPass

`WebViewAiEngine` runs the TensorPass SDK in a locked `WebView` that your Compose screen covers. The user signs in to OpenRouter in a browser tab and comes back.

It needs a domain that you own. The sign-in returns to `https://<your domain>/assets/wasl/index.html`, and only an app linked to that domain gets it. [Link your app](https://developer.android.com/training/app-links/verify-android-applinks) with an `assetlinks.json` file first.

```kotlin
val engine = WebViewAiEngine(
    app,
    WaslConfig(origin = "https://chat.example.com", model = "openrouter/free"),
    tools,
    viewModelScope,
)
```

`WebViewAiEngine` does not have the `Wasl` object around it yet, so you put the parts together yourself. `EngineGuide.kt` in the `samples` module is a whole activity with it. It creates `SignInFlow` in `onCreate`, draws the chat inside `EngineSurface`, and shows `AccountScreen` until an account is connected.

The SDK keeps the OpenRouter key in the `WebView`'s storage. Keep that storage out of backups. If your app allows backups, use the rules that come with Wasl, or copy their lines into your own:

```xml title="AndroidManifest.xml"
<application
    android:dataExtractionRules="@xml/wasl_data_extraction_rules"
    android:fullBackupContent="@xml/wasl_backup_rules">
```

## Show the SDK's own chat in a browser sheet

`BrowserSheet` opens a hosted page in the lower half of the screen, with your Compose screen above it. The chat is TensorPass's. The tools and the cards are yours. Host the pages first, as the README describes under "Build and test".
