package lgtm.core.bugs.fixed

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import lgtm.core.bugs.User
import lgtm.core.bugs.UserApi

class UserCache(private val api: UserApi) {
    private val users = HashMap<String, User>()
    private val mutex = Mutex()

    suspend fun get(id: String): User = mutex.withLock {
        users[id] ?: api.load(id).also { users[id] = it }
    }
}
