package dev.trening.app.feature.backup

import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.KeystoreSessionOpener
import dev.trening.app.lock.SessionSwap
import dev.trening.app.time.SystemAppClock
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupDatabaseReader
import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.BackupRow
import dev.trening.data.backup.BackupTableOrder
import dev.trening.data.backup.KdfParams
import dev.trening.data.db.TreningDatabase
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.restore.RestoreFiles
import dev.trening.data.restore.RestoreStaging
import dev.trening.data.restore.RestoreSwap
import dev.trening.data.restore.SettleResult
import dev.trening.data.restore.SqlCipherRestoreDatabases
import dev.trening.data.restore.SwapStep
import dev.trening.data.security.BackupPasswordStore
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbKeyFile
import dev.trening.data.security.DbKeyFileStore
import dev.trening.data.security.KekPolicy
import dev.trening.data.security.KeyManager
import dev.trening.data.security.KeystoreSecretWrapper
import dev.trening.data.security.OpenResult
import dev.trening.data.security.PasswordRead
import dev.trening.data.security.wipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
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
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.UUID

/**
 * Zamena baze i ključa na stvarnom SQLCipher-u i Keystore-u (T061, AT29, D127): izvor -> `.tgbak` -> restore preko
 * stvarnog `RestoreBackupUseCase`-a u živu bazu, pa pad procesa posle svakog koraka zamene i oporavak kroz
 * `KeystoreSessionOpener`. Keystore ključ je test KEK bez potvrde (emulator nema zaključavanje ekrana, D127).
 * Pokreće se uz emulator lock (README §7).
 */
class RestoreSwapInstrumentedTest {
    private class SimulatedCrash : RuntimeException()

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val id = UUID.randomUUID().toString().take(8)
    private val liveName = "restore-live-$id.db"
    private val sourceName = "restore-source-$id.db"
    private val password = "tačna konjska baterija"
    private val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    private val opened = mutableListOf<TreningDatabase>()

    private lateinit var work: File
    private lateinit var keyManager: KeyManager
    private lateinit var files: RestoreFiles
    private lateinit var wrapper: KeystoreSecretWrapper
    private lateinit var passwordStore: BackupPasswordStore
    private lateinit var escrowStore: DbKeyEscrowStore
    private lateinit var preferences: AppPreferences
    private lateinit var backup: ByteArray
    private lateinit var sourceTables: Map<String, List<BackupRow>>

    @Before
    fun setUp() {
        DatabaseOpener.loadSqlCipher()
        work = File(context.cacheDir, "restore-$id").also { it.mkdirs() }
        val policy =
            KekPolicy(
                alias = "trening.test.restore.kek.$id",
                userAuthenticationRequired = false,
                unlockedDeviceRequired = false,
                preferStrongBox = false,
            )
        keyManager = KeyManager(DbKeyFileStore(File(work, "keys/db_key.bin")), policy)
        files = RestoreFiles(context.getDatabasePath(liveName), keyManager.keyFile)
        wrapper = KeystoreSecretWrapper("trening.test.restore.pw.$id", unlockedDeviceRequired = false)
        passwordStore = BackupPasswordStore(File(work, "keys/backup_pw.bin"), wrapper)
        escrowStore = DbKeyEscrowStore(File(work, "keys/db_key_escrow.bin"))
        preferences =
            AppPreferences(PreferenceDataStoreFactory.create { File(work, "prefs.preferences_pb") })
        keyManager.createKek()
        buildBackup()
        createLiveDatabase()
    }

    @After
    fun tearDown() {
        opened.forEach { runCatching { it.close() } }
        for (name in listOf(liveName, sourceName)) {
            val db = context.getDatabasePath(name)
            db.parentFile?.listFiles { f -> f.name.startsWith(name) }?.forEach { it.delete() }
        }
        keyManager.deleteKek()
        wrapper.delete()
        work.deleteRecursively()
    }

    private fun randomKey() = ByteArray(32).also(SecureRandom()::nextBytes)

    private fun open(
        name: String,
        key: ByteArray,
    ): TreningDatabase {
        val result = DatabaseOpener(context, name).open(key)
        assertTrue("otvaranje $name: $result", result is OpenResult.Success)
        return (result as OpenResult.Success).value.also { opened += it }
    }

    private fun exec(
        db: TreningDatabase,
        sql: String,
    ) = db.openHelper.writableDatabase.execSQL(sql)

    /** Izvor: prava SQLCipher baza sa podacima -> `.tgbak` (produkcioni Argon2id nije potreban, brz KDF). */
    private fun buildBackup() {
        val source = open(sourceName, randomKey())
        exec(source, "INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 100, 200)")
        exec(source, "INSERT INTO equipment_item (id, kind, load_g, added_at) VALUES (9, 'dumbbell', 3000, 5)")
        exec(source, "INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (7, 'band', 3, 6)")
        exec(
            source,
            "INSERT INTO injury_state (id, activation_source, activated_on, activated_at, created_at, updated_at) " +
                "VALUES (11, 'wizard', '2026-11-20', 0, 0, 0)",
        )
        exec(
            source,
            "INSERT INTO user_restriction (kind, injury_state_id, active_from, created_at) " +
                "VALUES ('forbid_hang', 11, '2026-11-20', 0)",
        )
        source.openHelper.writableDatabase.execSQL(
            "UPDATE training_profile SET schedule_json = ? WHERE id = 1",
            arrayOf<Any>("{ \"mon\" :[ \"upper\" ],\n\t\"tue\":\"šđčćž 💪\"  } "),
        )
        val snapshot = runBlocking { BackupDatabaseReader(source).read() }
        sourceTables = snapshot.tables
        backup =
            BackupContainer.write(
                BackupPayload(
                    schemaVersion = TreningDatabase.VERSION,
                    appVersion = "0.1.0 (1)",
                    engineVersion = "2.0.0",
                    createdAtEpochMs = 1_763_100_000_000L,
                    sourceInstallationId = snapshot.installationId,
                    preferences = runBlocking { preferences.backedUpSnapshot() },
                    tables = snapshot.tables,
                ),
                password,
                KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1),
            )
        source.close()
        opened.remove(source)
    }

    /** Živa baza "pre restore-a": drugi ključ umotan u `db_key.bin`, jedan stari red. */
    private fun createLiveDatabase() {
        val key = randomKey()
        val cipher = (keyManager.encryptCipher() as OpenResult.Success).value
        assertTrue(keyManager.wrap(cipher, key) is OpenResult.Success)
        val live = open(liveName, key)
        exec(live, "INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (1, 'band', 9, 1)")
        live.close()
        opened.remove(live)
    }

    private fun liveTables(db: TreningDatabase) = runBlocking { BackupDatabaseReader(db).read() }.tables

    private fun unwrapLiveKey(): ByteArray {
        val cipher = (keyManager.decryptCipher() as OpenResult.Success).value
        return (keyManager.unwrap(cipher) as OpenResult.Success).value
    }

    private fun opener(swap: RestoreSwap) =
        KeystoreSessionOpener(keyManager, DatabaseOpener(context, liveName), Dispatchers.IO, restoreSwap = swap)

    private fun useCase(
        swap: RestoreSwap,
        liveSession: () -> TreningDatabase?,
    ): RestoreBackupUseCase {
        val storage =
            object : BackupStorage {
                override fun listNames(folder: String): Set<String> = emptySet()

                override fun createFile(
                    folder: String,
                    name: String,
                ): StoredBackupFile = error("nije potrebno")

                override fun inspect(document: String): StoredBackupFile = error("nije potrebno")

                override fun openOutput(uri: String): OutputStream = error("nije potrebno")

                override fun openInput(uri: String): InputStream = backup.inputStream()
            }
        val sessionOpener = opener(swap)
        return RestoreBackupUseCase(
            storage = storage,
            stager =
                RestoreStaging(
                    SqlCipherRestoreDatabases(context, files),
                    { path -> context.assets.open(path) },
                    { UUID.randomUUID().toString() },
                ),
            swap = swap,
            keys = KeyManagerRestoreKeys(keyManager, swap),
            sessions =
                object : RestoreSessionGate {
                    override suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? {
                        liveSession()?.close()
                        val swapped = block()
                        swapped.session?.closeDatabase()
                        return swapped.value
                    }
                },
            openSession = sessionOpener::openWithKey,
            preferences = preferences,
            pendingPasswordStore = BackupPasswordStore(files.pendingPassword, wrapper),
            pendingEscrowStore = DbKeyEscrowStore(files.pendingEscrow),
            endTimer = {},
            newDbKey = keyManager::generateDbKey,
            clock = SystemAppClock(),
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
            kdf = KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1),
        )
    }

    private fun assertNoLeftovers() {
        assertFalse("privremena baza", files.temp.exists())
        assertFalse(".pre-restore", files.preRestore.exists())
        assertFalse("db_key.bin.new", files.pendingKey.exists())
        assertFalse("db_key_escrow.bin.new", files.pendingEscrow.exists())
        assertFalse("backup_pw.bin.new", files.pendingPassword.exists())
    }

    private fun assertRestoredData(db: TreningDatabase) {
        val tables = liveTables(db)
        for (table in BackupTableOrder.export - "audit_log") {
            assertEquals("tabela $table", sourceTables.getValue(table), tables.getValue(table))
        }
        assertEquals(1, tables.getValue("audit_log").size)
    }

    private fun assertOldData(db: TreningDatabase) {
        val items = liveTables(db).getValue("equipment_item")
        assertEquals(1, items.size)
        assertEquals("9", items.single().getValue("resistance_rank").toString())
    }

    @Test
    fun restoreUBazuZamenjujeBazuIKljucIDaNoviKljucOtvaraNovuBazu() {
        val swap = RestoreSwap(files)
        val live = open(liveName, unwrapLiveKey())
        val oldKey = unwrapLiveKey()
        val useCase = useCase(swap) { live }

        val prepared =
            (runBlocking { useCase.prepare("content://nije-bitno", password) } as RestorePreparation.Ready).prepared
        assertTrue("privremena baza postoji pre potvrde", files.temp.isFile)
        // Do potvrde je živa baza netaknuta.
        assertOldData(live)

        assertEquals(RestoreCommit.Done, runBlocking { useCase.commit(prepared, authenticator) })

        assertNoLeftovers()
        val newKey = unwrapLiveKey()
        assertNotEquals(oldKey.toList(), newKey.toList())
        val restored = open(liveName, newKey)
        assertRestoredData(restored)
        val meta = runBlocking { restored.profileDao().appMeta() }
        assertTrue(checkNotNull(meta).restoredAt != null)
        // Stari ključ više ne otvara novu bazu.
        val old = DatabaseOpener(context, liveName).open(oldKey)
        assertTrue(old is OpenResult.Failure)
        assertTrue(passwordStore.exists())
        assertTrue(escrowStore.exists())
        oldKey.wipe()
    }

    @Test
    fun padPosleSvakogKorakaZamenePaOporavakKrozOtkljucavanje() {
        for (step in SwapStep.entries) {
            tearDownFiles()
            createLiveDatabase()
            val live = open(liveName, unwrapLiveKey())
            val crashing = RestoreSwap(files) { if (it == step) throw SimulatedCrash() }
            val useCase = useCase(crashing) { live }
            val prepared =
                (runBlocking { useCase.prepare("content://nije-bitno", password) } as RestorePreparation.Ready).prepared
            try {
                runBlocking { useCase.commit(prepared, authenticator) }
                fail("očekivan pad posle $step")
            } catch (_: SimulatedCrash) {
                // proces je "ubijen"
            }
            live.close()
            opened.remove(live)

            // Novi proces: nova instanca, prvo otključavanje kroz opener sređuje stanje.
            val restarted = RestoreSwap(files)
            assertTrue(opener(restarted).hasStoredKey())
            val result = runBlocking { opener(restarted).unlock(authenticator) }
            assertTrue("korak $step: $result", result is OpenResult.Success)
            val session = (result as OpenResult.Success<SessionContainer>).value
            session.closeDatabase()

            val db = open(liveName, unwrapLiveKey())
            if (step == SwapStep.OLD_MOVED) {
                assertOldData(db)
                assertFalse(escrowStore.exists())
                assertFalse(passwordStore.exists())
            } else {
                assertRestoredData(db)
                assertArrayEquals(unwrapLiveKey(), DbKeyEscrow.open(checkNotNull(escrowStore.read()), password))
                assertEquals(password, (passwordStore.read() as PasswordRead.Present).password)
            }
            assertNoLeftovers()
            assertEquals(SettleResult.CLEAN, RestoreSwap(files).settle())
            db.close()
            opened.remove(db)
        }
    }

    @Test
    fun padPosleZameneBazeSaNeispravnimNovimKljucemVracaStaruBazu() {
        val live = open(liveName, unwrapLiveKey())
        val crashing = RestoreSwap(files) { if (it == SwapStep.NEW_MOVED) throw SimulatedCrash() }
        val useCase = useCase(crashing) { live }
        val prepared =
            (runBlocking { useCase.prepare("content://nije-bitno", password) } as RestorePreparation.Ready).prepared
        try {
            runBlocking { useCase.commit(prepared, authenticator) }
            fail("očekivan pad")
        } catch (_: SimulatedCrash) {
            // proces je "ubijen"
        }
        live.close()
        opened.remove(live)
        // `db_key.bin.new` je oštećen: nova baza ne može da se otvori, mora da se vrati stara.
        files.pendingKey.writeBytes(ByteArray(DbKeyFile.FILE_SIZE) { 7 })

        val restarted = RestoreSwap(files)
        val result = runBlocking { opener(restarted).unlock(authenticator) }
        assertTrue("$result", result is OpenResult.Success)
        (result as OpenResult.Success<SessionContainer>).value.closeDatabase()

        val db = open(liveName, unwrapLiveKey())
        assertOldData(db)
        assertNoLeftovers()
    }

    private fun tearDownFiles() {
        opened.forEach { runCatching { it.close() } }
        opened.clear()
        val db = context.getDatabasePath(liveName)
        db.parentFile?.listFiles { f -> f.name.startsWith(liveName) }?.forEach { it.delete() }
        File(work, "keys").listFiles()?.forEach { it.delete() }
        keyManager.createKek()
    }
}
