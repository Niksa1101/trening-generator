package dev.trening.app.feature.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.time.SystemAppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupException
import dev.trening.data.backup.BackupFailureReason
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.TreningDatabaseCallback
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.KeystoreSecretWrapper
import dev.trening.data.security.OpenResult
import dev.trening.data.security.PasswordRead
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.FileInputStream
import java.util.UUID

/**
 * Izvoz kroz stvarni SAF (T053): `DocumentsContract` i `ContentResolver` prema lokalnom provajderu
 * ([LocalTestDocumentsProvider]), pravi Keystore za lozinku, pravi Room, produkcioni Argon2id. Pokreće se uz
 * emulator lock (README §7).
 */
class ExportBackupSafInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val target: Context = instrumentation.targetContext
    private val providerFiles: File get() = File(target.cacheDir, LocalTestDocumentsProvider.DIR)
    private val revokedMarker: File get() = File(target.cacheDir, LocalTestDocumentsProvider.REVOKED_MARKER)

    private val password = "tačna konjska baterija"
    private val schedule = "{ \"mon\" :[ \"upper\" ],\n\t\"tue\":\"legs\"  } "
    private val alias = "trening.test.backup.kek." + UUID.randomUUID()

    private lateinit var db: TreningDatabase
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var wrapper: KeystoreSecretWrapper
    private lateinit var preferences: AppPreferences
    private lateinit var prefsFile: File
    private lateinit var work: File
    private val storage by lazy { SafBackupStorage(target.contentResolver) }
    private val tree: Uri get() = DocumentsContract.buildTreeDocumentUri(LocalTestDocumentsProvider.AUTHORITY, "root")

    @Before
    fun setUp() {
        providerFiles.deleteRecursively()
        revokedMarker.delete()
        providerFiles.mkdirs()
        work = File(target.cacheDir, "t053-" + UUID.randomUUID()).also { it.mkdirs() }
        prefsFile = File(work, "prefs.preferences_pb")
        preferences =
            AppPreferences(
                PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + Job())) { prefsFile },
            )
        db = TreningDatabase.inMemoryBuilder(target, TreningDatabaseCallback()).allowMainThreadQueries().build()
        db.openHelper.writableDatabase.execSQL(
            "INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 100, 200)",
        )
        db.openHelper.writableDatabase.execSQL("UPDATE training_profile SET schedule_json = ?", arrayOf<Any>(schedule))
        wrapper = KeystoreSecretWrapper(alias, unlockedDeviceRequired = false)
        passwordStore = BackupPasswordStore(File(work, "keys/backup_pw.bin"), wrapper)
        passwordStore.set(password)
    }

    @After
    fun tearDown() {
        db.close()
        wrapper.delete()
        providerFiles.deleteRecursively()
        revokedMarker.delete()
        work.deleteRecursively()
    }

    private fun useCase() =
        ExportBackupUseCase(
            sessions =
                object : BackupSessionAccess {
                    override suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? =
                        block(SessionContainer(db))
                },
            readPassword = passwordStore::read,
            storage = storage,
            preferences = preferences,
            clock = SystemAppClock(),
            appVersion = "test (1)",
            io = Dispatchers.IO,
        )

    private fun export(destination: BackupDestination = BackupDestination.Folder(tree.toString())) =
        runBlocking { useCase().export(destination) }

    @Test
    fun izvozUFolderPraviDatiranFajlKojiSeProverava() {
        val result = export()
        assertTrue("očekivan uspeh, a je $result", result is BackupResult.Success)
        result as BackupResult.Success

        val files = providerFiles.listFiles().orEmpty()
        assertEquals(1, files.size)
        val file = files.single()
        assertEquals(result.fileName, file.name)
        assertTrue(Regex("trening-backup-\\d{8}-\\d{4}\\.tgbak").matches(file.name))
        assertEquals(file.length(), result.sizeBytes)

        // Nezavisna provera: header, GCM tag i sadržaj.
        FileInputStream(file).use { BackupContainer.verify(it, password, TreningDatabase.VERSION) }
        val payload = BackupContainer.read(file.readBytes(), password, TreningDatabase.VERSION)
        assertEquals(33, payload.tables.size)
        val profile = payload.tables.getValue("training_profile").single()
        assertEquals(schedule, (profile.getValue("schedule_json") as JsonPrimitive).content)
        runBlocking {
            assertEquals(result.fileName, preferences.lastBackupSuccess.first()?.fileName)
            assertEquals(BackupOutcome.SUCCESS, preferences.lastBackupAttempt.first()?.outcome)
            val audit = db.auditDao().auditLogByEvent(ExportBackupUseCase.EVENT_EXPORTED, 3)
            assertEquals(1, audit.size)
        }
    }

    @Test
    fun drugiIzvozNikadNePrepisujePrvi() {
        val first = export() as BackupResult.Success
        val firstBytes = File(providerFiles, first.fileName).readBytes()
        val second = export() as BackupResult.Success

        assertNotEquals(first.fileName, second.fileName)
        assertEquals(2, providerFiles.listFiles().orEmpty().size)
        assertArrayEquals(firstBytes, File(providerFiles, first.fileName).readBytes())
    }

    @Test
    fun opozvanaDozvolaJeNeuspehSaRazlogom() {
        revokedMarker.writeText("x")
        val result = export()

        assertEquals(BackupResult.Failure(BackupFailureReason.PERMISSION_REVOKED), result)
        assertTrue(providerFiles.listFiles().orEmpty().isEmpty())
        runBlocking {
            val attempt = preferences.lastBackupAttempt.first()
            assertEquals(BackupOutcome.FAILURE, attempt?.outcome)
            assertEquals("permission_revoked", attempt?.reason)
        }
    }

    @Test
    fun nedostupanFolderJeNeuspehSaRazlogom() {
        val missing = DocumentsContract.buildTreeDocumentUri(LocalTestDocumentsProvider.AUTHORITY, "nema-ga")
        val result = export(BackupDestination.Folder(missing.toString()))

        assertEquals(BackupResult.Failure(BackupFailureReason.FOLDER_UNAVAILABLE), result)
        runBlocking { assertEquals("folder_unavailable", preferences.lastBackupAttempt.first()?.reason) }
    }

    @Test
    fun izvozUPrazanDokumentKojiDajeUI() {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, "root")
        val document =
            requireNotNull(
                DocumentsContract.createDocument(
                    target.contentResolver,
                    parent,
                    "application/octet-stream",
                    "izabrano.tgbak",
                ),
            )
        val result = export(BackupDestination.Document(document.toString()))
        assertTrue("očekivan uspeh, a je $result", result is BackupResult.Success)

        val file = File(providerFiles, "izabrano.tgbak")
        FileInputStream(file).use { BackupContainer.verify(it, password, TreningDatabase.VERSION) }

        // Isti dokument je sada pun: nikad se ne prepisuje.
        val again = export(BackupDestination.Document(document.toString()))
        assertEquals(BackupResult.Failure(BackupFailureReason.FILE_NOT_EMPTY), again)
    }

    @Test
    fun pogresnaLozinkaNeOtvaraIzvezeniFajl() {
        val result = export() as BackupResult.Success
        val bytes = File(providerFiles, result.fileName).readBytes()
        try {
            BackupContainer.read(bytes, "druga lozinka ovde", TreningDatabase.VERSION)
            fail("lozinka je trebalo da bude odbijena")
        } catch (_: BackupException.WrongPasswordOrCorrupt) {
            // očekivano
        }
    }

    @Test
    fun lozinkaJeUmotanaPravimKeystoreKljucemIVracaSe() {
        val raw = passwordStore.file.readBytes()
        assertFalse(String(raw, Charsets.ISO_8859_1).contains("konjska"))
        assertEquals(password, (passwordStore.read() as PasswordRead.Present).password)

        wrapper.delete()
        // Keystore ključ je nestao: lozinka se više ne otvara, app ne pada.
        assertEquals(PasswordRead.Unreadable, passwordStore.read())
    }

    @Test
    fun promenaLozinkePraviEscrowKojiOtvaraSamoNovaLozinka() {
        val dbKey = ByteArray(32) { (it * 3 + 1).toByte() }
        val escrowStore = DbKeyEscrowStore(File(work, "keys/db_key_escrow.bin"))
        val change =
            ChangeBackupPasswordUseCase(
                dbKeys = { authenticator ->
                    // Isti oblik kao KeyManagerDbKeyProvider: jedan prompt, pa ključ.
                    when (authenticator.authenticate(javax.crypto.Cipher.getInstance("AES/GCM/NoPadding"))) {
                        is AuthOutcome.Success -> OpenResult.Success(dbKey.copyOf())
                        AuthOutcome.Failed ->
                            OpenResult.Failure(
                                dev.trening.data.security.DbOpenFailure.NotAuthenticated,
                            )
                    }
                },
                passwordStore = passwordStore,
                escrowStore = escrowStore,
                clock = SystemAppClock(),
                io = Dispatchers.IO,
            )
        val newPassword = "potpuno nova lozinka"
        val result = runBlocking { change.change(newPassword, newPassword, { AuthOutcome.Success(it) }, db.auditDao()) }

        assertEquals(PasswordChangeResult.Changed, result)
        assertEquals(newPassword, (passwordStore.read() as PasswordRead.Present).password)
        val escrow = requireNotNull(escrowStore.read())
        assertArrayEquals(dbKey, DbKeyEscrow.open(escrow, newPassword))
        try {
            DbKeyEscrow.open(escrow, password)
            fail("stara lozinka ne sme da otvori escrow")
        } catch (_: BackupException.WrongPasswordOrCorrupt) {
            // očekivano
        }
    }
}
