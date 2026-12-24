package wasl.android

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.net.toUri
import java.security.MessageDigest

internal const val WALLET_PACKAGE = "app.tensorpass.aiwallet"
private const val WALLET_CERTIFICATE = "3441bbcf11efe63c7392e68782cd64ec3928e2364461f8a6cf65ba1616d7c8f1"

public object WalletApp {
    public const val STORE_PAGE: String = "https://play.google.com/store/apps/details?id=$WALLET_PACKAGE"

    public fun isInstalled(context: Context): Boolean =
        isSignedWith(WALLET_CERTIFICATE.hexToByteArray(), context.packageManager)
}

internal fun walletAddress(address: String, app: String): String = "$address&app=$app"

internal fun walletIntent(address: String): Intent {
    val link = "https://tensorpass.app/open".toUri().buildUpon().appendQueryParameter("url", address).build()
    return Intent(Intent.ACTION_VIEW, link).setPackage(WALLET_PACKAGE)
}

private fun isSignedWith(certificate: ByteArray, packages: PackageManager): Boolean {
    val signing = try {
        packages.getPackageInfo(WALLET_PACKAGE, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }
    if (signing == null || signing.hasMultipleSigners()) return false
    return signing.signingCertificateHistory.orEmpty().any {
        MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).contentEquals(certificate)
    }
}

internal class WalletBrowser(
    private val context: Context,
    private val launch: (Intent) -> Boolean,
    private val address: () -> String,
    private val certificate: ByteArray = WALLET_CERTIFICATE.hexToByteArray(),
) : SheetBrowser {
    override fun open(events: SheetEvents): Boolean {
        if (!show(isPageThere = false)) return false
        events.verified(true)
        events.navigated(SheetEvent.FINISHED)
        return true
    }

    fun show(isPageThere: Boolean): Boolean {
        val packages = context.packageManager
        if (!isSignedWith(certificate, packages)) return false
        val intent = if (isPageThere) {
            packages.getLaunchIntentForPackage(WALLET_PACKAGE) ?: return false
        } else {
            walletIntent(address())
        }
        if (intent.resolveActivity(packages) == null) return false
        return try {
            launch(intent)
        } catch (_: ActivityNotFoundException) {
            false
        }
    }

    override fun requestChannel(): Boolean = false

    override fun post(text: String): Boolean = false

    override fun close() = Unit
}

internal class WalletFirst(private val wallet: WalletBrowser, private val tab: SheetBrowser) : SheetBrowser {
    var isWallet = false
        private set

    override fun open(events: SheetEvents): Boolean {
        isWallet = wallet.open(events)
        return isWallet || tab.open(events)
    }

    override fun requestChannel(): Boolean = tab.requestChannel()

    override fun post(text: String): Boolean = tab.post(text)

    override fun close() {
        isWallet = false
        tab.close()
    }
}
