package lgtm.core.bugs

data class User(val id: String)

fun interface UserApi {
    suspend fun load(id: String): User
}
