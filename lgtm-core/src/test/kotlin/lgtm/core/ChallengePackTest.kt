package lgtm.core

import java.io.File
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import lgtm.core.bugs.User
import lgtm.core.bugs.UserApi
import lgtm.core.bugs.broken.Cart as BrokenCart
import lgtm.core.bugs.broken.Pager as BrokenPager
import lgtm.core.bugs.broken.UserCache as BrokenUserCache
import lgtm.core.bugs.broken.retry as brokenRetry
import lgtm.core.bugs.fixed.Cart as FixedCart
import lgtm.core.bugs.fixed.Pager as FixedPager
import lgtm.core.bugs.fixed.UserCache as FixedUserCache
import lgtm.core.bugs.fixed.retry as fixedRetry

class ChallengePackTest {
    private val pack = ChallengePack.builtIn()

    @Test
    fun every_issue_line_exists() {
        for (challenge in pack.challenges.filter { it.kind != ChallengeKind.DESIGN }) {
            val issue = checkNotNull(challenge.issue, { challenge.id })
            assertTrue(issue.lines.first >= 1 && issue.lines.last <= challenge.lines.size, challenge.id)
            assertTrue(issue.lines.count() in 1..Grader.MAX_PICKED, challenge.id)
            assertEquals(Hints.MAX, issue.hints.size, challenge.id)
        }
    }

    @Test
    fun ids_are_unique() {
        assertEquals(pack.challenges.size, pack.challenges.map { it.id }.toSet().size)
        assertFailsWith<IllegalArgumentException> { ChallengePack(pack.challenges + pack.challenges.first()) }
    }

    @Test
    fun the_design_briefs_are_translated() {
        for (challenge in ChallengePack.builtIn(Language.AR).challenges.filter { it.kind == ChallengeKind.DESIGN }) {
            assertTrue(challenge.lines.all { line -> line.any { it in '\u0600'..'\u06FF' } }, challenge.id)
        }
    }

    @Test
    fun there_are_twelve_in_every_skill() {
        assertEquals(12, pack.challenges.size)
        assertEquals(setOf("kotlin", "coroutines", "compose", "sql", "design"), pack.skills.toSet())
    }

    @Test
    fun no_links_in_code() {
        pack.challenges.forEach { assertFalse("://" in it.code, it.id) }
    }

    @Test
    fun has_each_kind_and_a_rubric_for_design() {
        assertEquals(ChallengeKind.entries.toSet(), pack.challenges.map { it.kind }.toSet())
        for (challenge in pack.challenges.filter { it.kind == ChallengeKind.DESIGN }) {
            assertTrue(challenge.rubric.size >= 3, challenge.id)
            assertEquals(null, challenge.issue)
        }
    }

    @Test
    fun the_code_that_was_tested_is_the_code_that_is_shown() {
        val sources = mapOf(
            "page-offset" to "Pager.kt",
            "cancel-swallowed" to "Retry.kt",
            "double-money" to "Cart.kt",
            "double-load" to "UserCache.kt",
        )
        for ((id, file) in sources) {
            val source = File("src/test/kotlin/lgtm/core/bugs/broken/$file").readText()
            assertEquals(source.trim().lines().dropWhile { !it.startsWith("class ") && !it.startsWith("suspend ") }.joinToString("\n"), pack.find(id).code, id)
        }
    }

    @Test
    fun every_bug_has_a_test_that_runs_it() {
        val runHere = setOf("page-offset", "double-money", "double-load", "lost-users")
        val runWithCompose = setOf("moving-state")

        assertEquals(runHere + runWithCompose, pack.challenges.filter { it.kind == ChallengeKind.BUG }.map { it.id }.toSet())
    }

    @Test
    fun the_pager_loses_its_first_page() {
        val items = (1..5).toList()

        assertEquals(listOf(3, 4, 5), BrokenPager(items, 2).all())
        assertEquals(items, FixedPager(items, 2).all())
    }

    @Test
    fun the_cart_refuses_the_exact_amount() {
        val broken = BrokenCart().apply { add(0.1); add(0.2) }
        val fixed = FixedCart().apply { add(10); add(20) }

        assertFalse(broken.isPaid(0.3))
        assertTrue(fixed.isPaid(30))
    }

    @Test
    fun the_cache_loads_one_user_twice() = runTest {
        suspend fun loadsOf(get: (UserApi) -> suspend (String) -> User): Int {
            var loads = 0
            val ask = get { id ->
                loads++
                yield()
                User(id)
            }
            coroutineScope { (1..2).map { async { ask("a") } }.awaitAll() }
            return loads
        }

        assertEquals(2, loadsOf { BrokenUserCache(it)::get })
        assertEquals(1, loadsOf { FixedUserCache(it)::get })
    }

    @Test
    fun the_report_loses_users_without_paid_orders() {
        val broken = pack.find("lost-users").code
        val fixed = broken.replace("= users.id\nWHERE", "= users.id AND")

        DriverManager.getConnection("jdbc:sqlite::memory:").use { db ->
            fun names(sql: String): List<String> = db.createStatement().use { statement ->
                statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(rows.getString("name")) } }
            }
            db.createStatement().use {
                it.executeUpdate("CREATE TABLE users (id INTEGER, name TEXT)")
                it.executeUpdate("CREATE TABLE orders (user_id INTEGER, total INTEGER, status TEXT)")
                it.executeUpdate("INSERT INTO users VALUES (1, 'Amal'), (2, 'Basel')")
                it.executeUpdate("INSERT INTO orders VALUES (1, 30, 'paid')")
            }

            assertEquals(listOf("Amal"), names(broken))
            assertEquals(listOf("Amal", "Basel"), names(fixed))
        }
    }

    @Test
    fun the_retry_challenge_really_hides_cancellation() = runTest {
        var brokenReturned = false
        var fixedReturned = false
        val broken = launch(start = CoroutineStart.UNDISPATCHED) {
            brokenRetry(3) { awaitCancellation() }
            brokenReturned = true
        }
        val fixed = launch(start = CoroutineStart.UNDISPATCHED) {
            fixedRetry(3) { awaitCancellation() }
            fixedReturned = true
        }

        broken.cancelAndJoin()
        fixed.cancelAndJoin()

        assertTrue(brokenReturned)
        assertFalse(fixedReturned)
    }
}
