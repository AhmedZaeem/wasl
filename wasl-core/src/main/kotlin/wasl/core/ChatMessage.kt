@file:OptIn(ExperimentalSerializationApi::class)

package wasl.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonObject

@Serializable
@JsonClassDiscriminator("role")
public sealed interface ChatMessage {
    @Serializable
    @SerialName("user")
    public data class User(val content: String) : ChatMessage

    @Serializable
    @SerialName("assistant")
    public data class Assistant(
        val content: String,
        val toolCalls: List<ModelToolCall> = emptyList(),
    ) : ChatMessage

    @Serializable
    @SerialName("tool")
    public data class Tool(
        val toolCallId: String,
        val name: String,
        val content: String,
    ) : ChatMessage
}

@Serializable
public data class ModelToolCall(
    val id: String,
    val name: String,
    val arguments: JsonObject,
)
