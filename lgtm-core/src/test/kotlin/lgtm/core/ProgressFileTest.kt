package lgtm.core

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import wasl.core.ChatMessage
import wasl.core.ToolCall
import wasl.core.ToolErrors
import wasl.core.ToolResult
import wasl.core.TurnId

class ProgressFileTest {
    private val folder = Files.createTempDirectory("progress").toFile()
    private val file = File(folder, "progress.json")
    private val call = ToolCall(TurnId("t1"), "c1", "get_hint", JsonObject(emptyMap()))

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    private fun Progress.withHint(id: String = "a") = with(id, stateOf(id).let { it.copy(hints = it.hints + 1) })

    @Test
    fun progress_survives_a_restart() = runTest {
        ProgressFile(file).update { it.withHint() }

        assertEquals(1, ProgressFile(file).read().stateOf("a").hints)
    }

    @Test
    fun a_write_and_its_receipt_are_saved_together() = runTest {
        val store = ProgressFile(file)
        store.runOnce(call) {
            store.update { it.withHint() }
            ToolResult.Ok("1")
        }

        val again = ProgressFile(file)
        val result = again.runOnce(call) { error("must not run again") }

        assertEquals(ToolResult.Ok("1"), result)
        assertEquals(1, again.read().stateOf("a").hints)
    }

    @Test
    fun written_challenges_code_and_the_coach_survive_a_restart() = runTest {
        val snippet = Snippet("code-1", "val a = 1", TODAY, Verdict(true, "Good", emptyList()))
        ProgressFile(file).update {
            it.copy(own = listOf(OWN), snippets = listOf(snippet), coach = listOf(ChatMessage.User("hi")), isWelcomed = true)
        }

        val again = ProgressFile(file).read()

        assertEquals(listOf(OWN), again.own)
        assertEquals(listOf(snippet), again.snippets)
        assertEquals(1, again.coach.size)
        assertTrue(again.isWelcomed)
    }

    @Test
    fun clearing_leaves_nothing_in_the_file() = runTest {
        val store = ProgressFile(file)
        store.runOnce(call) {
            store.update { it.copy(own = listOf(OWN)) }
            ToolResult.Ok("\"secret\"")
        }

        store.clear()

        assertEquals(Progress(), store.progress.value)
        assertEquals("{}", file.readText())
    }

    @Test
    fun a_failed_tool_saves_nothing() = runTest {
        val store = ProgressFile(file)

        store.runOnce(call) {
            store.update { it.withHint() }
            ToolErrors.toolFailed
        }

        assertEquals(0, store.read().stateOf("a").hints)
        assertEquals(null, store.find(call))
    }

    @Test
    fun a_thrown_error_saves_nothing_and_frees_the_store() = runTest {
        val store = ProgressFile(file)

        assertFailsWith<IllegalStateException> {
            store.runOnce(call) {
                store.update { it.withHint() }
                error("broken")
            }
        }

        assertEquals(0, store.read().stateOf("a").hints)
        store.update { it.withHint() }
        assertEquals(1, store.read().stateOf("a").hints)
    }

    @Test
    fun the_same_id_with_other_arguments_is_not_approved() = runTest {
        val store = ProgressFile(file)
        store.runOnce(call) { ToolResult.Ok("1") }

        val other = call.copy(args = JsonObject(mapOf("a" to JsonPrimitive(1))))

        assertEquals(ToolErrors.notApproved, store.find(other))
    }

    @Test
    fun writes_at_the_same_time_all_count() = runTest {
        val store = ProgressFile(file)

        List(50) { async { store.update { it.withHint() } } }.awaitAll()

        assertEquals(50, ProgressFile(file).read().stateOf("a").hints)
    }

    @Test
    fun a_broken_file_is_kept_aside() = runTest {
        file.writeText("{not json")

        val store = ProgressFile(file)

        assertEquals(Progress(), store.read())
        assertEquals("{not json", File(folder, "progress.json.broken").readText())
    }

    @Test
    fun clearing_also_deletes_the_file_kept_aside() = runTest {
        file.writeText("{not json")
        val store = ProgressFile(file)
        store.read()

        store.clear()

        assertEquals(false, File(folder, "progress.json.broken").exists())
    }

    @Test
    fun watchers_see_only_finished_writes() = runTest {
        val store = ProgressFile(file)
        store.read()

        store.runOnce(call) {
            store.update { it.withHint() }
            assertEquals(0, store.progress.value.stateOf("a").hints)
            ToolResult.Ok("1")
        }

        assertEquals(1, store.progress.value.stateOf("a").hints)
    }

    @Test
    fun old_receipts_are_dropped() = runTest {
        val store = ProgressFile(file)
        repeat(250) { store.runOnce(call.copy(callId = "c$it")) { ToolResult.Ok("$it") } }

        assertEquals(null, store.find(call.copy(callId = "c0")))
        assertEquals(ToolResult.Ok("249"), store.find(call.copy(callId = "c249")))
        assertTrue(file.length() < 100_000)
    }
}
