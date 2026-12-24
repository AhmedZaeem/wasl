@file:OptIn(ExperimentalCoroutinesApi::class)

package lgtm.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import wasl.core.CardDesk
import wasl.core.ChatItem
import wasl.core.GrantStore
import wasl.core.MemoryReceiptStore
import wasl.core.ToolHost
import wasl.core.ToolResult

class DemoTest {
    private class Table(scope: TestScope, val challenge: Challenge, language: Language) {
        private val pack = ChallengePack.builtIn(language)
        private val cards = CardDesk()
        val store = MemoryProgressStore()
        val desk = ReviewDesk(pack, store) { TODAY }
        private val tools =
            ToolHost(reviewTools(challenge, desk, language), GrantStore({ 0 }), MemoryReceiptStore(), cards)
        val engine = DemoEngine(tools, language, wordDelayMs = 0) {
            demoTurns(challenge, store.progress.value, pack, language, TODAY)
        }
        val session = ReviewSession(challenge, language, desk, store, engine, cards, scope.backgroundScope)
        val items get() = session.chat.ui.value.items
        val state get() = store.progress.value.stateOf(challenge.id)
    }

    private fun TestScope.ask(table: Table, question: String, approve: Boolean = true) {
        table.session.send(question)
        runCurrent()
        table.session.chat.ui.value.card?.let { table.session.chat.answerCard(it, approve) }
        runCurrent()
        assertEquals(null, table.session.chat.ui.value.failure)
        assertFalse(table.session.chat.ui.value.isAnswering)
    }

    @Test
    fun every_offered_question_works_until_the_challenge_is_over() = runTest {
        for (language in Language.entries) {
            for (challenge in ChallengePack.builtIn(language).challenges) {
                val table = Table(this, challenge, language)
                table.desk.plan()
                val asked = mutableSetOf<String>()
                var rounds = 0
                while (rounds++ < 12) {
                    val question = table.engine.offer().firstOrNull { it !in asked || it == HINT.getValue(language) }
                    if (question != null) {
                        asked += question
                        ask(table, question)
                    } else if (challenge.issue != null && !table.state.isFinished) {
                        table.desk.pick(challenge, challenge.lines.size..challenge.lines.size, "?")
                    }
                }
                val name = "${challenge.id} $language"
                val results = table.items.filterIsInstance<ChatItem.Tool>().map { it.result }
                results.forEach { assertIs<ToolResult.Ok>(it, name) }
                if (challenge.issue != null) {
                    assertTrue(table.state.isRevealed, name)
                } else {
                    assertEquals(challenge.rubric.map { it.id }.toSet(), table.state.points.keys, name)
                }
            }
        }
    }

    @Test
    fun a_declined_plan_change_is_accepted_politely() = runTest {
        val challenge = ChallengePack.builtIn().find("page-offset")
        val table = Table(this, challenge, Language.EN)
        val before = table.desk.plan()

        ask(table, assertNotNull(table.engine.offer().find { "next day" in it }), approve = false)

        assertEquals(before, table.store.read().plan)
        assertEquals(ChatItem.Assistant("Fine, the plan stays as it was."), table.items.last())
    }

    @Test
    fun the_arabic_plan_card_starts_in_arabic() = runTest {
        val table = Table(this, ChallengePack.builtIn(Language.AR).find("page-offset"), Language.AR)
        table.desk.plan()

        table.session.send(table.engine.offer().last())
        runCurrent()

        val title = assertNotNull(table.session.chat.ui.value.card).card.title
        assertTrue(title.first() in '\u0600'..'\u06FF', title)
    }

    @Test
    fun a_question_the_demo_does_not_know_gets_an_honest_answer() = runTest {
        val table = Table(this, ChallengePack.builtIn().find("page-offset"), Language.EN)

        ask(table, "What is a monad?")

        assertTrue("demo" in assertIs<ChatItem.Assistant>(table.items.last()).text)
    }

    private companion object {
        val HINT = mapOf(Language.EN to "Give me a hint", Language.AR to "عطيني تلميح")
    }
}
