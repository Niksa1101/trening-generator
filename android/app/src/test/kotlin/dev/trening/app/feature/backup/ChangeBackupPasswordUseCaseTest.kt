package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.time.FakeAppClock
import dev.trening.data.backup.BackupException
import dev.trening.data.backup.PasswordCheck
import dev.trening.data.db.TreningDatabase
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.PasswordRead
import dev.trening.data.security.isWiped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import javax.crypto.Cipher

@RunWith(RobolectricTestRunner::class)
class ChangeBackupPasswordUseCaseTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val dbKey = ByteArray(32) { (it + 11).toByte() }
    private val password = "tačna konjska baterija"

    private lateinit var db: TreningDatabase
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var escrowStore: DbKeyEscrowStore
    private lateinit var provider: FakeDbKeyProvider
    private val wrapper = TestSecretWrapper()

    private class FakeDbKeyProvider(
        private val key: ByteArray,
    ) : DbKeyProvider {
        var prompts = 0
        var failure: DbOpenFailure? = null
        val handedOut = mutableListOf<ByteArray>()

        override suspend fun unwrapWithConfirmation(authenticator: CipherAuthenticator): OpenResult<ByteArray> {
            prompts++
            failure?.let { return OpenResult.Failure(it) }
            return when (authenticator.authenticate(Cipher.getInstance("AES/GCM/NoPadding"))) {
                is AuthOutcome.Success -> OpenResult.Success(key.copyOf().also { handedOut += it })
                AuthOutcome.Failed -> OpenResult.Failure(DbOpenFailure.NotAuthenticated)
            }
        }
    }

    @Before
    fun setUp() {
        db = inMemoryDatabase(context)
        passwordStore = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), wrapper)
        escrowStore = DbKeyEscrowStore(File(directory.root, "keys/db_key_escrow.bin"))
        provider = FakeDbKeyProvider(dbKey)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun useCase(store: DbKeyEscrowStore = escrowStore) =
        ChangeBackupPasswordUseCase(
            dbKeys = provider,
            passwordStore = passwordStore,
            escrowStore = store,
            clock = FakeAppClock(),
            io = Dispatchers.Unconfined,
            kdf = FAST_KDF,
        )

    private fun change(
        pw: String = password,
        confirmation: String = pw,
        confirmed: Boolean = true,
        store: DbKeyEscrowStore = escrowStore,
    ): PasswordChangeResult =
        runBlocking {
            useCase(store).change(pw, confirmation, { cipher ->
                if (confirmed) AuthOutcome.Success(cipher) else AuthOutcome.Failed
            }, db.auditDao())
        }

    private fun storedPassword() = (passwordStore.read() as? PasswordRead.Present)?.password

    @Test
    fun `postavljanje cuva lozinku i pravi escrow koji otvara kljuc baze`() {
        assertEquals(PasswordChangeResult.Changed, change())

        assertEquals(password, storedPassword())
        val escrow = requireNotNull(escrowStore.read())
        assertArrayEquals(dbKey, DbKeyEscrow.open(escrow, password))
        assertEquals(1, provider.prompts)
    }

    @Test
    fun `escrow ne otvara pogresna lozinka`() {
        change()
        val escrow = requireNotNull(escrowStore.read())
        assertThrows(
            BackupException.WrongPasswordOrCorrupt::class.java,
        ) { DbKeyEscrow.open(escrow, "druga lozinka ovde") }
    }

    @Test
    fun `kljuc baze se brise iz memorije cim escrow nastane`() {
        change()
        assertEquals(1, provider.handedOut.size)
        assertTrue(provider.handedOut.single().isWiped())
    }

    @Test
    fun `kratka ili neslozna lozinka se odbija bez prompta i bez izmene`() {
        val short = change("kratka")
        assertEquals(PasswordChangeResult.Rejected(PasswordCheck.TooShort(12, 6)), short)
        assertEquals(PasswordChangeResult.Rejected(PasswordCheck.Mismatch), change(password, "druga lozinka ovde"))
        assertEquals(0, provider.prompts)
        assertFalse(passwordStore.exists())
        assertFalse(escrowStore.exists())
    }

    @Test
    fun `otkazan prompt nista ne menja`() {
        change()
        val before = requireNotNull(escrowStore.read())
        assertEquals(PasswordChangeResult.NotAuthenticated, change("potpuno nova lozinka", confirmed = false))
        assertEquals(password, storedPassword())
        assertArrayEquals(before, escrowStore.read())
    }

    @Test
    fun `kljuc koji se ne odmotava vraca razlog i nista ne menja`() {
        provider.failure = DbOpenFailure.KeyInvalidated
        assertEquals(PasswordChangeResult.KeyUnavailable(DbOpenFailure.KeyInvalidated), change())
        assertFalse(passwordStore.exists())
        assertFalse(escrowStore.exists())
    }

    @Test
    fun `promena zamenjuje i lozinku i escrow, stara lozinka vise ne otvara escrow`() {
        change()
        val old = requireNotNull(escrowStore.read())
        val newPassword = "potpuno nova lozinka"
        assertEquals(PasswordChangeResult.Changed, change(newPassword))

        assertEquals(newPassword, storedPassword())
        val fresh = requireNotNull(escrowStore.read())
        assertFalse(old.contentEquals(fresh))
        assertArrayEquals(dbKey, DbKeyEscrow.open(fresh, newPassword))
        assertThrows(BackupException.WrongPasswordOrCorrupt::class.java) { DbKeyEscrow.open(fresh, password) }
        assertEquals(2, provider.prompts)
    }

    @Test
    fun `audit belezi postavljanje i promenu bez lozinke`() {
        change()
        change("potpuno nova lozinka")
        runBlocking {
            val rows =
                db
                    .auditDao()
                    .auditLogByEvent(
                        ChangeBackupPasswordUseCase.EVENT_PASSWORD_CHANGED,
                        5,
                    ).sortedBy { it.id }
            assertEquals(2, rows.size)
            assertEquals("""{"kind":"initial"}""", rows[0].detailsJson)
            assertEquals("""{"kind":"changed"}""", rows[1].detailsJson)
            assertTrue(rows.all { it.source.code == "user" })
            assertTrue(rows.none { it.detailsJson.contains("lozinka") })
        }
    }

    @Test
    fun `neuspeh upisa escrow-a vraca prethodnu lozinku, escrow ostaje stari`() {
        change()
        val oldEscrow = requireNotNull(escrowStore.read())
        // Escrow se ne može upisati: roditelj "fajla" je običan fajl.
        val blocker = File(directory.root, "blocker").also { it.writeText("x") }
        val broken = DbKeyEscrowStore(File(blocker, "db_key_escrow.bin"))

        val result = change("potpuno nova lozinka", store = broken)

        assertEquals(PasswordChangeResult.StorageFailed, result)
        assertEquals(password, storedPassword())
        assertArrayEquals(oldEscrow, escrowStore.read())
    }

    @Test
    fun `neuspeh umotavanja lozinke ne dira escrow`() {
        change()
        val oldEscrow = requireNotNull(escrowStore.read())
        wrapper.broken = true
        assertEquals(PasswordChangeResult.StorageFailed, change("potpuno nova lozinka"))
        wrapper.broken = false
        assertEquals(password, storedPassword())
        assertArrayEquals(oldEscrow, escrowStore.read())
    }

    @Test
    fun `prvo postavljanje koje padne ne ostavlja fajl lozinke`() {
        val blocker = File(directory.root, "blocker").also { it.writeText("x") }
        val broken = DbKeyEscrowStore(File(blocker, "db_key_escrow.bin"))
        assertEquals(PasswordChangeResult.StorageFailed, change(store = broken))
        assertFalse(passwordStore.exists())
        assertNull(escrowStore.read())
        assertNotNull(wrapper)
    }
}
