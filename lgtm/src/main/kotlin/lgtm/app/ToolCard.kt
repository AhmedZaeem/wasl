package lgtm.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import wasl.core.ToolCall
import wasl.core.ToolResult

private const val HINT_COST = 20

@Composable
internal fun ToolCard(call: ToolCall, result: ToolResult?) {
    when (result) {
        null -> Quiet(stringResource(if (call.name == "change_plan") R.string.plan_waiting else R.string.tool_running))
        is ToolResult.Error -> Quiet(stringResource(errorText(result.code)))
        is ToolResult.Ok -> {
            val json = remember(result) { Json.parseToJsonElement(result.json).jsonObject }
            when (call.name) {
                "get_hint" -> HintCard(json)
                "reveal_issue" -> AnswerCard(json)
                "mark_point" -> PointCard(json)
                "change_plan" -> PlanCard(call.args, json)
            }
        }
    }
}

private fun errorText(code: String): Int = when (code) {
    "declined" -> R.string.plan_declined
    "no_more_hints" -> R.string.no_more_hints
    "already_solved", "already_finished" -> R.string.already_over
    "try_first" -> R.string.try_first
    else -> R.string.tool_error
}

private fun JsonObject.text(name: String): String = getValue(name).jsonPrimitive.content

private fun JsonObject.number(name: String): Int = getValue(name).jsonPrimitive.int

@Composable
private fun HintCard(json: JsonObject) {
    ResultCard(stringResource(R.string.hint)) {
        Text(json.text("hint"), style = MaterialTheme.typography.bodyLarge)
        Quiet(stringResource(R.string.hint_cost, "$HINT_COST"))
    }
}

@Composable
private fun AnswerCard(json: JsonObject) {
    ResultCard(linesText(json.number("first_line")..json.number("last_line"))) {
        Text(json.text("title"), style = MaterialTheme.typography.titleMedium)
        Text(json.text("why"), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PointCard(json: JsonObject) {
    ResultCard(stringResource(R.string.point_found)) {
        Text(json.text("point"), style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PlanCard(args: JsonObject, json: JsonObject) {
    val changed = args.getValue("changes").jsonArray.map { it.jsonObject.text("day") }
    ResultCard(stringResource(R.string.plan_changed)) {
        for (day in json.getValue("plan").jsonArray.map { it.jsonObject }.filter { it.text("day") in changed }) {
            Text(weekday(LocalDate.parse(day.text("day"))), style = MaterialTheme.typography.bodyLarge)
            Quiet(skillText(day.text("skill"), day.number("level")))
        }
    }
}

@Composable
private fun ResultCard(title: String, content: @Composable () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
            content()
        }
    }
}
