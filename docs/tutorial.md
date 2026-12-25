# Tutorial: an expense list

You build an app with a list of expenses and a chat under it. The user says what they spent, and the AI writes it down after they approve.

The tutorial covers tools that read, tools that write, a card with the old and new value, a deletion that cannot be undone, saved chats and tests. It takes about 20 minutes. The finished code is in the `samples` module.

You need a project with [Wasl installed](installation.md). The list uses `@Serializable`, so add the [Kotlin serialization plugin](https://kotlinlang.org/docs/serialization.html) as well.

## 1. Write the list

Start with plain Kotlin. Nothing here knows about AI.

```kotlin title="ExpenseList.kt"
@Serializable
data class Expense(val id: Int, val name: String, val amount: Double, val category: String)

class ExpenseList {
    val items = MutableStateFlow(listOf(Expense(1, "Coffee", 3.5, "food")))

    fun add(name: String, amount: Double, category: String): Expense {
        val expense = Expense((items.value.maxOfOrNull { it.id } ?: 0) + 1, name, amount, category)
        items.update { it + expense }
        return expense
    }

    fun find(id: Int): Expense? = items.value.find { it.id == id }

    fun setAmount(id: Int, amount: Double) {
        items.update { all -> all.map { if (it.id == id) it.copy(amount = amount) else it } }
    }

    fun delete(id: Int) {
        items.update { all -> all.filter { it.id != id } }
    }
}
```

`Expense` is `@Serializable` so that a tool can return it. Wasl turns the result into JSON for the model.

## 2. Let the model read the list

Put the tools in an extension of `WaslBuilder`. The app and the tests can then share them.

```kotlin title="ExpenseTools.kt"
val CATEGORIES = listOf("food", "travel", "home", "other")

fun WaslBuilder.expenseTools(expenses: ExpenseList) {
    instructions = "You keep the user's expense list. Read the list before you answer a question about it."

    tool("list_expenses", "Lists every expense with its id, name, amount and category.") {
        effect = Effect.READ
        run { expenses.items.value }
    }
// ...
}
```

`Effect.READ` says that the tool changes nothing, so it runs without a card. If you leave the line out, Wasl asks the user first.

## 3. Let the model add an expense

Add a second tool below the first one:

```kotlin title="ExpenseTools.kt"
tool("add_expense", "Adds one expense to the user's list.") {
    val name = text("name", "What the money was spent on", maxLength = 60)
    val amount = number("amount", "How much was spent", 0.01..100_000.0)
    val category = choice("category", "The closest category", CATEGORIES)
    run { args -> expenses.add(args[name], args[amount], args[category]) }
}
```

`args[name]` is a `String` and `args[amount]` is a `Double`. If the model sends a negative amount or an unknown category, Wasl refuses the call and tells the model why. The model can correct itself, and the user never sees a card with bad values.

You did not write a card, so Wasl lists the three values on one:

<img src="images/expenses-card.png" width="270" alt="A card titled Add expense, with a name, an amount and a category">

## 4. Show what changes

For a change, the user should see the old value next to the new one. Build the card yourself:

```kotlin title="ExpenseTools.kt"
fun changeAmount(expenses: ExpenseList): NativeTool =
    tool("change_amount", "Changes the amount of one expense. Get its id from list_expenses.") {
        val id = integer("id", "The id of the expense")
        val amount = number("amount", "The new amount", 0.01..100_000.0)
        card { args ->
            val expense = expenses.find(args[id]) ?: toolError("There is no expense with this id.")
            title = "Change ${expense.name}"
            change("Amount", before = expense.amount, after = args[amount])
        }
        run { args -> expenses.setAmount(args[id], args[amount]) }
    }
```

The model sends only an id. The card reads the name from your list, so the user sees "Change Coffee" even if the model describes it wrongly in the chat.

`toolError` stops the call before the card opens and sends the message to the model.

## 5. Ask for more care before a deletion

```kotlin title="ExpenseTools.kt"
fun deleteExpense(expenses: ExpenseList): NativeTool =
    tool("delete_expense", "Deletes one expense. Get its id from list_expenses.") {
        irreversible = true
        val id = integer("id", "The id of the expense")
        card { args ->
            val expense = expenses.find(args[id]) ?: toolError("There is no expense with this id.")
            title = "Delete ${expense.name}"
            row("Amount", expense.amount)
        }
        run { args -> expenses.delete(args[id]) }
    }
```

With `irreversible = true` the user has to hold the button for a second and a half:

<img src="images/expenses-delete.png" width="270" alt="A card titled Delete Coffee, with the button Hold to approve">

The last two tools are functions of their own, so register them at the end of `expenseTools`:

```kotlin title="ExpenseTools.kt"
tools(changeAmount(expenses), deleteExpense(expenses))
```

## 6. Keep the chat in a ViewModel

`rememberWasl` is enough for a small screen. Here the list and the chat belong together, so both go in a `ViewModel`:

```kotlin title="ExpensesActivity.kt"
class ExpensesViewModel(app: Application) : AndroidViewModel(app) {
    val expenses = ExpenseList()
    val wasl = Wasl.wallet(app, saveAs = "expenses") { expenseTools(expenses) }
// ...
    init {
        addCloseable(wasl)
// ...
    }
}
```

`saveAs` keeps the chat on the phone, so it is there after a restart. `addCloseable` ends the connection when the `ViewModel` goes away.

## 7. Draw the screen

```kotlin title="ExpensesActivity.kt"
@Composable
fun ExpensesScreen(wasl: Wasl, expenses: ExpenseList) {
    val items by expenses.items.collectAsStateWithLifecycle()
    WaslScreen(wasl, title = "Expenses") { modifier ->
        Column(modifier) {
            for (expense in items) {
                Text(
                    "${expense.name}: ${NumberFormat.getInstance().format(expense.amount)}",
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            HorizontalDivider()
            WaslChat(
                wasl,
                Modifier.weight(1f),
                greeting = "Tell me what you spent, and I'll write it down.",
                suggestions = listOf("Add lunch for 12", "What did I spend on food?"),
            )
        }
    }
}
```

`collectAsStateWithLifecycle` comes from `androidx.lifecycle:lifecycle-runtime-compose`.

Show `ExpensesScreen(model.wasl, model.expenses)` from your activity, as in the [quickstart](quickstart.md). Connect, then write "I paid 12 for lunch". A card opens. Tap **Approve**, and the new row appears in the list:

<img src="images/expenses-added.png" width="270" alt="Lunch in the list, with the answer under it">

## 8. Test it without an account

Write the AI's side as a script:

```kotlin title="ExpensesActivity.kt"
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
// ...
}
```

Your real tools run against it:

```kotlin title="ExpensesTest.kt"
@Test
fun a_declined_expense_is_not_added() = runTest {
    val wasl = Wasl.demo(backgroundScope, expensesDemo) { expenseTools(expenses) }

    wasl.send("Add lunch for 12")
    val card = assertNotNull(wasl.chat.first { it.card != null }.card)
    wasl.answerCard(card, approved = false)
    wasl.chat.first { !it.isAnswering }

    assertEquals(1, expenses.items.value.size)
}
```

The test runs on the JVM, with no phone.

## Where to go next

- [Tools](guides/tools.md) covers every kind of parameter and result.
- [Chat screens](guides/chat.md) shows how to change the look and replace parts.
- [Demo mode and tests](guides/demo-and-testing.md) goes further with scripts.
