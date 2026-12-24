package lgtm.core.bugs.broken

import java.util.concurrent.ConcurrentHashMap
import lgtm.core.bugs.User
import lgtm.core.bugs.UserApi

class UserCache(private val api: UserApi) {
    private val users = ConcurrentHashMap<String, User>()

    suspend fun get(id: String): User {
        if (!users.containsKey(id)) {
            users[id] = api.load(id)
        }
        return users.getValue(id)
    }
}
