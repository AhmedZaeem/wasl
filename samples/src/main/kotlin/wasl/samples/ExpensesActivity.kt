package wasl.samples

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.text.NumberFormat
import kotlinx.serialization.json.put
import wasl.android.WaslChat
import wasl.android.WaslScreen
import wasl.android.wallet
import wasl.core.Wasl
import wasl.core.demoScript

class ExpensesViewModel(app: Application) : AndroidViewModel(app) {
    val expenses = ExpenseList()
    val wasl = Wasl.wallet(app, saveAs = "expenses") { expenseTools(expenses) }
    val demo = Wasl.demo(viewModelScope, expensesDemo) { expenseTools(expenses) }

    init {
        addCloseable(wasl)
        addCloseable(demo)
    }
}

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

class ExpensesActivity : ComponentActivity() {
    private val model by viewModels<ExpensesViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val wasl = if (intent.getBooleanExtra("demo", false)) model.demo else model.wasl
        setContent {
            MaterialTheme(if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                ExpensesScreen(wasl, model.expenses)
            }
        }
    }
}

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
