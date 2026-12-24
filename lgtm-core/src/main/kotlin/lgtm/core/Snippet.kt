package lgtm.core

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable
import wasl.core.ChatMessage

public enum class Weight { MUST, SHOULD, NIT }

@Serializable
public data class Note(val first: Int, val last: Int, val weight: Weight, val title: String, val why: String) {
    val lines: IntRange get() = first..last
}

@Serializable
public data class Verdict(val isGood: Boolean, val summary: String, val notes: List<Note>)

@Serializable
public data class Snippet(
    val id: String,
    val code: String,
    val addedOn: Day,
    val verdict: Verdict? = null,
    val messages: List<ChatMessage> = emptyList(),
) {
    val lines: List<String> get() = code.lines()
    val title: String get() = lines.first { it.isNotBlank() }.trim().take(TITLE_LENGTH)

    public companion object {
        public const val MAX_LINES: Int = 300
        public const val MAX_LENGTH: Int = 12_000
        private const val TITLE_LENGTH = 60

        public fun fits(code: String): Boolean {
            val plain = plainCode(code)
            return plain.isNotBlank() && plain.length <= MAX_LENGTH && plain.lines().size <= MAX_LINES
        }
    }
}

public class SnippetDesk(
    private val store: ProgressStore,
    private val today: () -> LocalDate,
    private val newId: () -> String = { "code-${UUID.randomUUID()}" },
) {
    public suspend fun add(code: String): Snippet {
        require(Snippet.fits(code)) { "The code is empty or too long" }
        val added = Snippet(newId(), plainCode(code), today())
        store.update { it.copy(snippets = listOf(added) + it.snippets) }
        return added
    }

    public suspend fun remove(id: String) {
        store.update { progress -> progress.copy(snippets = progress.snippets.filter { it.id != id }) }
    }

    internal suspend fun judge(id: String, verdict: Verdict) {
        store.update { it.withSnippet(id) { snippet -> snippet.copy(verdict = verdict) } }
    }
}

public fun Progress.snippet(id: String): Snippet? = snippets.find { it.id == id }

internal fun Progress.withSnippet(id: String, change: (Snippet) -> Snippet): Progress =
    copy(snippets = snippets.map { if (it.id == id) change(it) else it })
