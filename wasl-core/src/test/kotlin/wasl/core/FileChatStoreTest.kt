package wasl.core

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.jupiter.api.io.TempDir

class FileChatStoreTest {
    @TempDir
    lateinit var folder: File

    private val file get() = File(folder, "chats/main.json")
    private val talk = listOf(
        ChatMessage.User("hi"),
        ChatMessage.Assistant("", listOf(ModelToolCall("1", "a", JsonObject(emptyMap())))),
        ChatMessage.Tool("1", "a", "ok"),
        ChatMessage.Assistant("مرحبا"),
    )

    @Test
    fun a_chat_comes_back_as_it_was() = runTest {
        FileChatStore(file).save(talk)

        assertEquals(talk, FileChatStore(file).load())
    }

    @Test
    fun an_empty_chat_leaves_no_file() = runTest {
        val store = FileChatStore(file)
        assertEquals(emptyList(), store.load())
        store.save(talk)
        store.save(emptyList())

        assertFalse(file.exists())
    }

    @Test
    fun a_broken_file_is_set_aside() = runTest {
        file.parentFile.mkdirs()
        file.writeText("{")

        assertEquals(emptyList(), FileChatStore(file).load())
        assertTrue(File(file.path + ".broken").exists())
    }
}
