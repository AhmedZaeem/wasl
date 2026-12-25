package wasl.samples

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable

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
