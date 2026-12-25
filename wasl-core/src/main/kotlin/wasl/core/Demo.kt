package wasl.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlin.time.Duration

public class DemoScript internal constructor(internal val turns: List<List<ScriptStep>>)

public fun demoScript(build: DemoScriptBuilder.() -> Unit): DemoScript = DemoScriptBuilder().apply(build).build()

@WaslDsl
public class DemoScriptBuilder internal constructor() {
    private val turns = mutableListOf<List<ScriptStep>>()

    public fun answer(text: String): Unit = answer { say(text) }

    public fun answer(build: DemoAnswerBuilder.() -> Unit) {
        turns += DemoAnswerBuilder().apply(build).steps
    }

    internal fun build() = DemoScript(turns.toList())
}

@WaslDsl
public class DemoAnswerBuilder internal constructor() {
    internal val steps = mutableListOf<ScriptStep>()

    public fun say(text: String) {
        steps += ScriptStep.Say(text)
    }

    public fun wait(time: Duration) {
        steps += ScriptStep.Wait(time.inWholeMilliseconds)
    }

    public fun call(
        tool: String,
        args: JsonObject = JsonObject(emptyMap()),
        ifDeclined: DemoAnswerBuilder.() -> Unit = {},
    ) {
        steps += ScriptStep.Call(tool, args, DemoAnswerBuilder().apply(ifDeclined).steps)
    }

    public fun args(build: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject(build)
}

internal class DemoLink(tools: ToolHost, script: DemoScript) : WaslLink {
    override val engine: AiEngine = ScriptedAiEngine(tools, script.turns)
    override val isAlwaysOn: Boolean get() = true

    override fun open(): Unit = Unit

    override fun showApp(): Unit = Unit

    override fun close(): Unit = Unit
}
