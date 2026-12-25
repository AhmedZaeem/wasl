# Quickstart

In this page you add a chat to an app and get an answer on your phone.

## Before you start

- [Install Wasl](installation.md) in a project that uses Compose.
- Have a phone with Android 10 or newer. Install [TensorPass](https://play.google.com/store/apps/details?id=app.tensorpass.aiwallet) on it, open it and connect an AI account.

No phone nearby? [Demo mode](guides/demo-and-testing.md) shows the same screens on an emulator, with answers that you write.

## Add the chat

Replace the code of your activity with this. Keep the `package` line at the top of your file, and keep the name of your activity, which is `MainActivity` in a new project. The manifest starts the activity by that name.

```kotlin title="QuickstartActivity.kt"
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import wasl.android.WaslScreen
import wasl.android.rememberWasl

class QuickstartActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                val wasl = rememberWasl {
                    instructions = "You help people plan trips. Keep answers short."
                }
                WaslScreen(wasl, title = "Trip helper")
            }
        }
    }
}
```

`rememberWasl` creates the chat once and keeps it when the phone rotates. `WaslScreen` draws it. The activity must be a `ComponentActivity`, which every Compose activity already is. If your project has a theme of its own, use it in place of `MaterialTheme(...)`.

## Run it

On a phone without TensorPass, the button leads to Google Play:

<img src="images/quickstart-connect.png" width="270" alt="The chat with a card that offers TensorPass">

1. Start the app on the phone and tap **Connect TensorPass**. TensorPass opens a page of your app.
2. Approve the connection there.
3. Go back to your app. It often comes back by itself, and the page has a **Back to the app** button for when it does not.
4. Ask a question.

The user chooses the AI account and the model in TensorPass. Your code does not name a model.

## Let the AI do something

A chat that only talks knows nothing about your app. Give it a tool:

```kotlin
tool("add_expense", "Adds one expense to the user's list.") {
    val name = text("name", "What the money was spent on", maxLength = 60)
    val amount = number("amount", "How much was spent", 0.01..100_000.0)
    val category = choice("category", "The closest category", CATEGORIES)
    run { args -> expenses.add(args[name], args[amount], args[category]) }
}
```

When a user writes "I paid 12 for lunch", the model fills in the three values. The app shows them on a card, and `run` is called only if the user approves.

The [tutorial](tutorial.md) builds the app that this tool comes from.
