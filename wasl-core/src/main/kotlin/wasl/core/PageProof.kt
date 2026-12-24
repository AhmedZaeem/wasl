package wasl.core

import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

internal class PageProof(
    val token: String,
    private val address: String,
    private val pageNonce: String,
    private val appNonce: String,
) {
    fun ofApp(): String = sign("app")

    fun ofPage(): String = sign("page")

    fun nextToken(): String = sign("next")

    fun accepts(proof: String): Boolean =
        MessageDigest.isEqual(proof.encodeToByteArray(), ofPage().encodeToByteArray())

    private fun sign(purpose: String): String {
        val mac = Mac.getInstance(ALGORITHM).apply { init(SecretKeySpec(token.encodeToByteArray(), ALGORITHM)) }
        val signed = mac.doFinal("$purpose|$address|$pageNonce|$appNonce".encodeToByteArray())
        return Base64.getUrlEncoder().withoutPadding().encodeToString(signed)
    }

    companion object {
        private const val ALGORITHM = "HmacSHA256"
        private val NONCE = Regex("[A-Za-z0-9_-]{22}")

        fun isNonce(text: String): Boolean = NONCE.matches(text)
    }
}
