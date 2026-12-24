package wasl.android

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.StrongBoxUnavailableException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.PredefinedAeadParameters
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.AEADBadTagException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.runner.RunWith
import wasl.core.SealContext

@RunWith(AndroidJUnit4::class)
class KeystoreSealedStoreTest {
    private class FakeMasterKey : MasterKey {
        var key: Aead? = null
        var failure: GeneralSecurityException? = null

        override fun find(): Aead? {
            failure?.let { throw it }
            return key
        }

        override fun create(): Aead {
            AeadConfig.register()
            val real = KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, RegistryConfiguration.get())
                .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
            return KeystoreLike(real).also { key = it }
        }
    }

    private class KeystoreLike(private val real: Aead) : Aead by real {
        override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray = try {
            real.decrypt(ciphertext, associatedData)
        } catch (_: GeneralSecurityException) {
            throw AEADBadTagException()
        }
    }

    private val folder = File(ApplicationProvider.getApplicationContext<Context>().noBackupFilesDir, "wasl")
    private val master = FakeMasterKey()
    private var time = 1_000L
    private val row = SealContext("chats", "1", 1)
    private val plain = "سر secret".encodeToByteArray()

    private fun store(dispatcher: CoroutineDispatcher = Dispatchers.IO, rowsPerKey: Long = 1_000_000) =
        KeystoreSealedStore(folder, master, { time }, dispatcher, rowsPerKey)

    private fun keyOf(sealed: ByteArray) = sealed.take(5)

    @Test
    fun seal_open_round_trip() = runTest {
        val sealed = store().seal(row, plain)

        assertFalse(sealed.decodeToString().contains("secret"))
        assertContentEquals(plain, store().open(row, sealed))
    }

    @Test
    fun row_moved_to_other_id_fails_to_open() = runTest {
        val store = store()
        val sealed = store.seal(row, plain)

        assertNull(store.open(row.copy(rowId = "2"), sealed))
        assertNull(store.open(row.copy(table = "other"), sealed))
        assertNull(store.open(row.copy(schema = 2), sealed))
    }

    @Test
    fun one_changed_byte_fails() = runTest {
        val store = store()
        val sealed = store.seal(row, plain)

        for (index in sealed.indices) {
            val changed = sealed.copyOf().also { it[index] = (it[index].toInt() xor 1).toByte() }
            assertNull(store.open(row, changed), "byte $index")
        }
        assertNull(store.open(row, ByteArray(0)))
    }

    @Test
    fun old_key_opens_after_rotation() = runTest {
        val store = store()
        val old = store.seal(row, plain)
        time += 90L * 24 * 60 * 60 * 1000
        val new = store.seal(row, plain)

        assertNotEquals(keyOf(old), keyOf(new))
        assertContentEquals(plain, store.open(row, old))
        assertContentEquals(plain, store().open(row, old))
        assertContentEquals(plain, store().open(row, new))
    }

    @Test
    fun a_key_is_kept_until_its_time() = runTest {
        val old = store().seal(row, plain)
        time += 90L * 24 * 60 * 60 * 1000 - 1

        assertEquals(keyOf(old), keyOf(store().seal(row, plain)))
    }

    @Test
    fun a_full_key_is_replaced() = runTest {
        val store = store(rowsPerKey = 3)
        val keys = List(7) { keyOf(store.seal(row, plain)) }

        assertEquals(listOf(3, 3, 1), keys.groupingBy { it }.eachCount().values.toList())
    }

    @Test
    fun rows_are_counted_across_restarts() = runTest {
        val keys = List(4) { keyOf(store(rowsPerKey = 2).seal(row, plain)) }

        assertTrue(keys.toSet().size >= 2)
    }

    @Test
    fun lost_key_returns_null() = runTest {
        val sealed = store().seal(row, plain)
        master.key = null

        assertNull(store().open(row, sealed))
        assertNull(master.key)
    }

    @Test
    fun a_replaced_master_key_returns_null() = runTest {
        val sealed = store().seal(row, plain)
        master.create()

        assertNull(store().open(row, sealed))
    }

    @Test
    fun sealing_goes_on_after_a_lost_key_and_deletes_nothing() = runTest {
        val lost = store().seal(row, plain)
        val before = folder.listFiles().orEmpty().associate { it.name to it.readBytes().toList() }
        master.key = null
        val store = store()
        val sealed = store.seal(row, plain)

        assertContentEquals(plain, store().open(row, sealed))
        assertNull(store().open(row, lost))
        for ((name, bytes) in before.filterKeys { it.startsWith("keys") }) {
            assertEquals(bytes, File(folder, name).readBytes().toList())
        }
    }

    @Test
    fun a_keystore_that_fails_for_now_is_an_error_and_not_a_lost_key() = runTest {
        val sealed = store().seal(row, plain)
        val files = folder.list().orEmpty().toSet()
        master.failure = GeneralSecurityException("busy")

        assertFailsWith<GeneralSecurityException> { store().open(row, sealed) }
        assertFailsWith<GeneralSecurityException> { store().seal(row, plain) }
        master.failure = null

        assertEquals(files, folder.list().orEmpty().toSet())
        assertContentEquals(plain, store().open(row, sealed))
    }

    @Test
    fun opening_makes_no_key() = runTest {
        assertNull(store().open(row, plain))
        assertNull(master.key)
        assertFalse(folder.exists())
    }

    @Test
    fun strongbox_is_tried_first() {
        val asked = mutableListOf<Boolean>()
        generateMasterKey("alias") { asked += it.isStrongBoxBacked }

        assertEquals(listOf(true), asked)
    }

    @Test
    fun a_phone_without_strongbox_gets_a_normal_key() {
        val asked = mutableListOf<KeyGenParameterSpec>()
        generateMasterKey("alias") {
            asked += it
            if (it.isStrongBoxBacked) throw StrongBoxUnavailableException()
        }

        assertEquals(listOf(true, false), asked.map { it.isStrongBoxBacked })
        assertTrue(asked.all { it.keySize == 256 && it.keystoreAlias == "alias" })
    }
}
