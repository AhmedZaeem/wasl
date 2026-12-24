package lgtm.core

import wasl.core.ToolInputError

private val FENCE = Regex("^\\s*```.*$")
private val NUMBERED = Regex("^\\s*\\d+:\\s?")
private const val SHORTEST_PIECE = 4

internal fun plainCode(text: String): String = text
    .replace("\r\n", "\n")
    .replace("\t", "    ")
    .lines()
    .filterNot(FENCE::matches)
    .map { it.trimEnd() }
    .dropWhile { it.isEmpty() }
    .dropLastWhile { it.isEmpty() }
    .joinToString("\n")

internal fun linesOf(quote: String, code: List<String>): IntRange {
    val wanted = plainCode(quote).lines().filter { it.isNotBlank() }.withoutNumbers().map { it.trim() }
    if (wanted.isEmpty()) throw ToolInputError("quote_not_found", "The quote is empty.")
    val written = code.withIndex().filter { it.value.isNotBlank() }
    val whole = written.windowed(wanted.size).filter { lines -> lines.map { it.value.trim() } == wanted }
    val found = whole.ifEmpty {
        val piece = wanted.singleOrNull()?.takeIf { it.length >= SHORTEST_PIECE }
        written.filter { piece != null && piece in it.value }.map(::listOf)
    }
    return when (found.size) {
        1 -> found.single().first().index + 1..found.single().last().index + 1
        0 -> throw ToolInputError("quote_not_found", "Copy whole lines exactly as they are in the code.")
        else -> throw ToolInputError("quote_not_unique", "The quote is in the code more than once. Copy more lines.")
    }
}

private fun List<String>.withoutNumbers(): List<String> =
    if (all { NUMBERED.containsMatchIn(it) }) map { it.replaceFirst(NUMBERED, "") } else this
