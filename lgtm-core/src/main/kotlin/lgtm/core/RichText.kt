package lgtm.core

public data class Span(val text: String, val isBold: Boolean = false, val isCode: Boolean = false)

public sealed interface Block {
    public data class Code(val text: String) : Block
    public data class Heading(val spans: List<Span>) : Block
    public data class Item(val mark: String, val spans: List<Span>) : Block
    public data class Paragraph(val spans: List<Span>) : Block
}

public fun blocksOf(text: String): List<Block> {
    val blocks = mutableListOf<Block>()
    val paragraph = mutableListOf<String>()
    var code: MutableList<String>? = null

    fun closeParagraph() {
        if (paragraph.isNotEmpty()) blocks += Block.Paragraph(spansOf(paragraph.joinToString("\n")))
        paragraph.clear()
    }

    for (line in text.lines()) {
        val open = code
        val item = ITEM.matchEntire(line)
        val heading = HEADING.matchEntire(line)
        when {
            FENCE.containsMatchIn(line) -> {
                closeParagraph()
                code = if (open == null) mutableListOf() else null
                if (open != null) blocks += Block.Code(open.joinToString("\n").trimIndent())
            }
            open != null -> open += line
            line.isBlank() -> closeParagraph()
            heading != null -> {
                closeParagraph()
                blocks += Block.Heading(spansOf(heading.groupValues[1]))
            }
            item != null -> {
                closeParagraph()
                val mark = item.groupValues[1]
                blocks += Block.Item(if (mark.first().isDigit()) mark else "•", spansOf(item.groupValues[2]))
            }
            else -> paragraph += line.trim()
        }
    }
    closeParagraph()
    code?.takeIf { it.isNotEmpty() }?.let { blocks += Block.Code(it.joinToString("\n").trimIndent()) }
    return blocks
}

internal fun spansOf(text: String): List<Span> {
    val spans = mutableListOf<Span>()
    var end = 0
    for (match in INLINE.findAll(text)) {
        if (match.range.first > end) spans += Span(text.substring(end, match.range.first))
        val (code, bold) = match.destructured
        spans += if (code.isNotEmpty()) Span(code, isCode = true) else Span(bold, isBold = true)
        end = match.range.last + 1
    }
    if (end < text.length) spans += Span(text.substring(end))
    return spans
}

private val FENCE = Regex("^\\s*```")
private val HEADING = Regex("\\s*#{1,6}\\s+(.+)")
private val ITEM = Regex("\\s*([-*•]|\\d{1,2}[.)])\\s+(.+)")
private val INLINE = Regex("`([^`\\n]+)`|\\*\\*([^*\\n]+)\\*\\*")
