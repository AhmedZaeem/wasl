package lgtm.core

import java.time.LocalDate
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import wasl.core.AiEngine
import wasl.core.ScriptStep
import wasl.core.ScriptedAiEngine
import wasl.core.ToolHost
import wasl.core.TurnEvent
import wasl.core.TurnRequest

public data class DemoTurn(val question: String, val steps: List<ScriptStep>)

public class DemoEngine(
    private val tools: ToolHost,
    private val language: Language,
    private val wordDelayMs: Long = 40,
    private val turns: () -> List<DemoTurn>,
) : AiEngine by ScriptedAiEngine(tools, emptyList()) {
    private var offered = emptyList<DemoTurn>()

    public fun offer(): List<String> {
        offered = turns()
        return offered.map { it.question }
    }

    override fun ask(request: TurnRequest): Flow<TurnEvent> {
        val steps = (offered + turns()).firstOrNull { it.question == request.userText }?.steps
            ?: listOf(
                ScriptStep.Say(
                    language.pick(
                        "This is the demo, so I only know the questions below. What you wrote is saved.",
                        "هاد وضع العرض، فبعرف بس الأسئلة اللي تحت. اللي كتبته محفوظ.",
                    ),
                ),
            )
        return ScriptedAiEngine(tools, listOf(steps), wordDelayMs).ask(request)
    }
}

public fun demoTurns(
    challenge: Challenge,
    progress: Progress,
    pack: ChallengePack,
    language: Language,
    today: LocalDate,
): List<DemoTurn> {
    val state = progress.stateOf(challenge.id)
    val talk = if (challenge.kind == ChallengeKind.DESIGN) design(challenge, state, language) else review(state, language)
    return talk + listOfNotNull(planChange(progress.plan, pack, language, today))
}

private fun review(state: ReviewState, language: Language): List<DemoTurn> = listOfNotNull(
    DemoTurn(
        language.pick("Give me a hint", "عطيني تلميح"),
        listOf(
            call("get_hint"),
            ScriptStep.Say(
                language.pick(
                    "Try the hint on a real example, step by step. Then pick the lines that surprise you.",
                    "جرّب التلميح على مثال حقيقي خطوة خطوة، وبعدين اختار السطور اللي فاجأتك.",
                ),
            ),
        ),
    ).takeIf { !state.isFinished && state.hints < Hints.MAX },
    DemoTurn(
        language.pick("Explain the answer", "اشرحلي الحل"),
        listOf(
            call("reveal_issue"),
            ScriptStep.Say(
                language.pick(
                    "The card has the lines and the reason. How would you test that the fix works?",
                    "الكرت فيه السطور والسبب. كيف بتختبر إن التصليح زابط؟",
                ),
            ),
        ),
    ).takeIf { state.mayReveal && !state.isRevealed },
)

private fun design(challenge: Challenge, state: ReviewState, language: Language): List<DemoTurn> {
    if (state.isFinished) return emptyList()
    return demoAnswers(language).filter { (point, _) ->
        point !in state.points && challenge.rubric.any { it.id == point }
    }.map { (point, answer) ->
        val args = buildJsonObject {
            put("point_id", point)
            put("quote", answer)
        }
        DemoTurn(
            answer,
            listOf(
                ScriptStep.Call("mark_point", args),
                ScriptStep.Say(
                    language.pick(
                        "That point counts. What else can go wrong between the phone and the server?",
                        "هاي النقطة انحسبت. شو كمان ممكن يخرب بين التلفون والسيرفر؟",
                    ),
                ),
            ),
        )
    }
}

private fun demoAnswers(language: Language): List<Pair<String, String>> = listOf(
    "saved_first" to language.pick(
        "I save the comment on the phone before sending it",
        "بحفظ التعليق عالتلفون قبل ما أبعته",
    ),
    "own_id" to language.pick(
        "The phone gives every comment its own id, so the server ignores repeats",
        "التلفون بيعطي كل تعليق رقم خاص، فالسيرفر بيتجاهل المكرر",
    ),
    "retry" to language.pick(
        "A background job sends again when the network is back",
        "شغل بالخلفية بيرجع يبعت لما يرجع النت",
    ),
    "shown_state" to language.pick(
        "Waiting comments show a small clock",
        "التعليقات اللي بتستنى عليها ساعة صغيرة",
    ),
)

private fun planChange(plan: WeekPlan?, pack: ChallengePack, language: Language, today: LocalDate): DemoTurn? {
    val day = plan?.days?.firstOrNull { it.date > today } ?: return null
    val other = pack.challenges.firstOrNull { it.skill != day.skill } ?: return null
    val args = buildJsonObject {
        putJsonArray("changes") {
            addJsonObject {
                put("day", day.date.toString())
                put("skill", other.skill)
                put("level", other.level)
            }
        }
        put("reason", language.pick("More ${other.skill} this week", "زيادة ${other.skill} هالأسبوع"))
    }
    return DemoTurn(
        language.pick("Put ${other.skill} in my next day", "حط ${other.skill} باليوم الجاي"),
        listOf(
            ScriptStep.Call(
                "change_plan",
                args,
                ifDeclined = listOf(
                    ScriptStep.Say(language.pick("Fine, the plan stays as it was.", "تمام، الخطة بتضل زي ما هي.")),
                ),
            ),
            ScriptStep.Say(language.pick("Done. The week plan has changed.", "تم. خطة الأسبوع تغيّرت.")),
        ),
    )
}

private fun call(name: String) = ScriptStep.Call(name, JsonObject(emptyMap()))
