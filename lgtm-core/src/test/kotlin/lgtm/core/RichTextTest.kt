package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals

class RichTextTest {
    @Test
    fun code_blocks_keep_their_shape() {
        val text = "Try this:\n\n```kotlin\nfun a() {\n    b()\n}\n```\nDone."

        assertEquals(
            listOf(
                Block.Paragraph(listOf(Span("Try this:"))),
                Block.Code("fun a() {\n    b()\n}"),
                Block.Paragraph(listOf(Span("Done."))),
            ),
            blocksOf(text),
        )
    }

    @Test
    fun a_block_that_is_still_arriving_is_already_code() {
        assertEquals(listOf(Block.Code("val a = 1")), blocksOf("```kotlin\nval a = 1"))
        assertEquals(emptyList(), blocksOf("```kotlin"))
    }

    @Test
    fun bold_and_code_become_spans() {
        assertEquals(
            listOf(Span("Use "), Span("key", isCode = true), Span(", "), Span("not", isBold = true), Span(" Unit")),
            spansOf("Use `key`, **not** Unit"),
        )
    }

    @Test
    fun lists_and_headings_are_told_apart() {
        assertEquals(
            listOf(
                Block.Heading(listOf(Span("Why"))),
                Block.Item("•", listOf(Span("one"))),
                Block.Item("2.", listOf(Span("two"))),
            ),
            blocksOf("## Why\n- one\n2. two"),
        )
    }

    @Test
    fun loose_marks_stay_as_text() {
        assertEquals(listOf(Block.Paragraph(listOf(Span("2 * 3 ** and `x")))), blocksOf("2 * 3 ** and `x"))
    }

    @Test
    fun lines_of_one_paragraph_stay_together() {
        assertEquals(listOf(Block.Paragraph(listOf(Span("one\ntwo")))), blocksOf("one\ntwo"))
    }
}
