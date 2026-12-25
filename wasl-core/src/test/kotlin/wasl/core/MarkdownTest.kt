package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals

class MarkdownTest {
    @Test
    fun code_blocks_keep_their_shape() {
        val text = "Try this:\n\n```kotlin\nfun a() {\n    b()\n}\n```\nDone."

        assertEquals(
            listOf(
                MarkdownBlock.Paragraph(listOf(MarkdownSpan("Try this:"))),
                MarkdownBlock.Code("fun a() {\n    b()\n}"),
                MarkdownBlock.Paragraph(listOf(MarkdownSpan("Done."))),
            ),
            markdownOf(text),
        )
    }

    @Test
    fun a_block_that_is_still_arriving_is_already_code() {
        assertEquals(listOf(MarkdownBlock.Code("val a = 1")), markdownOf("```kotlin\nval a = 1"))
        assertEquals(emptyList(), markdownOf("```kotlin"))
    }

    @Test
    fun bold_and_code_become_spans() {
        assertEquals(
            listOf(MarkdownSpan("Use "), MarkdownSpan("key", isCode = true), MarkdownSpan(", "), MarkdownSpan("not", isBold = true), MarkdownSpan(" Unit")),
            spansOf("Use `key`, **not** Unit"),
        )
    }

    @Test
    fun lists_and_headings_are_told_apart() {
        assertEquals(
            listOf(
                MarkdownBlock.Heading(listOf(MarkdownSpan("Why"))),
                MarkdownBlock.Item("•", listOf(MarkdownSpan("one"))),
                MarkdownBlock.Item("2.", listOf(MarkdownSpan("two"))),
            ),
            markdownOf("## Why\n- one\n2. two"),
        )
    }

    @Test
    fun loose_marks_stay_as_text() {
        assertEquals(listOf(MarkdownBlock.Paragraph(listOf(MarkdownSpan("2 * 3 ** and `x")))), markdownOf("2 * 3 ** and `x"))
    }

    @Test
    fun lines_of_one_paragraph_stay_together() {
        assertEquals(listOf(MarkdownBlock.Paragraph(listOf(MarkdownSpan("one\ntwo")))), markdownOf("one\ntwo"))
    }
}
