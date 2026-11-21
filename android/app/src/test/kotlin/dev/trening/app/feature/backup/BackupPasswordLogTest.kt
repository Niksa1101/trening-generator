package dev.trening.app.feature.backup

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.log.Logx
import dev.trening.app.time.FakeAppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog
import java.io.File
import java.io.IOException

/**
 * Lozinka ne sme u log (TECH 6.6, PRD F12.6): svi putevi izvoza i promene lozinke, uključujući greške, prolaze
 * kroz `Logx`, a ovde se proverava sve što je stiglo u `Log`, i u debug i u release načinu rada.
 */
@RunWith(RobolectricTestRunner::class)
class BackupPasswordLogTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val wrapper = TestSecretWrapper()
    private val original = Logx.includeDetails

    @Before
    fun clear() {
        ShadowLog.clear()
    }

    private fun assertNoSecretLogged() {
        val dump =
            ShadowLog.getLogs().joinToString("\n") { entry ->
                "${entry.tag}|${entry.msg}|${entry.throwable?.stackTraceToString().orEmpty()}"
            }
        assertFalse("lozinka je procurila u log:\n$dump", dump.contains(SECRET_PASSWORD))
        assertFalse(dump.contains("NIKAD-U-LOG"))
    }

    private fun exportWith(
        storage: FakeBackupStorage,
        sessionless: Boolean = false,
    ) {
        val db = inMemoryDatabase(context)
        try {
            val passwords = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), wrapper)
            passwords.set(SECRET_PASSWORD)
            val useCase =
                ExportBackupUseCase(
                    sessions = FakeSessionAccess(if (sessionless) null else SessionContainer(db)),
                    readPassword = passwords::read,
                    storage = storage,
                    preferences = AppPreferences(InMemoryPreferencesStore()),
                    clock = FakeAppClock(),
                    appVersion = "0.1.0 (1)",
                    io = Dispatchers.Unconfined,
                    kdf = FAST_KDF,
                )
            runBlocking { useCase.export(BackupDestination.Folder("content://fake/tree/x")) }
        } finally {
            db.close()
        }
    }

    @Test
    fun `izvoz u debug nacinu ne loguje lozinku ni u uspehu ni u greskama`() {
        Logx.includeDetails = true
        try {
            exportWith(FakeBackupStorage())
            exportWith(FakeBackupStorage().apply { corruptOnRead = true })
            exportWith(FakeBackupStorage().apply { writeFailure = IOException("upis pao") })
            exportWith(FakeBackupStorage().apply { listFailure = SecurityException("Permission Denial") })
            exportWith(FakeBackupStorage().apply { createFailure = IllegalStateException("provajder") })
            exportWith(FakeBackupStorage(), sessionless = true)
            // Greška se uvek loguje (inače test ne bi ništa dokazivao).
            assertTrue(ShadowLog.getLogs().any { it.type == Log.WARN })
        } finally {
            Logx.includeDetails = original
        }
        assertNoSecretLogged()
    }

    @Test
    fun `izvoz u release nacinu loguje samo kodove`() {
        Logx.includeDetails = false
        try {
            exportWith(FakeBackupStorage().apply { corruptOnRead = true })
            exportWith(FakeBackupStorage().apply { writeFailure = IOException("upis pao") })
        } finally {
            Logx.includeDetails = original
        }
        assertNoSecretLogged()
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("backup_") })
    }

    @Test
    fun `promena lozinke ne loguje lozinku`() {
        Logx.includeDetails = true
        try {
            val db = inMemoryDatabase(context)
            val passwordStore = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), wrapper)
            val blocker = File(directory.root, "blocker").also { it.writeText("x") }
            val key = ByteArray(32) { it.toByte() }
            val useCase =
                ChangeBackupPasswordUseCase(
                    dbKeys = { authenticator ->
                        when (authenticator.authenticate(javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"))) {
                            is AuthOutcome.Success -> OpenResult.Success(key.copyOf())
                            AuthOutcome.Failed -> OpenResult.Failure(DbOpenFailure.NotAuthenticated)
                        }
                    },
                    passwordStore = passwordStore,
                    escrowStore = DbKeyEscrowStore(File(blocker, "db_key_escrow.bin")),
                    clock = FakeAppClock(),
                    io = Dispatchers.Unconfined,
                    kdf = FAST_KDF,
                )
            val result =
                runBlocking {
                    useCase.change(
                        SECRET_PASSWORD,
                        SECRET_PASSWORD,
                        { AuthOutcome.Success(it) },
                        db.auditDao(),
                    )
                }
            assertEquals(PasswordChangeResult.StorageFailed, result)
            db.close()
        } finally {
            Logx.includeDetails = original
        }
        assertNoSecretLogged()
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("backup_escrow_store_failed") })
    }

    @Test
    fun `izvori feature-a ne prosledjuju lozinku u Logx`() {
        val sources =
            File("src/main/kotlin/dev/trening/app/feature/backup")
                .walkTopDown()
                .filter { it.isFile && it.extension == "kt" }
                .toList()
        assertTrue(sources.isNotEmpty())
        val offenders =
            sources.flatMap { file ->
                // Kodovi u navodnicima (`"backup_password_store_failed"`) su dozvoljeni; promenljive ne.
                file.readLines().filter { Regex("""Logx\.\w+\(""").containsMatchIn(it) }.filter {
                    val withoutLiterals = it.replace(Regex(""""[^"]*""""), "\"\"")
                    withoutLiterals.contains("assword", ignoreCase = true) ||
                        withoutLiterals.contains("secret", ignoreCase = true)
                }
            }
        assertEquals(emptyList<String>(), offenders)
    }
}
