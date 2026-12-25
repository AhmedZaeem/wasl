package wasl.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

class ToolBuilderTest {
    @Serializable
    private data class Expense(val name: String, val amount: Double)

    private class NotSerializable

    private fun json(text: String): JsonObject = Json.parseToJsonElement(text).jsonObject

    private val added = mutableListOf<String>()

    private val add = tool("add_expense", "Adds an expense.") {
        val name = text("name", "What it was for", maxLength = 10)
        val amount = number("amount", "How much", 0.0..1_000.0)
        val count = integer("count", "How many", 1..9).optional()
        val kind = choice("kind", "The kind", listOf("food", "travel")).optional()
        run { args -> added += "${args[name]} ${args[amount]} ${args[count]} ${args[kind]}" }
    }

    @Test
    fun the_schema_says_what_the_parameters_accept() {
        assertEquals(
            json(
                """{"type":"object","properties":{
                    "name":{"type":"string","description":"What it was for","maxLength":10},
                    "amount":{"type":"number","description":"How much","minimum":0.0,"maximum":1000.0},
                    "count":{"type":"integer","description":"How many","minimum":1,"maximum":9},
                    "kind":{"type":"string","description":"The kind","enum":["food","travel"]}
                },"required":["name","amount"],"additionalProperties":false}""",
            ),
            add.spec.inputSchema,
        )
    }

    @Test
    fun a_tool_asks_first_unless_it_says_otherwise() {
        assertEquals(Effect.WRITE, add.spec.effect)
        assertEquals("Add expense", add.spec.title)
        assertEquals(Effect.READ, tool("a", "b") { effect = Effect.READ; run { "x" } }.spec.effect)
    }

    @Test
    fun arguments_arrive_with_their_types() = runTest {
        add.run(json("""{"name":" Lunch ","amount":12,"count":2.0,"kind":null}"""))

        assertEquals(listOf("Lunch 12.0 2 null"), added)
    }

    @Test
    fun wrong_arguments_are_refused_before_the_card_and_before_the_run() = runTest {
        val wrong = listOf(
            """{"amount":1}""",
            """{"name":"","amount":1}""",
            """{"name":"a name that is long","amount":1}""",
            """{"name":"a","amount":"1"}""",
            """{"name":"a","amount":-1}""",
            """{"name":"a","amount":1,"count":10}""",
            """{"name":"a","amount":1,"count":1.5}""",
            """{"name":"a","amount":1,"kind":"rent"}""",
            """{"name":"a","amount":1,"hidden":true}""",
        )
        for (args in wrong) {
            assertEquals("bad_args", assertFailsWith<ToolInputError> { add.preview(json(args)) }.code, args)
            assertEquals("bad_args", assertFailsWith<ToolInputError> { add.run(json(args)) }.code, args)
        }
        assertEquals(emptyList(), added)
    }

    @Test
    fun the_card_lists_the_given_arguments_by_default() = runTest {
        assertEquals(
            ApprovalCard("Add expense", listOf(CardRow("Name", null, "Lunch"), CardRow("Amount", null, "12.5"))),
            add.preview(json("""{"name":"Lunch","amount":12.50}""")),
        )
    }

    @Test
    fun a_card_writes_numbers_without_needless_zeros() = runTest {
        val price = tool("set_price", "Sets a price.") {
            card {
                change("Price", 3.50, 12.0)
                row("Large", 12_000_000.0)
            }
            run { }
        }

        assertEquals(
            listOf(CardRow("Price", "3.5", "12"), CardRow("Large", null, "12000000")),
            price.preview(json("{}")).rows,
        )
    }

    @Test
    fun a_custom_card_replaces_the_default_one() = runTest {
        val rename = tool("rename", "Renames the list.") {
            irreversible = true
            val name = text("name", "The new name")
            card { args ->
                title = "Rename the list"
                change("Name", "Old", args[name])
            }
            run { }
        }

        assertEquals(
            ApprovalCard("Rename the list", listOf(CardRow("Name", "Old", "New")), irreversible = true),
            rename.preview(json("""{"name":"New"}""")),
        )
    }

    @Test
    fun results_become_json() = runTest {
        suspend fun resultOf(build: ToolBuilder.() -> Unit) = tool("a", "b", build).run(json("{}")).toString()

        assertEquals("\"text\"", resultOf { run { "text" } })
        assertEquals("3", resultOf { run { 3 } })
        assertEquals("""{"ok":true}""", resultOf { run { } })
        assertEquals("""[{"name":"Lunch","amount":12.0}]""", resultOf { run { listOf(Expense("Lunch", 12.0)) } })
        assertEquals("""{"a":1}""", resultOf { run { JsonObject(mapOf("a" to JsonPrimitive(1))) } })
        assertEquals("null", resultOf { run { null as String? } })
    }

    @Test
    fun a_mistake_in_the_definition_shows_at_once() {
        assertFailsWith<IllegalArgumentException> { tool("add expense", "b") { run { } } }
        assertFailsWith<IllegalArgumentException> { tool("a", "b") { } }
        assertFailsWith<IllegalArgumentException> { tool("a", "b") { run { NotSerializable() } } }
        assertFailsWith<IllegalArgumentException> {
            tool("a", "b") {
                text("x", "one")
                text("x", "two")
                run { }
            }
        }
    }

    @Test
    fun lists_flags_and_raw_json_are_read() = runTest {
        val seen = mutableListOf<Any?>()
        val tool = tool("a", "b") {
            val tags = texts("tags", "Tags", maxItems = 2)
            val on = flag("on", "On")
            val raw = json("raw", json("""{"type":"object"}"""))
            run { args ->
                seen.addAll(args[tags])
                seen += args[on]
                seen += args[raw].toString()
                seen += args.json.size
            }
        }

        tool.run(json("""{"tags":["x","y"],"on":true,"raw":{"b":1}}"""))

        assertEquals(listOf<Any?>("x", "y", true, """{"b":1}""", 3), seen)
        assertFailsWith<ToolInputError> { tool.run(json("""{"tags":["x","y","z"],"on":true,"raw":{}}""")) }
        assertFailsWith<ToolInputError> { tool.run(json("""{"tags":[1],"on":true,"raw":{}}""")) }
    }

    @Test
    fun a_tool_can_refuse_with_its_own_reason() = runTest {
        val tool = tool("a", "b") { run<String> { toolError("The list is locked.") } }

        val error = assertFailsWith<ToolInputError> { tool.run(json("{}")) }

        assertEquals("refused", error.code)
        assertEquals("The list is locked.", error.message)
        assertNull(error.cause)
    }
}
