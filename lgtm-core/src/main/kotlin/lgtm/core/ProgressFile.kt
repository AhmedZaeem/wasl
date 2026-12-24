package lgtm.core

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import wasl.core.ReceiptStore
import wasl.core.ToolCall
import wasl.core.ToolErrors
import wasl.core.ToolResult

public class ProgressFile(private val file: File) : ProgressStore, ReceiptStore {
    private val mutex = Mutex()
    private val broken = File(file.path + ".broken").toPath()
    private var saved: Saved? = null
    private val shown = MutableStateFlow(Progress())

    override val progress: StateFlow<Progress> = shown.asStateFlow()

    override suspend fun read(): Progress = draft()?.progress ?: mutex.withLock { load().progress }

    override suspend fun update(change: (Progress) -> Progress): Progress {
        val draft = draft()
        if (draft != null) {
            draft.progress = change(draft.progress)
            return draft.progress
        }
        return mutex.withLock {
            val before = load()
            val after = before.copy(progress = change(before.progress))
            if (after != before) save(after)
            after.progress
        }
    }

    override suspend fun clear(): Unit = mutex.withLock {
        save(Saved())
        withContext(Dispatchers.IO) { Files.deleteIfExists(broken) }
    }

    override suspend fun find(call: ToolCall): ToolResult? = mutex.withLock { load().resultOf(call) }

    override suspend fun runOnce(call: ToolCall, block: suspend () -> ToolResult): ToolResult = mutex.withLock {
        val before = load()
        before.resultOf(call) ?: run {
            val draft = Draft(this, before.progress)
            val result = withContext(draft) { block() }
            if (result is ToolResult.Ok) {
                val receipt = Receipt(call.turnId.value, call.callId, call.name, call.args, result.json)
                save(Saved(draft.progress, (before.receipts + receipt).takeLast(KEPT_RECEIPTS)))
            }
            result
        }
    }

    private suspend fun draft(): Draft? = currentCoroutineContext()[Draft]?.takeIf { it.owner === this }

    private suspend fun load(): Saved = saved ?: withContext(Dispatchers.IO) { readFile() }.also {
        saved = it
        shown.value = it.progress
    }

    private fun readFile(): Saved {
        if (!file.exists()) return Saved()
        return try {
            json.decodeFromString<Saved>(file.readText())
        } catch (_: SerializationException) {
            setAside()
        } catch (_: IllegalArgumentException) {
            setAside()
        }
    }

    private fun setAside(): Saved {
        Files.move(file.toPath(), broken, REPLACE_EXISTING)
        return Saved()
    }

    private suspend fun save(next: Saved): Unit = withContext(NonCancellable) {
        withContext(Dispatchers.IO) {
            val draft = File(file.path + ".new")
            FileOutputStream(draft).use {
                it.write(json.encodeToString(next).toByteArray())
                it.fd.sync()
            }
            Files.move(draft.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        }
        saved = next
        shown.value = next.progress
    }

    private class Draft(val owner: ProgressFile, var progress: Progress) : AbstractCoroutineContextElement(Draft) {
        companion object : CoroutineContext.Key<Draft>
    }

    @Serializable
    private data class Receipt(
        val turnId: String,
        val callId: String,
        val name: String,
        val args: JsonObject,
        val result: String,
    )

    @Serializable
    private data class Saved(val progress: Progress = Progress(), val receipts: List<Receipt> = emptyList()) {
        fun resultOf(call: ToolCall): ToolResult? {
            val receipt = receipts.find { it.turnId == call.turnId.value && it.callId == call.callId } ?: return null
            val isSame = receipt.name == call.name && receipt.args == call.args
            return if (isSame) ToolResult.Ok(receipt.result) else ToolErrors.notApproved
        }
    }

    private companion object {
        const val KEPT_RECEIPTS = 200
        val json = Json { ignoreUnknownKeys = true }
    }
}
