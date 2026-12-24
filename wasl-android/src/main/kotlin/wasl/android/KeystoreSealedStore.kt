package wasl.android

import android.content.Context
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.util.AtomicFile
import com.google.crypto.tink.Aead
import com.google.crypto.tink.Configuration
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import javax.crypto.BadPaddingException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import wasl.core.SealContext
import wasl.core.SealedStore

public class KeystoreSealedStore internal constructor(
    private val folder: File,
    private val master: MasterKey,
    private val now: () -> Long,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val rowsPerKey: Long = ROWS_PER_KEY,
) : SealedStore {
    public constructor(context: Context) : this(
        folder = File(context.noBackupFilesDir, "wasl"),
        master = KeystoreMasterKey("wasl.sealed.master"),
        now = System::currentTimeMillis,
    )

    private class Keys(val number: Int, val master: Aead, val handle: KeysetHandle, val madeAt: Long, var used: Long) {
        val aead: Aead = handle.getPrimitive(TINK, Aead::class.java)
        var reserved: Long = used
    }

    private val mutex = Mutex()
    private var loaded: Keys? = null

    override suspend fun seal(context: SealContext, plain: ByteArray): ByteArray = withContext(dispatcher) {
        val keys = mutex.withLock { keysToSeal().also(::count) }
        keys.aead.encrypt(plain, context.aad())
    }

    override suspend fun open(context: SealContext, sealed: ByteArray): ByteArray? = withContext(dispatcher) {
        val keys = mutex.withLock { load() } ?: return@withContext null
        try {
            keys.aead.decrypt(sealed, context.aad())
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private fun keysToSeal(): Keys {
        val keys = load() ?: return save(newestNumber() + 1, master.find() ?: master.create(), firstKeyset())
        val isOld = now() - keys.madeAt >= KEY_LIFE_MS
        if (!isOld && keys.used < rowsPerKey) return keys
        return save(keys.number, keys.master, rotated(keys.handle))
    }

    private fun load(): Keys? {
        loaded?.let { return it }
        AeadConfig.register()
        val number = newestNumber()
        if (number == 0) return null
        val key = master.find() ?: return null
        val handle = try {
            TinkProtoKeysetFormat.parseEncryptedKeyset(keysFile(number).readFully(), key, KEYSET_AAD, TINK)
        } catch (_: BadPaddingException) {
            return null
        } catch (_: KeyPermanentlyInvalidatedException) {
            return null
        }
        val (madeAt, used) = readUsage(number)
        return Keys(number, key, handle, madeAt, used).also { loaded = it }
    }

    private fun save(number: Int, key: Aead, handle: KeysetHandle): Keys {
        folder.mkdirs()
        val keys = Keys(number, key, handle, now(), 0)
        usageFile(number).delete()
        keysFile(number).replace(TinkProtoKeysetFormat.serializeEncryptedKeyset(handle, key, KEYSET_AAD, TINK))
        loaded = keys
        return keys
    }

    private fun count(keys: Keys) {
        if (keys.used >= keys.reserved) {
            val next = keys.used + minOf(RESERVED_ROWS, rowsPerKey)
            usageFile(keys.number).replace("${keys.madeAt} $next".encodeToByteArray())
            keys.reserved = next
        }
        keys.used++
    }

    private fun readUsage(number: Int): Pair<Long, Long> {
        val fields = try {
            usageFile(number).readFully().decodeToString().split(' ').mapNotNull(String::toLongOrNull)
        } catch (_: IOException) {
            emptyList()
        }
        return if (fields.size == 2) fields[0] to fields[1] else now() to rowsPerKey
    }

    private fun firstKeyset(): KeysetHandle = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, TINK)

    private fun rotated(handle: KeysetHandle): KeysetHandle = KeysetHandle.newBuilder(handle)
        .addEntry(
            KeysetHandle.generateEntryFromParameters(PredefinedAeadParameters.AES256_GCM)
                .withRandomId()
                .makePrimary(),
        )
        .build()

    private fun newestNumber(): Int =
        folder.list().orEmpty().mapNotNull { KEYS_NAME.find(it)?.groupValues?.get(1)?.toInt() }.maxOrNull() ?: 0

    private fun keysFile(number: Int) = AtomicFile(File(folder, "keys-$number"))

    private fun usageFile(number: Int) = AtomicFile(File(folder, "usage-$number"))

    private fun AtomicFile.replace(bytes: ByteArray) {
        val output = startWrite()
        try {
            output.write(bytes)
            finishWrite(output)
        } catch (error: IOException) {
            failWrite(output)
            throw error
        }
    }

    private companion object {
        val TINK: Configuration = RegistryConfiguration.get()
        const val ROWS_PER_KEY = 1_000_000L
        const val RESERVED_ROWS = 100L
        const val KEY_LIFE_MS = 90L * 24 * 60 * 60 * 1000
        val KEYS_NAME = Regex("^keys-([0-9]{1,9})(\\.bak)?$")
        val KEYSET_AAD = "wasl|1|keys".encodeToByteArray()
    }
}
