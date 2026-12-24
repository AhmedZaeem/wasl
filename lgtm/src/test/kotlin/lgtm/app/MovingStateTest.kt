package lgtm.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.Test
import org.junit.Rule
import org.junit.runner.RunWith

private data class Task(val id: Int, val name: String)

@Composable
private fun TaskRow(task: Task, isOpen: Boolean, onClick: () -> Unit) {
    Text("${task.name} ${if (isOpen) "open" else "closed"}", Modifier.clickable(onClick = onClick))
}

@Composable
private fun BrokenTaskList(tasks: List<Task>) {
    Column {
        for (task in tasks) {
            var isOpen by remember { mutableStateOf(false) }
            TaskRow(task, isOpen) { isOpen = !isOpen }
        }
    }
}

@Composable
private fun FixedTaskList(tasks: List<Task>) {
    Column {
        for (task in tasks) {
            key(task.id) {
                var isOpen by remember { mutableStateOf(false) }
                TaskRow(task, isOpen) { isOpen = !isOpen }
            }
        }
    }
}

@RunWith(AndroidJUnit4::class)
class MovingStateTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var tasks by mutableStateOf(listOf(Task(1, "milk"), Task(2, "bread")))

    private fun openTheFirstAndDeleteIt() {
        rule.onNodeWithText("milk closed").performClick()
        rule.onNodeWithText("milk open").assertIsDisplayed()
        rule.runOnUiThread { tasks = tasks.drop(1) }
    }

    @Test
    fun `the broken list opens the next task`() {
        rule.setContent { BrokenTaskList(tasks) }
        openTheFirstAndDeleteIt()

        rule.onNodeWithText("bread open").assertIsDisplayed()
    }

    @Test
    fun `the fixed list keeps the next task closed`() {
        rule.setContent { FixedTaskList(tasks) }
        openTheFirstAndDeleteIt()

        rule.onNodeWithText("bread closed").assertIsDisplayed()
    }
}
