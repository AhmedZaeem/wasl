package wasl.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.serializer

@DslMarker
public annotation class WaslDsl

public fun tool(name: String, description: String, build: ToolBuilder.() -> Unit): NativeTool =
    ToolBuilder(name, description).apply(build).build()

public fun toolError(message: String, code: String = "refused"): Nothing = throw ToolInputError(code, message)

public class ToolParam<out T> internal constructor(
    public val name: String,
    public val label: String,
    internal val schema: JsonObject,
    internal val isRequired: Boolean,
    internal val read: (JsonElement?) -> T,
)

public class ToolArgs internal constructor(
    public val json: JsonObject,
    private val values: Map<String, Any?>,
) {
    @Suppress("UNCHECKED_CAST")
    public operator fun <T> get(param: ToolParam<T>): T {
        require(param.name in values) { "${param.name} is not a parameter of this tool" }
        return values[param.name] as T
    }
}

@WaslDsl
public class CardBuilder internal constructor(public var title: String, public var irreversible: Boolean) {
    internal val rows = mutableListOf<CardRow>()

    public fun row(label: String, value: Any?) {
        rows += CardRow(label, null, shown(value))
    }

    public fun change(label: String, before: Any?, after: Any?) {
        rows += CardRow(label, shown(before), shown(after))
    }
}

@WaslDsl
public class ToolBuilder internal constructor(private val name: String, private val description: String) {
    private val params = LinkedHashMap<String, ToolParam<*>>()
    private var card: (suspend CardBuilder.(ToolArgs) -> Unit)? = null
    private var action: (suspend (ToolArgs) -> JsonElement)? = null

    public var title: String = labelOf(name)
    public var effect: Effect = Effect.WRITE
    public var irreversible: Boolean = false

    init {
        require(NAME.matches(name)) { "The tool name \"$name\" may hold only letters, digits, _ and -, up to 64" }
    }

    public fun text(
        name: String,
        description: String,
        maxLength: Int = 2_000,
        label: String = labelOf(name),
    ): ToolParam<String> = required(name, label, "string", description, { put("maxLength", maxLength) }) { value ->
        val text = (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
        if (text.isNullOrEmpty()) badArgs("$name must be a text that is not empty.")
        if (text.length > maxLength) badArgs("$name can have $maxLength characters at most.")
        text
    }

    public fun integer(
        name: String,
        description: String,
        range: IntRange = Int.MIN_VALUE..Int.MAX_VALUE,
        label: String = labelOf(name),
    ): ToolParam<Int> = required(name, label, "integer", description, { limits(range) }) { value ->
        val number = numberOf(value)?.takeIf { it % 1.0 == 0.0 } ?: badArgs("$name must be a whole number.")
        if (number < range.first || number > range.last) {
            badArgs("$name must be from ${range.first} to ${range.last}.")
        }
        number.toInt()
    }

    public fun number(
        name: String,
        description: String,
        range: ClosedFloatingPointRange<Double>? = null,
        label: String = labelOf(name),
    ): ToolParam<Double> = required(name, label, "number", description, { limits(range) }) { value ->
        val number = numberOf(value) ?: badArgs("$name must be a number.")
        if (range != null && number !in range) badArgs("$name must be from ${range.start} to ${range.endInclusive}.")
        number
    }

    public fun flag(
        name: String,
        description: String,
        label: String = labelOf(name),
    ): ToolParam<Boolean> = required(name, label, "boolean", description) { value ->
        (value as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull ?: badArgs("$name must be true or false.")
    }

    public fun choice(
        name: String,
        description: String,
        options: List<String>,
        label: String = labelOf(name),
    ): ToolParam<String> {
        require(options.isNotEmpty()) { "$name needs at least one option" }
        val add: JsonObjectBuilder.() -> Unit = {
            putJsonArray("enum") { options.forEach { add(JsonPrimitive(it)) } }
        }
        return required(name, label, "string", description, add) { value ->
            (value as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it in options }
                ?: badArgs("$name must be one of: ${options.joinToString()}.")
        }
    }

    public fun texts(
        name: String,
        description: String,
        maxItems: Int = 50,
        label: String = labelOf(name),
    ): ToolParam<List<String>> {
        val add: JsonObjectBuilder.() -> Unit = {
            put("maxItems", maxItems)
            putJsonObject("items") { put("type", "string") }
        }
        return required(name, label, "array", description, add) { value ->
            val items = (value as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf(JsonPrimitive::isString)?.content }
            if (items == null || null in items) badArgs("$name must be a list of texts.")
            if (items.size > maxItems) badArgs("$name can have $maxItems items at most.")
            items.filterNotNull()
        }
    }

    public fun json(name: String, schema: JsonObject, label: String = labelOf(name)): ToolParam<JsonElement> =
        add(ToolParam(name, label, schema, isRequired = true) { it ?: badArgs("$name is missing.") })

    public fun <T : Any> ToolParam<T>.optional(): ToolParam<T?> {
        require(params[name] === this) { "$name is not a parameter of this tool" }
        val given = this
        return ToolParam(name, label, schema, isRequired = false) { value -> value?.let(given.read) }
            .also { params[name] = it }
    }

    public fun card(build: suspend CardBuilder.(ToolArgs) -> Unit) {
        card = build
    }

    public inline fun <reified R> run(noinline block: suspend (ToolArgs) -> R) {
        run(serializerFor { serializer<R>() }, block)
    }

    @PublishedApi
    internal fun <R> serializerFor(find: () -> KSerializer<R>): KSerializer<R> = try {
        find()
    } catch (error: SerializationException) {
        throw IllegalArgumentException(
            "The run block of $name must end with a text, a number, a list, JSON or a @Serializable class",
            error,
        )
    }

    @PublishedApi
    internal fun <R> run(serializer: KSerializer<R>, block: suspend (ToolArgs) -> R) {
        action = { args ->
            val result = block(args)
            if (result == Unit) DONE else Json.encodeToJsonElement(serializer, result)
        }
    }

    internal fun build(): NativeTool {
        val run = requireNotNull(action) { "The tool $name has no run block" }
        val spec = ToolSpec(name, title, description, inputSchema(), effect)
        return BuiltTool(spec, params.values.toList(), irreversible, card, run)
    }

    private fun inputSchema(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") { params.values.forEach { put(it.name, it.schema) } }
        putJsonArray("required") {
            params.values.filter { it.isRequired }.forEach { add(JsonPrimitive(it.name)) }
        }
        put("additionalProperties", false)
    }

    private fun <T> required(
        name: String,
        label: String,
        type: String,
        description: String,
        limits: JsonObjectBuilder.() -> Unit = {},
        read: (JsonElement) -> T,
    ): ToolParam<T> {
        val schema = buildJsonObject {
            put("type", type)
            put("description", description)
            limits()
        }
        return add(ToolParam(name, label, schema, isRequired = true) { read(it ?: badArgs("$name is missing.")) })
    }

    private fun <T> add(param: ToolParam<T>): ToolParam<T> {
        require(params.put(param.name, param) == null) { "The tool $name has two parameters named ${param.name}" }
        return param
    }

    private fun JsonObjectBuilder.limits(range: IntRange) {
        if (range.first != Int.MIN_VALUE) put("minimum", range.first)
        if (range.last != Int.MAX_VALUE) put("maximum", range.last)
    }

    private fun JsonObjectBuilder.limits(range: ClosedFloatingPointRange<Double>?) {
        if (range == null) return
        if (range.start.isFinite()) put("minimum", range.start)
        if (range.endInclusive.isFinite()) put("maximum", range.endInclusive)
    }

    private companion object {
        val NAME = Regex("[A-Za-z0-9_-]{1,64}")
        val DONE = buildJsonObject { put("ok", true) }
    }
}

private class BuiltTool(
    override val spec: ToolSpec,
    private val params: List<ToolParam<*>>,
    private val irreversible: Boolean,
    private val card: (suspend CardBuilder.(ToolArgs) -> Unit)?,
    private val action: suspend (ToolArgs) -> JsonElement,
) : NativeTool {
    private val names = params.map { it.name }.toSet()

    override suspend fun preview(args: JsonObject): ApprovalCard {
        val read = read(args)
        val built = CardBuilder(spec.title, irreversible)
        val custom = card
        if (custom != null) built.custom(read) else built.listAll(read)
        return ApprovalCard(built.title, built.rows, built.irreversible)
    }

    override suspend fun run(args: JsonObject): JsonElement = action(read(args))

    private fun read(args: JsonObject): ToolArgs {
        val unknown = args.keys - names
        if (unknown.isNotEmpty()) badArgs("There is no parameter named ${unknown.first()}.")
        return ToolArgs(args, params.associate { it.name to it.read(args[it.name].takeIf { value -> value != JsonNull }) })
    }

    private fun CardBuilder.listAll(args: ToolArgs) {
        for (param in params) {
            when (val value = args[param]) {
                null -> Unit
                is List<*> -> row(param.label, value.joinToString("\n"))
                else -> row(param.label, value)
            }
        }
    }
}

private fun shown(value: Any?): String =
    if (value is Double && value.isFinite()) value.toBigDecimal().stripTrailingZeros().toPlainString() else value.toString()

private fun badArgs(message: String): Nothing = throw ToolInputError("bad_args", message)

private fun numberOf(value: JsonElement): Double? {
    val number = (value as? JsonPrimitive)?.takeIf { !it.isString } ?: return null
    return number.longOrNull?.toDouble() ?: number.doubleOrNull?.takeIf { it.isFinite() }
}

private fun labelOf(name: String): String =
    name.replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase() }
