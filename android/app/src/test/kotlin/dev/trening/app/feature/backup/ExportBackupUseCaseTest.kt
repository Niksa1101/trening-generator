package dev.trening.app.feature.backup

import android.content.Context
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.FakeAppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupDatabaseSnapshot
import dev.trening.data.backup.BackupFailureReason
import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupRow
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.PasswordRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class ExportBackupUseCaseTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val password = "tačna konjska baterija"
    private val folder = "content://fake/tree/backup"

    private lateinit var db: TreningDatabase
    private lateinit var storage: FakeBackupStorage
    private lateinit var preferences: AppPreferences
    private lateinit var clock: FakeAppClock
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var sessions: FakeSessionAccess
    private var migrationCleanups = 0

    @Before
    fun setUp() {
        db = inMemoryDatabase(context)
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (7, 'band', 3, 6)",
        )
        storage = FakeBackupStorage()
        preferences = AppPreferences(InMemoryPreferencesStore())
        clock = FakeAppClock()
        passwordStore = BackupPasswordStore(File(directory.root, "keys/backup_pw.bin"), TestSecretWrapper())
        passwordStore.set(password)
        sessions = FakeSessionAccess(SessionContainer(db))
        runBlocking { preferences.setBackupFolderUri(folder) }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun useCase(
        readPassword: () -> PasswordRead = passwordStore::read,
        readSnapshot: suspend (SessionContainer) -> BackupDatabaseSnapshot = { it.backupReader().read() },
    ) = ExportBackupUseCase(
        sessions = sessions,
        readPassword = readPassword,
        storage = storage,
        preferences = preferences,
        clock = clock,
        appVersion = "0.1.0 (1)",
        io = Dispatchers.Unconfined,
        deleteMigrationCopies = { migrationCleanups++ },
        kdf = FAST_KDF,
        readSnapshot = readSnapshot,
    )

    private fun export(
        destination: BackupDestination? = null,
        trigger: BackupTrigger = BackupTrigger.MANUAL,
        readSnapshot: suspend (SessionContainer) -> BackupDatabaseSnapshot = { it.backupReader().read() },
    ): BackupResult = runBlocking { useCase(readSnapshot = readSnapshot).export(destination, trigger) }

    private fun payloadOf(uri: String): BackupPayload =
        BackupContainer.read(storage.files.getValue(uri), password, TreningDatabase.VERSION)

    @Test
    fun `izvoz u folder pravi nov datiran fajl koji se cita lozinkom`() {
        val result = export() as BackupResult.Success

        assertEquals("trening-backup-20261116-0900.tgbak", result.fileName)
        assertEquals(setOf(result.fileName), storage.namesInFolder())
        val bytes = storage.files.values.single()
        assertEquals(bytes.size.toLong(), result.sizeBytes)

        val payload = payloadOf(storage.files.keys.single())
        assertEquals(TreningDatabase.VERSION, payload.schemaVersion)
        assertEquals("0.1.0 (1)", payload.appVersion)
        assertEquals("install-1", payload.sourceInstallationId)
        assertEquals(clock.instant.toEpochMilli(), payload.createdAtEpochMs)
        assertEquals(33, payload.tables.size)
        val equipment = payload.tables.getValue("equipment_item").single()
        assertEquals("band", (equipment.getValue("kind") as JsonPrimitive).content)
    }

    @Test
    fun `uspeh upisuje status, skida backupDue, audit i uklanja kopiju pre migracije`() {
        runBlocking { preferences.setBackupDue(true) }
        val result = export(trigger = BackupTrigger.SCHEDULED) as BackupResult.Success

        runBlocking {
            val success = preferences.lastBackupSuccess.first()
            assertEquals(clock.instant.toEpochMilli(), success?.atEpochMs)
            assertEquals(result.fileName, success?.fileName)
            val attempt = preferences.lastBackupAttempt.first()
            assertEquals(BackupOutcome.SUCCESS, attempt?.outcome)
            assertFalse(preferences.backupDue.first())

            val audit = db.auditDao().auditLogByEvent(ExportBackupUseCase.EVENT_EXPORTED, 5)
            assertEquals(1, audit.size)
            assertEquals("system", audit.single().source.code)
            assertEquals("""{"destination":"folder","trigger":"scheduled"}""", audit.single().detailsJson)
        }
        assertEquals(1, migrationCleanups)
    }

    @Test
    fun `audit izvoza ne sadrzi ime fajla ni zdravstvene podatke i manual je user`() {
        export(trigger = BackupTrigger.MANUAL)
        runBlocking {
            val audit = db.auditDao().auditLogByEvent(ExportBackupUseCase.EVENT_EXPORTED, 5).single()
            assertEquals("user", audit.source.code)
            assertFalse(audit.detailsJson.contains(".tgbak"))
            assertFalse(audit.detailsJson.contains(password))
        }
    }

    @Test
    fun `novo ime svaki put, postojeci fajlovi se ne diraju`() {
        val old = byteArrayOf(1, 2, 3, 4)
        val existing = storage.add("trening-backup-20261116-0900.tgbak", old)

        val first = export() as BackupResult.Success
        assertEquals("trening-backup-20261116-0900-2.tgbak", first.fileName)
        val second = export() as BackupResult.Success
        assertEquals("trening-backup-20261116-0900-3.tgbak", second.fileName)

        assertArrayEquals(old, storage.files.getValue(existing))
        assertEquals(3, storage.files.size)
        assertEquals(0, storage.overwrites)
        assertEquals(0, storage.deletes)
        assertEquals(3, storage.namesInFolder().size)
    }

    @Test
    fun `dokument mora da bude prazan, postojeci sadrzaj se nikad ne prepisuje`() {
        val full = storage.add("moj.tgbak", byteArrayOf(9, 9, 9))
        val result = export(BackupDestination.Document(full))

        assertEquals(BackupResult.Failure(BackupFailureReason.FILE_NOT_EMPTY), result)
        assertArrayEquals(byteArrayOf(9, 9, 9), storage.files.getValue(full))
        runBlocking {
            val attempt = preferences.lastBackupAttempt.first()
            assertEquals(BackupOutcome.FAILURE, attempt?.outcome)
            assertEquals("file_not_empty", attempt?.reason)
        }
    }

    @Test
    fun `izvoz u prazan dokument koji daje UI uspeva`() {
        val empty = storage.add("izabrano.tgbak")
        val result = export(BackupDestination.Document(empty)) as BackupResult.Success

        assertEquals("izabrano.tgbak", result.fileName)
        assertEquals(TreningDatabase.VERSION, payloadOf(empty).schemaVersion)
        runBlocking {
            val audit = db.auditDao().auditLogByEvent(ExportBackupUseCase.EVENT_EXPORTED, 5).single()
            assertTrue(audit.detailsJson.contains("\"document\""))
        }
    }

    @Test
    fun `verifikacija koja padne je neuspeh sa razlogom, bez uspeha i bez cistenja`() {
        runBlocking { preferences.setBackupDue(true) }
        storage.corruptOnRead = true

        val result = export() as BackupResult.Failure

        assertEquals(BackupFailureReason.VERIFICATION_FAILED, result.reason)
        assertEquals("trening-backup-20261116-0900.tgbak", result.fileName)
        runBlocking {
            assertNull(preferences.lastBackupSuccess.first())
            val attempt = preferences.lastBackupAttempt.first()
            assertEquals(BackupOutcome.FAILURE, attempt?.outcome)
            assertEquals("verification_failed", attempt?.reason)
            assertTrue(preferences.backupDue.first())
            assertTrue(db.auditDao().auditLogByEvent(ExportBackupUseCase.EVENT_EXPORTED, 5).isEmpty())
        }
        assertEquals(0, migrationCleanups)
        // Fajl koji je nastao ostaje: app nikad ne briše backup fajlove (PRD F12.4).
        assertEquals(0, storage.deletes)
        assertEquals(1, storage.files.size)
    }

    @Test
    fun `opozvana dozvola za folder je razlog permission_revoked`() {
        storage.listFailure = SecurityException("Permission Denial")
        val result = export()
        assertEquals(BackupResult.Failure(BackupFailureReason.PERMISSION_REVOKED), result)
        runBlocking { assertEquals("permission_revoked", preferences.lastBackupAttempt.first()?.reason) }
    }

    @Test
    fun `dozvola opozvana pri upisu`() {
        storage.writeFailure = SecurityException("Permission Denial")
        val result = export() as BackupResult.Failure
        assertEquals(BackupFailureReason.PERMISSION_REVOKED, result.reason)
        assertEquals("trening-backup-20261116-0900.tgbak", result.fileName)
    }

    @Test
    fun `nedostupan folder je folder_unavailable`() {
        storage.listFailure = FileNotFoundException("Provajder ne odgovara")
        assertEquals(BackupResult.Failure(BackupFailureReason.FOLDER_UNAVAILABLE), export())
        storage.listFailure = IllegalArgumentException("Failed to determine if X is child of Y")
        assertEquals(BackupResult.Failure(BackupFailureReason.FOLDER_UNAVAILABLE), export())
        storage.listFailure = null
        storage.createFailure = FileNotFoundException("Fajl nije napravljen")
        assertEquals(BackupResult.Failure(BackupFailureReason.FOLDER_UNAVAILABLE), export())
    }

    @Test
    fun `nema mesta je no_space`() {
        storage.writeFailure = ioNoSpace()
        assertEquals(BackupFailureReason.NO_SPACE, (export() as BackupResult.Failure).reason)
        storage.writeFailure = IOException("upis", ErrnoException("write", OsConstants.ENOSPC))
        assertEquals(BackupFailureReason.NO_SPACE, (export() as BackupResult.Failure).reason)
    }

    @Test
    fun `ostala greska upisa je unknown, ne pad`() {
        storage.writeFailure = IOException("pukla veza")
        assertEquals(BackupFailureReason.UNKNOWN, (export() as BackupResult.Failure).reason)
    }

    @Test
    fun `bez lozinke ili sa nečitljivom lozinkom nema izvoza`() {
        val noPassword = BackupPasswordStore(File(directory.root, "druga/backup_pw.bin"), TestSecretWrapper())
        val missing = runBlocking { useCase(readPassword = noPassword::read).export() }
        assertEquals(BackupResult.Failure(BackupFailureReason.NO_PASSWORD), missing)
        val unreadable = runBlocking { useCase(readPassword = { PasswordRead.Unreadable }).export() }
        assertEquals(BackupResult.Failure(BackupFailureReason.NO_PASSWORD), unreadable)
        assertTrue(storage.files.isEmpty())
        assertEquals(2, sessions.calls)
    }

    @Test
    fun `bez izabranog odredista nema izvoza`() {
        runBlocking { preferences.setBackupFolderUri(null) }
        assertEquals(BackupResult.Failure(BackupFailureReason.NO_DESTINATION), export())
        assertEquals(1, sessions.calls)
    }

    @Test
    fun `zakljucana sesija vraca Locked pre citanja lozinke`() =
        runBlocking {
            sessions.session = null
            val result = useCase(readPassword = { error("lozinka ne sme da se čita") }).export()
            assertEquals(BackupResult.Locked, result)
            assertTrue(preferences.backupDue.first())
            assertNull(preferences.lastBackupAttempt.first())
            assertTrue(storage.files.isEmpty())
        }

    @Test
    fun `zakljucan uredjaj odlaze backup bez greske i bez fajla`() =
        runBlocking {
            val result = useCase(readPassword = { PasswordRead.DeviceLocked }).export(trigger = BackupTrigger.SCHEDULED)
            assertEquals(BackupResult.Locked, result)
            assertTrue(preferences.backupDue.first())
            assertNull(preferences.lastBackupAttempt.first())
            assertTrue(storage.files.isEmpty())
        }

    @Test
    fun `zakljucavanje koje prekida izvoz ga ne smatra uspesnim`() {
        sessions.interrupt = true
        assertEquals(BackupResult.Failure(BackupFailureReason.INTERRUPTED), export())
        runBlocking {
            assertTrue(preferences.backupDue.first())
            assertNull(preferences.lastBackupSuccess.first())
        }
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `greska citanja baze je read_failed`() {
        val result = export(readSnapshot = { error("baza ne radi") })
        assertEquals(BackupResult.Failure(BackupFailureReason.READ_FAILED), result)
        assertTrue(storage.files.isEmpty())
    }

    @Test
    fun `podesavanja iz skupa za backup idu u payload, uredjajska stanja ne`() {
        runBlocking {
            preferences.setSoundEnabled(false)
            preferences.setBackupFolderUri(folder)
        }
        export()
        val prefs = payloadOf(storage.files.keys.single()).preferences
        assertEquals(JsonPrimitive(false), prefs.getValue("sound_enabled"))
        assertFalse(prefs.keys.any { it.contains("folder") || it.contains("backup") || it.contains("timer") })
    }

    @Test
    fun `sirove vrednosti iz readera stizu u fajl bez izmene`() {
        val awkward = "{ \"a\" :  [1,\n2 ],\t\"b\":\"šđ\" } "
        val row: BackupRow = mapOf("id" to JsonPrimitive(1), "x_json" to JsonPrimitive(awkward))
        val snapshot = BackupDatabaseSnapshot("abc", mapOf("t" to listOf(row)))
        export(readSnapshot = { snapshot })
        val back = payloadOf(storage.files.keys.single())
        assertEquals("abc", back.sourceInstallationId)
        assertEquals(
            awkward,
            (
                back.tables
                    .getValue("t")
                    .single()
                    .getValue("x_json") as JsonPrimitive
            ).content,
        )
    }

    @Test
    fun `dva izvoza istog minuta daju dva fajla sa razlicitim sadrzajem (nova so)`() {
        export()
        export()
        val (a, b) = storage.files.values.toList()
        assertFalse(a.contentEquals(b))
    }

    @Test
    fun `sat sa mikrosekundama ne kvari proveru header-a`() {
        clock.instant = java.time.Instant.parse("2026-11-16T08:00:00.123456789Z")
        val result = export()
        assertTrue("očekivan uspeh, a je $result", result is BackupResult.Success)
        assertEquals(
            clock.instant.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).toEpochMilli(),
            payloadOf(storage.files.keys.single()).createdAtEpochMs,
        )
    }

    @Test
    fun `klasifikacija izuzetaka`() {
        assertEquals(BackupFailureReason.PERMISSION_REVOKED, BackupIoErrors.classify(SecurityException()))
        assertEquals(BackupFailureReason.FOLDER_UNAVAILABLE, BackupIoErrors.classify(FileNotFoundException()))
        assertEquals(BackupFailureReason.NO_SPACE, BackupIoErrors.classify(IOException(IOException("ENOSPC"))))
        assertEquals(BackupFailureReason.UNKNOWN, BackupIoErrors.classify(IOException("x")))
        assertEquals(BackupFailureReason.UNKNOWN, BackupIoErrors.classify(IllegalStateException()))
    }
}
