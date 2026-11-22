package dev.trening.app.feature.backup

import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.SessionSwap
import dev.trening.app.time.FakeAppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupPayload
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.restore.RestoreException
import dev.trening.data.restore.RestoreFailure
import dev.trening.data.restore.RestoreFiles
import dev.trening.data.restore.RestorePreview
import dev.trening.data.restore.RestoreStager
import dev.trening.data.restore.RestoreSwap
import dev.trening.data.restore.SettleResult
import dev.trening.data.restore.SwapStep
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.PasswordRead
import dev.trening.data.security.isWiped
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import java.security.SecureRandom
import java.time.Instant
import java.time.LocalDate
import javax.crypto.Cipher
import javax.crypto.KeyGenerator

/** Tok restore-a (T061) sa lažnim bazama, ključevima i sesijom: redosled, sve-ili-ništa i ishodi (AT29, AT30). */
@RunWith(RobolectricTestRunner::class)
class RestoreBackupUseCaseTest {
    @get:Rule
    val directory = TemporaryFolder()

    private class SimulatedCrash : RuntimeException()

    private val password = "tačna konjska baterija"
    private val events = mutableListOf<String>()
    private lateinit var files: RestoreFiles
    private lateinit var storage: FakeBackupStorage
    private lateinit var preferences: AppPreferences
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var wrapper: TestSecretWrapper
    private var onStage: () -> Unit = {}
    private lateinit var escrowStore: DbKeyEscrowStore
    private lateinit var backupUri: String
    private var generatedKey = ByteArray(32) { (it + 5).toByte() }

    private var stageFailure: RestoreException? = null
    private var finalizeFailure: RestoreException? = null
    private var keyFailure: DbOpenFailure? = null
    private var gateReturnsNull = false
    private var removeTempBeforeSwap = false
    private var crashAt: SwapStep? = null

    private val stager =
        object : RestoreStager {
            override fun stage(
                payload: BackupPayload,
                dbKey: ByteArray,
                nowEpochMs: Long,
            ): RestorePreview {
                stageFailure?.let { throw it }
                files.temp.writeText("nova baza")
                events += "stage"
                onStage()
                return RestorePreview(
                    Instant.ofEpochMilli(payload.createdAtEpochMs),
                    payload.schemaVersion,
                    2,
                    LocalDate.parse("2026-11-20"),
                )
            }

            override suspend fun finalize(
                dbKey: ByteArray,
                schemaVersion: Int,
                backupCreatedAt: Instant,
                restoredAt: Instant,
                zone: java.time.ZoneId,
            ) {
                finalizeFailure?.let { throw it }
                events += "finalize"
            }
        }

    private val keys =
        object : RestoreKeyWrapper {
            override fun cipher(recreateKek: Boolean): OpenResult<Cipher> {
                keyFailure?.let { return OpenResult.Failure(it) }
                val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
                return OpenResult.Success(
                    Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) },
                )
            }

            override fun wrapPending(
                confirmed: Cipher,
                dbKey: ByteArray,
            ): OpenResult<Unit> {
                files.pendingKey.writeText("novi kljuc")
                events += "wrap"
                return OpenResult.Success(Unit)
            }
        }

    private val gate =
        object : RestoreSessionGate {
            override suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? {
                if (gateReturnsNull) return null
                events += "close"
                assertEquals("stara baza", files.database.readText())
                assertTrue(files.pendingKey.isFile)
                assertTrue(files.pendingEscrow.isFile)
                if (removeTempBeforeSwap) files.temp.delete()
                return block().value
            }
        }

    @Before
    fun setUp() {
        val databases = File(directory.root, "databases").also { it.mkdirs() }
        val keysDir = File(directory.root, "keys").also { it.mkdirs() }
        files = RestoreFiles(File(databases, "trening.db"), File(keysDir, "db_key.bin"))
        files.database.writeText("stara baza")
        files.keyFile.writeText("stari kljuc")
        storage = FakeBackupStorage()
        preferences = AppPreferences(InMemoryPreferencesStore())
        wrapper = TestSecretWrapper()
        passwordStore = BackupPasswordStore(files.password, wrapper)
        escrowStore = DbKeyEscrowStore(File(keysDir, "db_key_escrow.bin"))
        backupUri = storage.add("trening-backup.tgbak", backupBytes())
    }

    private fun backupBytes(
        pw: String = password,
        schema: Int = 1,
    ): ByteArray =
        BackupContainer.write(
            BackupPayload(
                schemaVersion = schema,
                appVersion = "0.1.0 (1)",
                engineVersion = "2.0.0",
                createdAtEpochMs = 1_763_100_000_000L,
                sourceInstallationId = "izvor",
                preferences = mapOf("sound_enabled" to JsonPrimitive(false), "lock_timeout_min" to JsonPrimitive(15)),
                tables = emptyMap(),
            ),
            pw,
            FAST_KDF,
            SecureRandom(),
        )

    private fun useCase(swap: RestoreSwap = RestoreSwap(files)) =
        RestoreBackupUseCase(
            storage = storage,
            stager = stager,
            swap = swap,
            keys = keys,
            sessions = gate,
            openSession = { OpenResult.Success(SessionContainer()) },
            preferences = preferences,
            pendingPasswordStore = BackupPasswordStore(files.pendingPassword, wrapper),
            pendingEscrowStore = DbKeyEscrowStore(files.pendingEscrow),
            endTimer = {
                assertEquals("stara baza", files.database.readText())
                events += "endTimer"
            },
            newDbKey = { generatedKey },
            clock = FakeAppClock(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined),
            io = Dispatchers.Unconfined,
            kdf = FAST_KDF,
        )

    private val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    private val cancelled = CipherAuthenticator { AuthOutcome.Failed }

    private fun prepared(useCase: RestoreBackupUseCase): PreparedRestore =
        (runBlocking { useCase.prepare(backupUri, password) } as RestorePreparation.Ready).prepared

    private fun assertLocalUntouched() {
        assertEquals("stara baza", files.database.readText())
        assertEquals("stari kljuc", files.keyFile.readText())
        assertFalse(files.temp.exists())
        assertFalse(files.pendingKey.exists())
        assertFalse(files.preRestore.exists())
        assertFalse(escrowStore.exists())
        assertFalse(passwordStore.exists())
    }

    @Test
    fun `inspect cita samo zaglavlje i razlikuje noviju verziju od ostecenja`() {
        val useCase = useCase()
        val ready = runBlocking { useCase.inspect(backupUri) } as RestoreInspection.Ready
        assertEquals(Instant.ofEpochMilli(1_763_100_000_000L), ready.createdAt)
        assertEquals(1, ready.schemaVersion)

        val newer = storage.add("novi.tgbak", backupBytes(schema = 2))
        assertEquals(RestoreInspection.Failed(RestoreError.NEWER_VERSION), runBlocking { useCase.inspect(newer) })
        val garbage = storage.add("smece.tgbak", ByteArray(64) { it.toByte() })
        assertEquals(
            RestoreInspection.Failed(RestoreError.WRONG_PASSWORD_OR_CORRUPT),
            runBlocking { useCase.inspect(garbage) },
        )
        assertEquals(
            RestoreInspection.Failed(RestoreError.UNREADABLE),
            runBlocking { useCase.inspect("content://fake/doc/nema") },
        )
        storage.readFailure = SecurityException("dozvola")
        assertEquals(RestoreInspection.Failed(RestoreError.UNREADABLE), runBlocking { useCase.inspect(backupUri) })
        assertLocalUntouched()
    }

    @Test
    fun `AT30 pogresna lozinka i ostecen fajl su ista poruka, a lokalno je nepromenjeno`() {
        val useCase = useCase()
        val wrong = runBlocking { useCase.prepare(backupUri, "pogresna lozinka 12") }
        assertEquals(RestorePreparation.Failed(RestoreError.WRONG_PASSWORD_OR_CORRUPT), wrong)
        assertLocalUntouched()

        val bytes = backupBytes()
        bytes[bytes.size / 2] = (bytes[bytes.size / 2].toInt() xor 1).toByte()
        val corrupt = storage.add("ostecen.tgbak", bytes)
        assertEquals(
            RestorePreparation.Failed(RestoreError.WRONG_PASSWORD_OR_CORRUPT),
            runBlocking { useCase.prepare(corrupt, password) },
        )
        assertLocalUntouched()
        assertTrue("ključ je obrisan", generatedKey.isWiped())
    }

    @Test
    fun `noviji format i greska validacije se odbijaju bez izmene lokalnih podataka`() {
        val useCase = useCase()
        val newer = storage.add("novi.tgbak", backupBytes(schema = 2))
        assertEquals(
            RestorePreparation.Failed(RestoreError.NEWER_VERSION),
            runBlocking { useCase.prepare(newer, password) },
        )
        stageFailure = RestoreException(RestoreFailure.InvalidData("foreign_key"))
        assertEquals(
            RestorePreparation.Failed(RestoreError.INVALID_DATA),
            runBlocking { useCase.prepare(backupUri, password) },
        )
        assertLocalUntouched()
    }

    @Test
    fun `priprema pravi samo privremenu bazu i vraca pregled`() {
        val useCase = useCase()
        val prepared = prepared(useCase)
        assertEquals(2, prepared.preview.cycleCount)
        assertEquals(LocalDate.parse("2026-11-20"), prepared.preview.lastTrainingDate)
        assertEquals("nova baza", files.temp.readText())
        assertEquals("stara baza", files.database.readText())
        assertFalse(files.pendingKey.exists())

        useCase.discard(prepared)
        assertLocalUntouched()
        assertTrue(prepared.dbKey.isWiped())
    }

    @Test
    fun `potvrda zamenjuje bazu i kljuc, pravi escrow i primenjuje podesavanja`() {
        runBlocking { preferences.setBackupFolderUri("content://stari") }
        val useCase = useCase()
        val prepared = prepared(useCase)
        val key = generatedKey.copyOf()

        assertEquals(RestoreCommit.Done, runBlocking { useCase.commit(prepared, authenticator) })

        assertEquals(listOf("stage", "wrap", "finalize", "close", "endTimer"), events)
        assertEquals("nova baza", files.database.readText())
        assertEquals("novi kljuc", files.keyFile.readText())
        assertFalse(files.preRestore.exists())
        assertFalse(files.pendingKey.exists())
        assertFalse(files.temp.exists())
        assertArrayEquals(key, DbKeyEscrow.open(checkNotNull(escrowStore.read()), password))
        assertEquals(password, (passwordStore.read() as PasswordRead.Present).password)
        assertFalse(runBlocking { preferences.soundEnabled.first() })
        assertEquals(15, runBlocking { preferences.lockTimeout.first() }.minutes)
        assertNull(runBlocking { preferences.backupFolderUri.first() })
        assertTrue(prepared.dbKey.isWiped())
        assertEquals(SettleResult.CLEAN, RestoreSwap(files).settle())
    }

    @Test
    fun `otkazana potvrda ne menja nista i dozvoljava ponovni pokusaj`() {
        val useCase = useCase()
        val prepared = prepared(useCase)

        assertEquals(
            RestoreCommit.Failed(RestoreError.NOT_AUTHENTICATED),
            runBlocking { useCase.commit(prepared, cancelled) },
        )
        assertEquals("stara baza", files.database.readText())
        assertEquals("stari kljuc", files.keyFile.readText())
        assertFalse(files.pendingKey.exists())
        assertFalse(prepared.dbKey.isWiped())
        assertFalse("endTimer" in events)

        keyFailure = DbOpenFailure.KeystoreUnavailable
        assertEquals(
            RestoreCommit.Failed(RestoreError.KEY_UNAVAILABLE),
            runBlocking {
                useCase.commit(prepared, authenticator)
            },
        )
        assertFalse("endTimer" in events)
        keyFailure = null
        assertEquals(RestoreCommit.Done, runBlocking { useCase.commit(prepared, authenticator) })
        assertEquals("nova baza", files.database.readText())
    }

    @Test
    fun `greska pri zavrsetku privremene baze je konacna i brise pripremu`() {
        val useCase = useCase()
        val prepared = prepared(useCase)
        finalizeFailure = RestoreException(RestoreFailure.Storage)

        assertEquals(
            RestoreCommit.Failed(RestoreError.STORAGE),
            runBlocking { useCase.commit(prepared, authenticator) },
        )

        assertEquals("stara baza" to "stari kljuc", files.database.readText() to files.keyFile.readText())
        assertFalse(files.temp.exists())
        assertFalse(files.pendingKey.exists())
        assertFalse(escrowStore.exists())
        assertTrue(prepared.dbKey.isWiped())
    }

    @Test
    fun `I-O greska pri zameni vraca staro stanje`() {
        val useCase = useCase()
        val prepared = prepared(useCase)
        removeTempBeforeSwap = true

        assertEquals(
            RestoreCommit.Failed(RestoreError.STORAGE),
            runBlocking { useCase.commit(prepared, authenticator) },
        )

        assertEquals("stara baza" to "stari kljuc", files.database.readText() to files.keyFile.readText())
        assertFalse(files.pendingKey.exists())
        assertFalse(files.preRestore.exists())
        assertFalse(passwordStore.exists())
    }

    @Test
    fun `zauzeta kapija je BUSY bez izmena`() {
        val useCase = useCase()
        val prepared = prepared(useCase)
        gateReturnsNull = true

        assertEquals(RestoreCommit.Failed(RestoreError.BUSY), runBlocking { useCase.commit(prepared, authenticator) })

        assertFalse("endTimer" in events)
        assertLocalUntouched()
    }

    @Test
    fun `neuspeh upisa escrow-a ostavlja stare podatke i tajne`() {
        val useCase = useCase()
        val prepared = prepared(useCase)
        val oldPassword = "prethodna backup lozinka"
        val oldKey = ByteArray(32) { 3 }
        escrowStore.write(DbKeyEscrow.create(oldPassword, oldKey, FAST_KDF))
        passwordStore.set(oldPassword)
        assertTrue(File(files.pendingEscrow.path + ".tmp").mkdir())

        assertEquals(
            RestoreCommit.Failed(RestoreError.STORAGE),
            runBlocking { useCase.commit(prepared, authenticator) },
        )

        assertEquals("stara baza" to "stari kljuc", files.database.readText() to files.keyFile.readText())
        assertArrayEquals(oldKey, DbKeyEscrow.open(checkNotNull(escrowStore.read()), oldPassword))
        assertEquals(oldPassword, (passwordStore.read() as PasswordRead.Present).password)
        assertFalse(files.temp.exists())
        assertFalse(files.pendingKey.exists())
        assertFalse(files.pendingEscrow.exists())
        assertFalse(files.pendingPassword.exists())
        assertFalse("close" in events)
        assertFalse("endTimer" in events)
    }

    @Test
    fun `napustanje ekrana tokom pripreme oslobadja privremene fajlove`() {
        val swap = RestoreSwap(files)
        val useCase = useCase(swap)
        onStage = useCase::discardCurrent

        assertEquals(RestorePreparation.Failed(RestoreError.BUSY), runBlocking { useCase.prepare(backupUri, password) })

        assertLocalUntouched()
        assertTrue(generatedKey.isWiped())
        files.temp.writeText("zaostala baza")
        assertEquals(SettleResult.CLEAN, swap.settle())
        assertFalse(files.temp.exists())
    }

    @Test
    fun `pad posle svakog koraka zamene ostavlja ceo skup stari ili novi`() {
        for (step in SwapStep.entries) {
            val root = File(directory.root, "run-${step.name}").also { it.mkdirs() }
            val databases = File(root, "databases").also { it.mkdirs() }
            val keysDir = File(root, "keys").also { it.mkdirs() }
            files = RestoreFiles(File(databases, "trening.db"), File(keysDir, "db_key.bin"))
            files.database.writeText("stara baza")
            files.keyFile.writeText("stari kljuc")
            escrowStore = DbKeyEscrowStore(File(keysDir, "db_key_escrow.bin"))
            wrapper = TestSecretWrapper()
            passwordStore = BackupPasswordStore(files.password, wrapper)
            generatedKey = ByteArray(32) { (it + 5).toByte() }
            val restoredKey = generatedKey.copyOf()
            val oldKey = ByteArray(32) { 3 }
            val oldPassword = "prethodna backup lozinka"
            escrowStore.write(DbKeyEscrow.create(oldPassword, oldKey, FAST_KDF))
            passwordStore.set(oldPassword)
            crashAt = step
            val useCase = useCase(RestoreSwap(files) { if (it == crashAt) throw SimulatedCrash() })
            val prepared = prepared(useCase)

            assertThrows(SimulatedCrash::class.java) { runBlocking { useCase.commit(prepared, authenticator) } }

            // Novi proces: nova instanca bez hook-a.
            val restarted = RestoreSwap(files)
            val state =
                when (restarted.settle()) {
                    SettleResult.CLEAN -> files.database.readText() to files.keyFile.readText()
                    SettleResult.NEEDS_KEY_PROBE -> {
                        restarted.confirmNew()
                        files.database.readText() to files.keyFile.readText()
                    }
                }
            val expected =
                if (step == SwapStep.OLD_MOVED) "stara baza" to "stari kljuc" else "nova baza" to "novi kljuc"
            assertEquals("korak $step", expected, state)
            val expectedPassword = if (step == SwapStep.OLD_MOVED) oldPassword else password
            val expectedKey = if (step == SwapStep.OLD_MOVED) oldKey else restoredKey
            assertArrayEquals(expectedKey, DbKeyEscrow.open(checkNotNull(escrowStore.read()), expectedPassword))
            assertEquals(expectedPassword, (passwordStore.read() as PasswordRead.Present).password)
            assertFalse(files.pendingEscrow.exists())
            assertFalse(files.pendingPassword.exists())
            assertFalse(files.temp.exists())
            assertFalse(files.preRestore.exists())
            assertFalse(files.pendingKey.exists())
        }
    }

    @Test
    fun `novo pripremanje odbacuje prethodno i neuspela lozinka cisti privremene fajlove`() {
        val useCase = useCase()
        val first = prepared(useCase)
        generatedKey = ByteArray(32) { 9 }
        val second = prepared(useCase)
        assertTrue(first.dbKey.isWiped())
        assertFalse(second.dbKey.isWiped())
        assertTrue(files.temp.isFile)
        useCase.discard(second)
        assertLocalUntouched()
    }
}
