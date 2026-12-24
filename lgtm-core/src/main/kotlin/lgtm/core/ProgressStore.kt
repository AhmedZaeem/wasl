package lgtm.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

public interface ProgressStore {
    public val progress: StateFlow<Progress>
    public suspend fun read(): Progress
    public suspend fun update(change: (Progress) -> Progress): Progress
    public suspend fun clear()
}

public class MemoryProgressStore : ProgressStore {
    private val current = MutableStateFlow(Progress())

    override val progress: StateFlow<Progress> = current.asStateFlow()

    override suspend fun read(): Progress = current.value

    override suspend fun update(change: (Progress) -> Progress): Progress = current.updateAndGet(change)

    override suspend fun clear() {
        current.value = Progress()
    }
}
