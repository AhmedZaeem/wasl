package wasl.samples

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import wasl.core.ApprovalCard
import wasl.core.CardRow
import wasl.core.Effect
import wasl.core.NativeTool
import wasl.core.ToolSpec
import wasl.core.WaslBuilder
import wasl.core.tool
import wasl.core.toolError
import kotlin.time.Duration.Companion.minutes

interface Notes {
    suspend fun search(words: String, limit: Int): List<String>
    suspend fun save(text: String, tags: List<String>)
    suspend fun isLocked(): Boolean
}

fun searchNotes(notes: Notes): NativeTool =
    tool("search_notes", "Finds the user's notes that contain the given words.") {
        effect = Effect.READ
        val words = text("words", "The words to look for", maxLength = 100)
        val limit = integer("limit", "The most notes to return", 1..20).optional()
        run { args -> notes.search(args[words], args[limit] ?: 5) }
    }

fun saveNote(notes: Notes): NativeTool =
    tool("save_note", "Saves a new note.") {
        title = "Save a note"
        val text = text("text", "The note itself", label = "Note")
        val tags = texts("tags", "Up to five short tags", maxItems = 5).optional()
        run { args ->
            if (notes.isLocked()) toolError("Notes are locked. Ask the user to unlock them.", code = "locked")
            notes.save(args[text], args[tags].orEmpty())
        }
    }

fun WaslBuilder.noteTools(notes: Notes, isEditing: () -> Boolean) {
    tools {
        if (isEditing()) listOf(searchNotes(notes), saveNote(notes)) else listOf(searchNotes(notes))
    }
    approvalTimeout = 2.minutes
}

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
