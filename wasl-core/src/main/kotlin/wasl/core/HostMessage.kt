@file:OptIn(ExperimentalSerializationApi::class)

package wasl.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
@JsonClassDiscriminator("type")
public sealed interface HostMessage {
    public val epoch: String

    @Serializable
    @SerialName("init")
    public data class Init(
        override val epoch: String,
        val model: String? = null,
        val siteKey: String? = null,
        val linkHosts: List<String> = emptyList(),
        val system: String? = null,
        val tools: List<WireTool>? = null,
    ) : HostMessage

    @Serializable
    @SerialName("ask")
    public data class Ask(
        override val epoch: String,
        val turnId: TurnId,
        val system: String,
        val history: List<ChatMessage>,
        val userText: String,
        val tools: List<WireTool>,
    ) : HostMessage

    @Serializable
    @SerialName("reply")
    public data class Reply(
        override val epoch: String,
        val id: Long,
        val ok: Boolean,
        val value: JsonElement? = null,
        val error: WireError? = null,
    ) : HostMessage

    @Serializable
    @SerialName("stop")
    public data class Stop(override val epoch: String, val turnId: TurnId) : HostMessage

    @Serializable
    @SerialName("signIn")
    public data class SignIn(override val epoch: String, val account: String) : HostMessage

    @Serializable
    @SerialName("cancelSignIn")
    public data class CancelSignIn(override val epoch: String) : HostMessage

    @Serializable
    @SerialName("signOut")
    public data class SignOut(override val epoch: String) : HostMessage

    @Serializable
    @SerialName("ping")
    public data class Ping(override val epoch: String, val id: Long) : HostMessage

    @Serializable
    @SerialName("resumed")
    public data class Resumed(override val epoch: String) : HostMessage
}

@Serializable
public data class WireError(val code: String, val message: String)

@Serializable
public data class WireTool(
    val name: String,
    val title: String,
    val description: String,
    val inputSchema: JsonObject,
    val annotations: Annotations,
) {
    @Serializable
    public data class Annotations(val readOnlyHint: Boolean)

    public companion object {
        public fun of(spec: ToolSpec): WireTool = WireTool(
            name = spec.name,
            title = spec.title,
            description = spec.description,
            inputSchema = spec.inputSchema,
            annotations = Annotations(readOnlyHint = spec.effect == Effect.READ),
        )
    }
}
