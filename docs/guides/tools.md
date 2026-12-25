# Tools

A tool is a Kotlin function that the model can call. Use one to give the model facts from your app, or to let it change something.

## Write a tool

```kotlin
fun searchNotes(notes: Notes): NativeTool =
    tool("search_notes", "Finds the user's notes that contain the given words.") {
        effect = Effect.READ
        val words = text("words", "The words to look for", maxLength = 100)
        val limit = integer("limit", "The most notes to return", 1..20).optional()
        run { args -> notes.search(args[words], args[limit] ?: 5) }
    }
```

A tool has five parts:

1. **A name** of letters, digits, `_` and `-`, up to 64 characters.
2. **A description.** The model reads it to decide when to call the tool. Say what the tool does and when to use it.
3. **An effect**, which decides whether the user is asked.
4. **Parameters.** Each has a name, a description for the model, and a type.
5. **A `run` block.** It gets the checked arguments and can suspend. It must be there.

`tool(...)` returns a `NativeTool`, which you pass to `tools(...)`. Inside a `rememberWasl { }` or `Wasl.wallet { }` block you can also write `tool(...)` directly, and it is registered at once.

## Choose the effect

| Effect | Use it when the tool | What the user sees |
| --- | --- | --- |
| `Effect.WRITE` | Changes something the user cares about. This is the default | A card, before the tool runs |
| `Effect.READ` | Only reads | Nothing, or a line in the chat |
| `Effect.SILENT_WRITE` | Changes something small that needs no question, such as opening a hint | Nothing, or a line in the chat |

A tool that sends data out of the app is a `WRITE`, even if nothing on the phone changes. [Approvals](approvals.md) describes the cards.

## Parameters

| Function | Kotlin type | Checks |
| --- | --- | --- |
| `text(name, description, maxLength)` | `String` | Not empty, `maxLength` (2,000 by default). Spaces at both ends are removed |
| `integer(name, description, range)` | `Int` | Whole number, `range` |
| `number(name, description, range)` | `Double` | `range` |
| `flag(name, description)` | `Boolean` | |
| `choice(name, description, options)` | `String` | One of `options` |
| `texts(name, description, maxItems)` | `List<String>` | `maxItems` (50 by default) |
| `json(name, schema)` | `JsonElement` | That it is there. Check the rest yourself |

Add `.optional()` to any of them, and its type becomes nullable. All the others are required.

Read a value with `args[parameter]`. `args.json` is the object as the model sent it.

A call with a missing, wrong or unknown argument never reaches your code. The model gets the error `bad_args` with a sentence such as "limit must be from 1 to 20."

The card shows a parameter under its name, so `first_day` becomes "First day". Use `label` for another word, or for another language.

## Return a result

The last value of `run` goes to the model as JSON.

| `run` ends with | The model gets |
| --- | --- |
| A text, a number or a `Boolean` | The same value |
| An object of a `@Serializable` class | A JSON object |
| A list of any of these | A JSON array |
| A `JsonObject` or another `JsonElement` | The same JSON |
| Nothing (`Unit`) | `{"ok":true}` |

Another type throws an `IllegalArgumentException` when the tool is created, so you see the mistake the first time you open the screen.

Return what the model needs and no more. Every result is part of the conversation that is sent to the user's AI provider. A result over 64 KB ends as the error `result_too_large`.

## Refuse a call

Call `toolError` when the arguments are well formed but the action makes no sense:

```kotlin
run { args ->
    if (notes.isLocked()) toolError("Notes are locked. Ask the user to unlock them.", code = "locked")
    notes.save(args[text], args[tags].orEmpty())
}
```

The message goes to the model, so write what it should do next. Do not put secrets in it.

Any other exception becomes `tool_failed`, and its message stays in the app. A tool that takes more than 30 seconds is cancelled with `tool_timeout`.

## Change the tools while the app runs

Pass a block to `tools`. Wasl calls it for each question, so the model gets the tools that fit at that moment:

```kotlin
tools {
    if (isEditing()) listOf(searchNotes(notes), saveNote(notes)) else listOf(searchNotes(notes))
}
```

## Write a tool without the builder

`tool(...)` is a short way to implement `NativeTool`. Implement the interface yourself if you already have a JSON schema:

```kotlin
class ShareNote(private val share: suspend (String) -> Unit) : NativeTool {
    override val spec = ToolSpec(
        name = "share_note",
        title = "Share a note",
        description = "Shares one note with the user's contacts.",
        inputSchema = buildJsonObject { put("type", "object") },
        effect = Effect.WRITE,
    )

    override suspend fun preview(args: JsonObject): ApprovalCard =
        ApprovalCard("Share this note", listOf(CardRow("Note", null, args.toString())), irreversible = true)

    override suspend fun run(args: JsonObject): JsonElement {
        share(args.toString())
        return buildJsonObject { put("shared", true) }
    }
}
```

In this form nothing checks the arguments for you. Check them in both `preview` and `run`, and throw `ToolInputError` for a bad one.

## Advice for good tools

- Describe one job per tool. The model picks better between `add_expense` and `delete_expense` than inside one `edit_expenses` with a mode.
- Give the model a way to read before it writes. A tool that takes an id needs another tool that lists ids, and its description should name that tool.
- Take ids, not names, and look the name up yourself for the card.
- Limit every text and number. The limits are also in the schema, so the model usually respects them the first time.
- Do not trust the arguments because a card was approved. Check again in `run` if the data can change while the card is open.

One answer can use tools in up to 6 steps, a limit set by the TensorPass SDK.
