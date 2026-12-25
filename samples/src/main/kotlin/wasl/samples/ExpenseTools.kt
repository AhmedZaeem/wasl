package wasl.samples

import wasl.core.Effect
import wasl.core.NativeTool
import wasl.core.WaslBuilder
import wasl.core.tool
import wasl.core.toolError

val CATEGORIES = listOf("food", "travel", "home", "other")

fun WaslBuilder.expenseTools(expenses: ExpenseList) {
    instructions = "You keep the user's expense list. Read the list before you answer a question about it."

    tool("list_expenses", "Lists every expense with its id, name, amount and category.") {
        effect = Effect.READ
        run { expenses.items.value }
    }

    tool("add_expense", "Adds one expense to the user's list.") {
        val name = text("name", "What the money was spent on", maxLength = 60)
        val amount = number("amount", "How much was spent", 0.01..100_000.0)
        val category = choice("category", "The closest category", CATEGORIES)
        run { args -> expenses.add(args[name], args[amount], args[category]) }
    }

    tools(changeAmount(expenses), deleteExpense(expenses))
}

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
