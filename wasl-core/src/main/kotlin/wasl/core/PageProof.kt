package wasl.core

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

private const val ALGORITHM = "HmacSHA256"
private val NONCE = Regex("[A-Za-z0-9_-]{22}")

internal class PageProof(token: String, private val address: String, private val appNonce: String) {
    private val key = SecretKeySpec(token.encodeToByteArray(), ALGORITHM)
    private var pageNonce: String? = null

    fun answer(pageNonce: String): String? {
        if (!NONCE.matches(pageNonce)) return null
        this.pageNonce = pageNonce
        return "$appNonce.${sign("app")}"
    }

    fun accepts(proof: String): Boolean =
        pageNonce != null && MessageDigest.isEqual(proof.encodeToByteArray(), ofPage().encodeToByteArray())

    fun ofPage(): String = sign("page")

    private fun sign(side: String): String {
        val mac = Mac.getInstance(ALGORITHM).apply { init(key) }
        val signed = mac.doFinal("$side|$address|$pageNonce|$appNonce".encodeToByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(signed)
    }
}
