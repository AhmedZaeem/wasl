@file:OptIn(ExperimentalSerializationApi::class)

package wasl.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonObject

@Serializable
@JsonClassDiscriminator("type")
public sealed interface PageMessage {
    public val epoch: String?

    @Serializable
    @SerialName("ready")
    public data class Ready(
        val sdk: String,
        val webview: String,
        override val epoch: String? = null,
    ) : PageMessage

    @Serializable
    @SerialName("state")
    public data class State(
        override val epoch: String,
        val status: String,
        val provider: String? = null,
        val model: String? = null,
        val account: String? = null,
        val failure: String? = null,
        val keyPage: String? = null,
        val walletHost: String? = null,
    ) : PageMessage

    @Serializable
    @SerialName("delta")
    public data class Delta(
        override val epoch: String,
        val turnId: TurnId,
        val seq: Int,
        val text: String,
    ) : PageMessage

    @Serializable
    @SerialName("toolStarted")
    public data class ToolStarted(
        override val epoch: String,
        val turnId: TurnId,
        val callId: String,
        val name: String,
        val args: JsonObject,
    ) : PageMessage

    @Serializable
    @SerialName("approvalAsk")
    public data class ApprovalAsk(
        override val epoch: String,
        val id: Long,
        val turnId: TurnId,
        val callId: String,
        val name: String,
        val args: JsonObject,
    ) : PageMessage

    @Serializable
    @SerialName("toolCall")
    public data class ToolRequest(
        override val epoch: String,
        val id: Long,
        val turnId: TurnId,
        val callId: String,
        val name: String,
        val args: JsonObject,
    ) : PageMessage

    @Serializable
    @SerialName("cancel")
    public data class Cancel(
        override val epoch: String,
        val id: Long,
    ) : PageMessage

    @Serializable
    @SerialName("done")
    public data class Done(
        override val epoch: String,
        val turnId: TurnId,
        val lastSeq: Int,
        val added: List<ChatMessage>,
    ) : PageMessage

    @Serializable
    @SerialName("failed")
    public data class Failed(
        override val epoch: String,
        val turnId: TurnId,
        val code: String,
        val message: String,
    ) : PageMessage

    @Serializable
    @SerialName("pong")
    public data class Pong(
        override val epoch: String,
        val id: Long,
    ) : PageMessage
}
