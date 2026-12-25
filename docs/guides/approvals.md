# Approvals

A tool with `Effect.WRITE` runs only after the user approves it. This guide covers the card and the rules behind it.

## What the user sees

The card slides up over the chat with a title, the values and two buttons, **Approve** and **Decline**. If you do not write a card, Wasl lists the arguments that the model sent.

To avoid approvals by accident:

- Approve does not react for the first half second.
- If the card is taller than the screen, the button says **Show the rest** until the user has reached the end.
- Taps are dropped while another app's window covers the finger.

## Write the card

```kotlin
card { args ->
    val expense = expenses.find(args[id]) ?: toolError("There is no expense with this id.")
    title = "Change ${expense.name}"
    change("Amount", before = expense.amount, after = args[amount])
}
```

- `title` says what happens. It starts as the tool's title.
- `row(label, value)` adds one value.
- `change(label, before, after)` adds an old and a new value.
- `irreversible = true` asks the user to hold the button for 1.5 seconds. You can also set it for the whole tool, outside `card`.

Fill the card from your own data where you can. The model chooses the arguments, so a card that repeats only what the model says can mislead.

The block can suspend. It must not change anything, because it runs before the approval and can run more than once. When it throws `toolError`, no card opens and the model gets the message.

## What counts as an answer

| What happens | Result |
| --- | --- |
| The user taps **Approve** | The tool runs once |
| **Decline**, Back, or a swipe down | `declined` |
| The user leaves the chat screen | `declined` |
| The user stops the answer | `declined` |
| 10 minutes pass | `declined`. Change it with `approvalTimeout` |
| The phone rotates | The card opens again |

After `declined`, the model is told that the action did not run, and usually says so in the chat.

One approval allows one call with exactly the arguments on the card. If the model wants to do it again, there is a new card. Cards open one at a time.

## Tools that finished are not run twice

Wasl keeps a receipt for each successful call. If the page asks for the same call again, for example after it reconnects, it gets the first result and the tool does not run.

Receipts are in memory. A chat turn does not outlive the app, so that is enough for most apps. If a tool must save its change and its receipt together, implement `ReceiptStore` over your database and set `receipts` in the block.

## Where the check happens

The approval lives in your app's process, in Kotlin. The page that talks to the AI can ask for a tool, but only a tap on the card creates the permission for it. [Security](../SECURITY.md) lists the threats and the tests for each.
