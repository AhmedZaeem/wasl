package wasl.android

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadow.api.Shadow

@RunWith(AndroidJUnit4::class)
class WalletBrowserTest {
    private class Heard : SheetEvents {
        val calls = mutableListOf<String>()

        override fun verified(isLinked: Boolean) {
            calls += "verified $isLinked"
        }

        override fun navigated(event: SheetEvent) {
            calls += event.name
        }

        override fun channelReady() = Unit
        override fun message(text: String, from: String?) = Unit
        override fun laidOut(height: Int, hasRoom: Boolean) = Unit
        override fun disconnected() = Unit
        override fun refused() = Unit
    }

    private class OtherTab : SheetBrowser {
        var opens = 0
        var closes = 0

        override fun open(events: SheetEvents): Boolean {
            opens++
            return true
        }

        override fun requestChannel() = false
        override fun post(text: String) = false
        override fun close() {
            closes++
        }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val started = mutableListOf<Intent>()
    private val heard = Heard()
    private val certificate = byteArrayOf(1, 2, 3)
    private val pinned = MessageDigest.getInstance("SHA-256").digest(certificate)

    private fun wallet(certificate: ByteArray = pinned, launch: (Intent) -> Boolean = started::add) =
        WalletBrowser(context, launch, address = { ADDRESS }, certificate = certificate)

    private fun installWallet(takesLinks: Boolean = true) {
        val signing = Shadow.newInstanceOf(SigningInfo::class.java)
        shadowOf(signing).setSignatures(arrayOf(Signature(certificate)))
        shadowOf(signing).setPastSigningCertificates(arrayOf(Signature(certificate)))
        val packages = shadowOf(context.packageManager)
        packages.installPackage(
            PackageInfo().apply {
                packageName = WALLET_PACKAGE
                signingInfo = signing
            },
        )
        val screen = ComponentName(WALLET_PACKAGE, "$WALLET_PACKAGE.Main")
        packages.addActivityIfNotPresent(screen)
        packages.addIntentFilterForActivity(
            screen,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        if (!takesLinks) return
        packages.addIntentFilterForActivity(
            screen,
            IntentFilter(Intent.ACTION_VIEW).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addDataScheme("https")
                addDataAuthority("tensorpass.app", null)
            },
        )
    }

    @Test
    fun `the whole address goes to the wallet alone`() {
        val intent = walletIntent(ADDRESS)

        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("app.tensorpass.aiwallet", intent.`package`)
        assertEquals(
            "https://tensorpass.app/open?url=http%3A%2F%2F127.0.0.1%3A50001%2F%23wasl%3Dsecret",
            intent.dataString,
        )
        assertNull(intent.data?.fragment)
        assertEquals(ADDRESS, intent.data?.getQueryParameter("url"))
    }

    @Test
    fun `the page in the wallet learns which app to go back to`() {
        val address = walletAddress(ADDRESS, "my_app.Name")

        assertEquals("$ADDRESS&app=my_app.Name", address)
        assertEquals(address, walletIntent(address).data?.getQueryParameter("url"))
    }

    @Test
    fun `the wallet opens the page and is taken as linked`() {
        installWallet()

        assertTrue(wallet().open(heard))

        assertEquals(ADDRESS, started.single().data?.getQueryParameter("url"))
        assertEquals(listOf("verified true", "FINISHED"), heard.calls)
    }

    @Test
    fun `a missing wallet gets nothing`() {
        assertFalse(wallet().open(heard))

        assertEquals(emptyList(), started)
        assertEquals(emptyList(), heard.calls)
    }

    @Test
    fun `an app with the wallet's name and another certificate gets nothing`() {
        installWallet()

        assertFalse(wallet(certificate = ByteArray(32)).open(heard))
        assertFalse(WalletBrowser(context, started::add, { ADDRESS }).open(heard))

        assertEquals(emptyList(), started)
    }

    @Test
    fun `an app with the wallet's name is not the wallet`() {
        assertFalse(WalletApp.isInstalled(context))

        installWallet()

        assertFalse(WalletApp.isInstalled(context))
        assertEquals("https://play.google.com/store/apps/details?id=app.tensorpass.aiwallet", WalletApp.STORE_PAGE)
    }

    @Test
    fun `a wallet that takes no links gets nothing`() {
        installWallet(takesLinks = false)

        assertFalse(wallet().open(heard))

        assertEquals(emptyList(), started)
    }

    @Test
    fun `a wallet that does not start is not open`() {
        installWallet()

        assertFalse(wallet { throw ActivityNotFoundException() }.open(heard))
        assertFalse(wallet { false }.open(heard))

        assertEquals(emptyList(), heard.calls)
    }

    @Test
    fun `a page that is there is shown without a second copy`() {
        installWallet()

        assertTrue(wallet().show(isPageThere = true))

        assertEquals(Intent.ACTION_MAIN, started.single().action)
        assertEquals(WALLET_PACKAGE, started.single().component?.packageName)
        assertNull(started.single().data)
    }

    @Test
    fun `a page that never came is asked for again`() {
        installWallet()

        assertTrue(wallet().show(isPageThere = false))

        assertEquals(walletIntent(ADDRESS).data, started.single().data)
    }

    @Test
    fun `an app that took the wallet's place is not shown`() {
        installWallet()

        assertFalse(wallet(certificate = ByteArray(32)).show(isPageThere = false))
        assertFalse(wallet(certificate = ByteArray(32)).show(isPageThere = true))

        assertEquals(emptyList(), started)
    }

    @Test
    fun `the browser tab is used only without the wallet`() {
        val tab = OtherTab()
        val route = WalletFirst(wallet(), tab)

        assertTrue(route.open(heard))
        assertFalse(route.isWallet)
        assertEquals(1, tab.opens)

        installWallet()
        assertTrue(route.open(heard))
        assertTrue(route.isWallet)
        assertEquals(1, tab.opens)

        route.close()
        assertFalse(route.isWallet)
        assertEquals(1, tab.closes)
    }

    private companion object {
        const val ADDRESS = "http://127.0.0.1:50001/#wasl=secret"
    }
}
