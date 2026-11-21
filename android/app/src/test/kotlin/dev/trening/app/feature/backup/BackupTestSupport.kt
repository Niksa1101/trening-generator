package dev.trening.app.feature.backup

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import dev.trening.app.di.SessionContainer
import dev.trening.data.backup.KdfParams
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.TreningDatabaseCallback
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.security.SecretWrapper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal val FAST_KDF = KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1)

/** Ispisuje se u logu samo ako neko procuri; nikad ne sme da se pojavi. */
internal const val SECRET_PASSWORD = "NIKAD-U-LOG-lozinka-7731"

class InMemoryPreferencesStore : DataStore<Preferences> {
    private val state = MutableStateFlow(emptyPreferences())
    private val lock = Mutex()

    override val data: Flow<Preferences> = state

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
        lock.withLock { transform(state.value).also { state.value = it } }
}

/** Baza u memoriji (običan SQLite, bez JSON provera, kao `TestDatabases` u `:data`). */
internal fun inMemoryDatabase(
    context: Context,
    installationId: String = "install-1",
): TreningDatabase =
    TreningDatabase
        .inMemoryBuilder(context, TreningDatabaseCallback(constraints = DbConstraints.withoutJson) { installationId })
        .allowMainThreadQueries()
        .build()

/** Lažno odredište: fajlovi u memoriji, sa ubrizgavanjem grešaka. Nikad ne prepisuje ni briše. */
class FakeBackupStorage : BackupStorage {
    val files = linkedMapOf<String, ByteArray>()
    val names = linkedMapOf<String, String>()
    var listFailure: Throwable? = null
    var createFailure: Throwable? = null
    var writeFailure: Throwable? = null
    var readFailure: Throwable? = null

    /** Menja jedan bajt pri čitanju (verifikacija mora da padne). */
    var corruptOnRead = false
    var deletes = 0
    var overwrites = 0
    private var counter = 0

    fun add(
        name: String,
        content: ByteArray = ByteArray(0),
    ): String {
        val uri = "content://fake/doc/${counter++}"
        files[uri] = content
        names[uri] = name
        return uri
    }

    fun namesInFolder(): Set<String> = names.values.toSet()

    override fun listNames(folder: String): Set<String> {
        listFailure?.let { throw it }
        return namesInFolder()
    }

    override fun createFile(
        folder: String,
        name: String,
    ): StoredBackupFile {
        createFailure?.let { throw it }
        // Provajder preimenuje zauzeto ime, kao pravi SAF.
        var actual = name
        var n = 1
        while (actual in names.values) actual = name.removeSuffix(".tgbak") + " (${n++}).tgbak"
        return StoredBackupFile(add(actual), actual, 0)
    }

    override fun inspect(document: String): StoredBackupFile {
        val content = files[document] ?: throw FileNotFoundException("nema dokumenta")
        return StoredBackupFile(document, names.getValue(document), content.size.toLong())
    }

    override fun openOutput(uri: String): OutputStream {
        if (files[uri] == null) throw FileNotFoundException("nema dokumenta")
        if (files.getValue(uri).isNotEmpty()) overwrites++
        return object : ByteArrayOutputStream() {
            override fun write(
                b: ByteArray,
                off: Int,
                len: Int,
            ) {
                writeFailure?.let { throw it }
                super.write(b, off, len)
            }

            override fun close() {
                files[uri] = toByteArray()
            }
        }
    }

    override fun openInput(uri: String): InputStream {
        readFailure?.let { throw it }
        val content = files[uri] ?: throw FileNotFoundException("nema dokumenta")
        val bytes = content.copyOf()
        if (corruptOnRead && bytes.size > 100) bytes[bytes.size - 20] = (bytes[bytes.size - 20].toInt() xor 1).toByte()
        return ByteArrayInputStream(bytes)
    }
}

/** Lažna sesija: daje zadati kontejner, ili `null` (zaključano), ili prekid kao zaključavanje posle 60 s. */
class FakeSessionAccess(
    var session: SessionContainer?,
) : BackupSessionAccess {
    var interrupt = false
    var calls = 0

    override suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? {
        calls++
        val current = session ?: return null
        if (interrupt) throw CancellationException("Aplikacija je zaključana")
        return block(current)
    }
}

/** JCA ključ umesto Keystore-a. */
class TestSecretWrapper(
    private val key: ByteArray = ByteArray(32).also(SecureRandom()::nextBytes),
    var broken: Boolean = false,
) : SecretWrapper {
    override fun wrap(
        plain: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (broken) throw GeneralSecurityException("keystore nedostupan")
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)
        return iv + cipher.doFinal(plain)
    }

    override fun unwrap(
        wrapped: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (broken) throw GeneralSecurityException("keystore nedostupan")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, wrapped, 0, 12))
        cipher.updateAAD(aad)
        return cipher.doFinal(wrapped, 12, wrapped.size - 12)
    }
}

internal fun ioNoSpace(): IOException = IOException("write failed: ENOSPC (No space left on device)")
