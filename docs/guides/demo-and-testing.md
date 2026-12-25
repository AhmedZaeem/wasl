# Demo mode and tests

In demo mode you write the answers. The chat, the tools, the cards and the screens are the real ones. Use it to design a screen, to show the app to someone without an account, and in tests.

## Write a script

```kotlin
val expensesDemo = demoScript {
    answer {
        say("I'll add it to your list.")
        call(
            "add_expense",
            args {
                put("name", "Lunch")
                put("amount", 12)
                put("category", "food")
            },
            ifDeclined = { say("OK, I didn't add it.") },
        )
        say("Done. **Lunch** is on your list.")
    }
    answer {
        call("delete_expense", args { put("id", 1) }, ifDeclined = { say("I kept it.") })
        say("Coffee is gone.")
    }
}
```

Each `answer` replies to one question, in order, whatever the user writes. Inside it:

- `say` streams a text, word by word.
- `call` calls one of your tools. A `WRITE` tool opens its card. If the user declines, `ifDeclined` plays and the answer ends.
- `wait` pauses.

`answer("...")` is short for an answer with one text. After the last one, a question ends with the code `script_ended`.

## Run it in the app

```kotlin
val demo = Wasl.demo(viewModelScope, expensesDemo) { expenseTools(expenses) }
```

Pass `demo` to `WaslScreen` or `WaslChat` in place of the real one. It is connected from the start and needs no TensorPass, so it also runs on an emulator.

The `samples` app can start in demo mode:

```bash
./gradlew :samples:installDebug
adb shell am start -n dev.wasl.samples/wasl.samples.ExpensesActivity --ez demo true
```

## Test your tools with a chat

`Wasl.demo` is plain Kotlin, so this test needs no emulator:

```kotlin
@Test
fun an_approved_expense_is_added() = runTest {
    val wasl = Wasl.demo(backgroundScope, expensesDemo) { expenseTools(expenses) }

    wasl.send("Add lunch for 12")
    val card = assertNotNull(wasl.chat.first { it.card != null }.card)
    wasl.answerCard(card, approved = true)
    wasl.chat.first { !it.isAnswering }

    assertEquals("Lunch", expenses.items.value.last().name)
}
```

`runTest` comes from `kotlinx-coroutines-test`. It skips the pauses between words.

## Test one tool

`preview` builds the card and `run` runs the tool, so you can call either:

```kotlin
@Test
fun the_card_shows_the_old_and_the_new_amount() = runTest {
    val card = changeAmount(expenses).preview(
        buildJsonObject {
            put("id", 1)
            put("amount", 4)
        },
    )

    assertEquals("Change Coffee", card.title)
    assertEquals(listOf(CardRow("Amount", "3.5", "4.0")), card.rows)
}
```

## Preview in Android Studio

`rememberWasl` returns an empty demo inside a `@Preview`, so your screens draw without a phone:

```kotlin
@Preview
@Composable
fun FullScreenChatPreview() {
    MaterialTheme {
        FullScreenChat(onBack = {})
    }
}
```

## What a script cannot tell you

A script does not show whether a real model understands your tool descriptions. Try the app with a real account before you ship it.
