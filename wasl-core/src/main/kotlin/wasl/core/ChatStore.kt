package wasl.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

public interface ChatStore {
    public suspend fun load(): List<ChatMessage>
    public suspend fun save(messages: List<ChatMessage>)
}

public class FileChatStore(private val file: File) : ChatStore {
    private val mutex = Mutex()

    override suspend fun load(): List<ChatMessage> = onDisk {
        if (!file.exists()) return@onDisk emptyList()
        try {
            json.decodeFromString<List<ChatMessage>>(file.readText())
        } catch (_: IllegalArgumentException) {
            Files.move(file.toPath(), File(file.path + ".broken").toPath(), REPLACE_EXISTING)
            emptyList()
        }
    }

    override suspend fun save(messages: List<ChatMessage>): Unit = onDisk {
        if (messages.isEmpty()) {
            Files.deleteIfExists(file.toPath())
            return@onDisk
        }
        file.absoluteFile.parentFile?.mkdirs()
        val draft = File(file.path + ".new")
        FileOutputStream(draft).use {
            it.write(json.encodeToString(messages).toByteArray())
            it.fd.sync()
        }
        Files.move(draft.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private suspend fun <T> onDisk(action: () -> T): T = mutex.withLock { withContext(Dispatchers.IO) { action() } }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

internal fun List<ChatMessage>.lastQuestions(count: Int): List<ChatMessage> {
    val questions = indices.filter { this[it] is ChatMessage.User }
    return if (questions.size <= count) this else drop(questions[questions.size - count])
}
