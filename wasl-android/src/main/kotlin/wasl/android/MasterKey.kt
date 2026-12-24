package wasl.android

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import com.google.crypto.tink.Aead
import com.google.crypto.tink.integration.android.AndroidKeystore
import javax.crypto.KeyGenerator

internal interface MasterKey {
    fun find(): Aead?
    fun create(): Aead
}

internal class KeystoreMasterKey(private val alias: String) : MasterKey {
    override fun find(): Aead? =
        if (AndroidKeystore.hasKey(alias)) AndroidKeystore.getAead(alias) else null

    override fun create(): Aead {
        generateMasterKey(alias) { spec ->
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(spec)
                generateKey()
            }
        }
        return AndroidKeystore.getAead(alias)
    }
}

internal fun generateMasterKey(alias: String, generate: (KeyGenParameterSpec) -> Unit) {
    try {
        generate(specOf(alias, inStrongBox = true))
    } catch (_: StrongBoxUnavailableException) {
        generate(specOf(alias, inStrongBox = false))
    }
}

private fun specOf(alias: String, inStrongBox: Boolean): KeyGenParameterSpec =
    KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
        .setKeySize(256)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setIsStrongBoxBacked(inStrongBox)
        .build()
