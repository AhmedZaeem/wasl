@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.samples

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import wasl.core.CardRow
import wasl.core.Wasl

class ExpensesTest {
    private val expenses = ExpenseList()

    @Test
    fun an_approved_expense_is_added() = runTest {
        val wasl = Wasl.demo(backgroundScope, expensesDemo) { expenseTools(expenses) }

        wasl.send("Add lunch for 12")
        val card = assertNotNull(wasl.chat.first { it.card != null }.card)
        wasl.answerCard(card, approved = true)
        wasl.chat.first { !it.isAnswering }

        assertEquals("Lunch", expenses.items.value.last().name)
    }

    @Test
    fun a_declined_expense_is_not_added() = runTest {
        val wasl = Wasl.demo(backgroundScope, expensesDemo) { expenseTools(expenses) }

        wasl.send("Add lunch for 12")
        val card = assertNotNull(wasl.chat.first { it.card != null }.card)
        wasl.answerCard(card, approved = false)
        wasl.chat.first { !it.isAnswering }

        assertEquals(1, expenses.items.value.size)
    }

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
}
