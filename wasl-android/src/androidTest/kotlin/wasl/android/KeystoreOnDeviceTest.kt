package wasl.android

import android.content.Context
import android.security.keystore.KeyInfo
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.crypto.tink.integration.android.AndroidKeystore
import java.io.File
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.runner.RunWith
import wasl.core.SealContext

@RunWith(AndroidJUnit4::class)
class KeystoreOnDeviceTest {
    private val folder = File(ApplicationProvider.getApplicationContext<Context>().noBackupFilesDir, "wasl-test")
    private val alias = "wasl.test.master"
    private var time = 1_000L
    private val row = SealContext("chats", "1", 1)
    private val plain = "سر secret".encodeToByteArray()

    private fun store() = KeystoreSealedStore(folder, KeystoreMasterKey(alias), { time })

    @BeforeTest
    @AfterTest
    fun clean() {
        folder.deleteRecursively()
        if (AndroidKeystore.hasKey(alias)) AndroidKeystore.deleteKey(alias)
    }

    @Test
    fun seal_open_round_trip(): Unit = runBlocking {
        val sealed = store().seal(row, plain)

        assertContentEquals(plain, store().open(row, sealed))
        assertNull(store().open(row.copy(rowId = "2"), sealed))
    }

    @Test
    fun old_key_opens_after_rotation(): Unit = runBlocking {
        val store = store()
        val sealed = store.seal(row, plain)
        time += 90L * 24 * 60 * 60 * 1000
        store.seal(row, plain)

        assertContentEquals(plain, store().open(row, sealed))
    }

    @Test
    fun lost_key_returns_null(): Unit = runBlocking {
        val sealed = store().seal(row, plain)
        AndroidKeystore.deleteKey(alias)

        assertNull(store().open(row, sealed))
    }

    @Test
    fun a_replaced_master_key_returns_null(): Unit = runBlocking {
        val sealed = store().seal(row, plain)
        AndroidKeystore.deleteKey(alias)
        KeystoreMasterKey(alias).create()

        assertNull(store().open(row, sealed))
        val next = store().seal(row, plain)
        assertContentEquals(plain, store().open(row, next))
    }

    @Test
    fun the_master_key_stays_in_the_keystore() {
        KeystoreMasterKey(alias).create()
        val key = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }.getKey(alias, null) as SecretKey
        val info = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            .getKeySpec(key, KeyInfo::class.java) as KeyInfo
        Log.i("WaslKeystore", "level=${info.securityLevel}")

        assertNull(key.encoded)
        assertEquals(256, info.keySize)
    }
}
