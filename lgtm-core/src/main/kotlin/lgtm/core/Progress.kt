package lgtm.core

import java.time.LocalDate
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import wasl.core.ChatMessage

public typealias Day = @Serializable(DaySerializer::class) LocalDate

public object DaySerializer : KSerializer<LocalDate> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("lgtm.Day", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate): Unit = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = LocalDate.parse(decoder.decodeString())
}

@Serializable
public data class Attempt(
    val challengeId: String,
    val skill: String,
    val day: Day,
    val score: Int,
    val revealed: Boolean,
)

@Serializable
public data class ReviewState(
    val wrong: Int = 0,
    val hints: Int = 0,
    val gaveUp: Boolean = false,
    val isSolved: Boolean = false,
    val isRevealed: Boolean = false,
    val finishedOn: Day? = null,
    val answer: String = "",
    val points: Map<String, String> = emptyMap(),
    val messages: List<ChatMessage> = emptyList(),
) {
    val isFinished: Boolean get() = finishedOn != null
    val mayReveal: Boolean get() = isFinished || gaveUp || wrong >= TRIES_BEFORE_REVEAL
}

@Serializable
public data class PlanDay(val date: Day, val skill: String, val level: Int, val challengeId: String)

@Serializable
public data class WeekPlan(val days: List<PlanDay>)

@Serializable
public data class Progress(
    val reviews: Map<String, ReviewState> = emptyMap(),
    val results: List<Attempt> = emptyList(),
    val plan: WeekPlan? = null,
    val own: List<OwnChallenge> = emptyList(),
    val snippets: List<Snippet> = emptyList(),
    val coach: List<ChatMessage> = emptyList(),
    val isWelcomed: Boolean = false,
) {
    public fun stateOf(challengeId: String): ReviewState = reviews[challengeId] ?: ReviewState()

    public fun with(challengeId: String, state: ReviewState): Progress =
        copy(reviews = reviews + (challengeId to state))
}

public fun skillLevels(results: List<Attempt>): Map<String, Int> = results
    .groupBy { it.skill }
    .mapValues { (_, attempts) -> attempts.takeLast(RESULTS_THAT_COUNT).map { it.score }.average().toInt() }

public fun streak(results: List<Attempt>, today: LocalDate): Int {
    val days = results.map { it.day }.toSet()
    val last = if (today in days) today else today.minusDays(1)
    return generateSequence(last) { it.minusDays(1) }.takeWhile { it in days }.count()
}

private const val TRIES_BEFORE_REVEAL = 2
private const val RESULTS_THAT_COUNT = 5
