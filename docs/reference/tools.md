# Tools reference

Everything here is in `wasl.core`. [The guide](../guides/tools.md) shows how to use it.

## tool

```kotlin title="Signature"
fun tool(name: String, description: String, build: ToolBuilder.() -> Unit): NativeTool
```

Throws `IllegalArgumentException` for a bad name, two parameters with one name, a missing `run` block, or a result type that cannot become JSON.

## ToolBuilder

| Property | Default | |
| --- | --- | --- |
| `title: String` | The name in words, so `add_expense` becomes "Add expense" | What the user sees in the chat and on the card |
| `effect: Effect` | `Effect.WRITE` | `READ`, `SILENT_WRITE` or `WRITE` |
| `irreversible: Boolean` | `false` | Asks for a hold in place of a tap |

| Parameter function | Returns |
| --- | --- |
| `text(name, description, maxLength = 2_000, label)` | `ToolParam<String>` |
| `integer(name, description, range, label)` | `ToolParam<Int>` |
| `number(name, description, range = null, label)` | `ToolParam<Double>` |
| `flag(name, description, label)` | `ToolParam<Boolean>` |
| `choice(name, description, options, label)` | `ToolParam<String>` |
| `texts(name, description, maxItems = 50, label)` | `ToolParam<List<String>>` |
| `json(name, schema, label)` | `ToolParam<JsonElement>` |
| `ToolParam<T>.optional()` | `ToolParam<T?>` |

`label` is the name on the default card. By default it is the parameter's name in words.

| Block | |
| --- | --- |
| `card { args -> }` | Builds the card, with a [`CardBuilder`](#cardbuilder) as receiver. Without it, the card lists the arguments |
| `run { args -> }` | Does the work and returns the result |

## ToolArgs

`args[parameter]` returns the value with its type. `args.json` is the whole object.

## CardBuilder

| | |
| --- | --- |
| `title: String` | Starts as the tool's title |
| `irreversible: Boolean` | Starts as the tool's value |
| `row(label, value)` | Adds a value |
| `change(label, before, after)` | Adds an old and a new value |

A `Double` is written without needless zeros, so 12.0 becomes "12". Other values are written with `toString()`. Format currencies and dates yourself.

## toolError

```kotlin title="Signature"
fun toolError(message: String, code: String = "refused"): Nothing
```

Ends the call in `card` or `run`. The model gets the code and the message. It throws `ToolInputError`, which you can also throw yourself.

## NativeTool

```kotlin title="Signature"
interface NativeTool {
    val spec: ToolSpec
    suspend fun preview(args: JsonObject): ApprovalCard
    suspend fun run(args: JsonObject): JsonElement
}
```

`ToolSpec` has the `name`, `title`, `description`, `inputSchema` and `effect`. `ApprovalCard` has a `title`, a list of `CardRow(label, before, after)` and `irreversible`.

`preview` is called before the card and again before `run`. It must not change anything.

## ToolCall and ToolResult

`ToolCall` is one request from the model: `turnId`, `callId`, `name` and `args`.

`ToolResult` is `Ok(json)`, with the result as a JSON text, or `Error(code, message)`.
