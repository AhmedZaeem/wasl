@file:OptIn(ExperimentalCoroutinesApi::class)

package wasl.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import wasl.core.LoopbackEvents

class LocalTabBrowserTest {
    private class FakeServer(number: Int, val events: LoopbackEvents) : PageServer {
        override val origin = "http://127.0.0.1:5000$number"
        override val token = "token$number"
        var isClosed = false
        val posted = mutableListOf<String>()

        override fun post(text: String) = posted.add(text)

        override fun close() {
            isClosed = true
        }
    }

    private class FakeTab : SheetBrowser {
        var opens = 0

        override fun open(events: SheetEvents): Boolean {
            opens++
            return true
        }

        override fun requestChannel() = false
        override fun post(text: String) = false
        override fun close() = Unit
    }

    private class Heard : SheetEvents {
        val calls = mutableListOf<String>()

        override fun verified(isLinked: Boolean) = Unit
        override fun navigated(event: SheetEvent) {
            calls += event.name
        }

        override fun channelReady() {
            calls += "ready"
        }

        override fun message(text: String, from: String?) {
            calls += "$text from $from"
        }

        override fun laidOut(height: Int, hasRoom: Boolean) = Unit
        override fun disconnected() {
            calls += "disconnected"
        }

        override fun refused() = Unit
    }

    private class Local(test: TestScope, var isWallet: Boolean = false) {
        val servers = mutableListOf<FakeServer>()
        val heard = Heard()
        val browser = LocalTabBrowser(FakeTab(), test.backgroundScope, hearsPage = { isWallet }) { events ->
            FakeServer(servers.size + 1, events).also { servers += it }
        }
    }

    @Test
    fun the_address_carries_the_token_and_messages_go_both_ways() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)

        assertEquals("http://127.0.0.1:50001/#wasl=token1", local.browser.address)
        local.servers.single().events.opened()
        local.servers.single().events.message("hi")
        runCurrent()
        assertEquals(true, local.browser.requestChannel())
        assertEquals(true, local.browser.post("hello"))

        assertEquals(listOf("ready", "hi from null"), local.heard.calls)
        assertEquals(listOf("hello"), local.servers.single().posted)
    }

    @Test
    fun a_socket_that_comes_back_in_time_is_not_a_loss() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)
        val events = local.servers.single().events
        events.opened()

        events.closed()
        advanceTimeBy(4_000)
        events.opened()
        advanceTimeBy(60_000)

        assertEquals(listOf("ready", "ready"), local.heard.calls)
    }

    @Test
    fun a_socket_that_stays_away_is_a_loss() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)
        local.servers.single().events.opened()

        local.servers.single().events.closed()
        advanceTimeBy(5_001)

        assertEquals(listOf("ready", "disconnected"), local.heard.calls)
    }

    @Test
    fun each_tab_gets_a_new_server_and_a_closed_one_keeps_none() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)
        local.browser.close()
        assertEquals(true, local.servers.single().isClosed)

        local.browser.open(local.heard)
        assertEquals("http://127.0.0.1:50002/#wasl=token2", local.browser.address)

        local.browser.open(local.heard)
        assertEquals(true, local.servers[1].isClosed)
        assertEquals("http://127.0.0.1:50003/#wasl=token3", local.browser.address)
    }

    @Test
    fun nothing_is_heard_from_a_closed_tab_or_an_old_server() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)
        local.browser.open(local.heard)
        local.servers.first().events.message("old")
        local.browser.close()
        local.servers.last().events.message("late")
        runCurrent()

        assertEquals(emptyList(), local.heard.calls)
    }

    @Test
    fun a_closed_tab_takes_no_messages() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)

        local.browser.close()

        assertEquals(false, local.browser.post("x"))
        assertEquals(null, local.browser.origin)
    }

    @Test
    fun the_page_in_the_wallet_says_when_it_is_shown() = runTest {
        val local = Local(this, isWallet = true)
        local.browser.open(local.heard)
        val events = local.servers.single().events

        events.visible(true)
        events.visible(false)
        runCurrent()

        assertEquals(listOf("SHOWN", "HIDDEN"), local.heard.calls)
    }

    @Test
    fun a_browser_tab_keeps_its_own_word_on_when_it_is_shown() = runTest {
        val local = Local(this)
        local.browser.open(local.heard)

        local.servers.single().events.visible(true)
        runCurrent()

        assertEquals(emptyList(), local.heard.calls)
    }

    @Test
    fun a_page_lost_in_the_wallet_is_no_longer_shown() = runTest {
        val local = Local(this, isWallet = true)
        local.browser.open(local.heard)
        val events = local.servers.single().events
        events.opened()
        events.visible(true)

        events.closed()
        advanceTimeBy(5_001)

        assertEquals(listOf("ready", "SHOWN", "HIDDEN", "disconnected"), local.heard.calls)
    }

    @Test
    fun a_page_is_there_from_its_proof_until_it_is_lost() = runTest {
        val local = Local(this, isWallet = true)
        local.browser.open(local.heard)
        assertEquals(false, local.browser.isPageThere)

        local.servers.single().events.opened()
        runCurrent()
        assertEquals(true, local.browser.isPageThere)

        local.servers.single().events.closed()
        advanceTimeBy(5_001)
        assertEquals(false, local.browser.isPageThere)

        local.browser.open(local.heard)
        assertEquals(false, local.browser.isPageThere)
    }
}
