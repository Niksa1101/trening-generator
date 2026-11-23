package dev.trening.app.feature.kljuc

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.MainActivity
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.ElapsedTime
import dev.trening.app.lock.KeystoreSessionOpener
import dev.trening.app.lock.LockState
import dev.trening.app.lock.SessionManager
import dev.trening.app.lock.SessionSwap
import dev.trening.data.backup.BackupRow
import dev.trening.data.backup.KdfParams
import dev.trening.data.prefs.AppPreferences
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.DbKeyFileStore
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.KekPolicy
import dev.trening.data.security.KeyManager
import dev.trening.data.security.LocalDataWipe
import dev.trening.data.security.OpenResult
import dev.trening.data.security.wipe
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import java.io.File
import java.security.SecureRandom
import java.util.UUID

/**
 * Stvarni SQLCipher i Keystore za `KljucNevazi` (T070, AT32, D127): baza sa podatkom i ključem umotanim test KEK-om
 * bez potvrde (emulator nema zaključavanje ekrana). Ključ se "ukida" brisanjem alias-a, kao pri uklonjenom
 * zaključavanju ekrana. Pokreće se uz emulator lock (README §7).
 */
internal class RealKeyFixture {
    val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val id = UUID.randomUUID().toString().take(8)
    val databaseName = "kljuc-live-$id.db"
    val work = File(context.cacheDir, "kljuc-$id")
    val password = "tačna konjska baterija"
    val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    val dbKey = ByteArray(32).also { SecureRandom().nextBytes(it) }

    lateinit var keyManager: KeyManager
    lateinit var escrow: DbKeyEscrowStore
    lateinit var opener: DatabaseOpener
    lateinit var manager: SessionManager

    val keysDir: File get() = File(work, "keys")
    val databaseFile: File get() = context.getDatabasePath(databaseName)

    fun create() {
        DatabaseOpener.loadSqlCipher()
        work.mkdirs()
        keyManager =
            KeyManager(
                DbKeyFileStore(File(keysDir, "db_key.bin")),
                KekPolicy("trening.test.kljuc.kek.$id", false, false, preferStrongBox = false),
            )
        escrow = DbKeyEscrowStore(File(keysDir, "db_key_escrow.bin"))
        opener = DatabaseOpener(context, databaseName)
        check(keyManager.createKek() is OpenResult.Success)
        val cipher = (keyManager.encryptCipher() as OpenResult.Success).value
        check(keyManager.wrap(cipher, dbKey) is OpenResult.Success)
        // Baza sa jednim redom, pa se vidi da je posle oporavka "ista".
        val database = (opener.open(dbKey.copyOf()) as OpenResult.Success).value
        database.openHelper.writableDatabase.execSQL(
            "INSERT INTO equipment_item (id, kind, resistance_rank, added_at) VALUES (7, 'band', 4, 6)",
        )
        database.close()
        escrow.write(DbKeyEscrow.create(password, dbKey, KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1)))
        manager =
            SessionManager(
                opener = KeystoreSessionOpener(keyManager, opener, Dispatchers.IO),
                screenLock = { true },
                lockTimeouts = MutableStateFlow(LockTimeout.FIVE_MINUTES),
                elapsedTime = ElapsedTime { 1_000L },
                scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            )
    }

    fun destroy() {
        keyManager.deleteKek()
        databaseFile.parentFile?.listFiles { f -> f.name.startsWith(databaseName) }?.forEach { it.delete() }
        work.deleteRecursively()
        dbKey.wipe()
    }

    /** Uklanjanje zaključavanja ekrana: Keystore ključ nestaje, fajlovi ostaju. */
    fun invalidateKey() = keyManager.deleteKek()

    fun unlockExpectingRecovery() {
        runBlocking { manager.unlock(authenticator).join() }
    }

    fun equipmentRows(session: SessionContainer): List<BackupRow> =
        runBlocking { session.backupReader().read() }.tables.getValue("equipment_item")

    fun useCase(eraser: DataEraser = DataEraser { EraseOutcome.DONE }) =
        KljucNevaziUseCase(
            escrow = escrow,
            databaseExists = { databaseFile.isFile },
            sessions = ManagerKljucNevaziSessions(manager),
            eraser = eraser,
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
            io = Dispatchers.IO,
        )
}

class KljucNevaziInstrumentedTest {
    private val fixture = RealKeyFixture()

    @Before
    fun setUp() = fixture.create()

    @After
    fun tearDown() = fixture.destroy()

    @Test
    fun obrisanAliasVodiNaKljucNevaziBezPadaIBezBrisanjaBaze() {
        assertTrue(fixture.manager.state.value is LockState.Locked)
        val before = fixture.databaseFile.readBytes()

        fixture.invalidateKey()
        fixture.unlockExpectingRecovery()

        assertEquals(LockState.Recovery(DbOpenFailure.KeyInvalidated), fixture.manager.state.value)
        assertArrayEquals("baza je netaknuta", before, fixture.databaseFile.readBytes())
        assertTrue(fixture.keysDir.resolve("db_key.bin").isFile)
    }

    @Test
    fun pogresnaLozinkaNiStaNeMenja() {
        fixture.invalidateKey()
        fixture.unlockExpectingRecovery()
        val before = fixture.databaseFile.readBytes()
        val keyFile = fixture.keysDir.resolve("db_key.bin").readBytes()

        val result =
            runBlocking { fixture.useCase().unlockWithPassword("druga lozinka ovde", fixture.authenticator) }

        assertEquals(PasswordUnlockResult.WrongPassword, result)
        assertTrue(fixture.manager.state.value is LockState.Recovery)
        assertArrayEquals(before, fixture.databaseFile.readBytes())
        assertArrayEquals(keyFile, fixture.keysDir.resolve("db_key.bin").readBytes())
        assertFalse(fixture.keyManager.hasKek())
    }

    @Test
    fun tacnaLozinkaVracaPristupIstimPodacimaPodNovimKljucem() {
        fixture.invalidateKey()
        fixture.unlockExpectingRecovery()

        val result = runBlocking { fixture.useCase().unlockWithPassword(fixture.password, fixture.authenticator) }

        assertEquals(PasswordUnlockResult.Opened, result)
        val session = (fixture.manager.state.value as LockState.Unlocked).session
        val rows = fixture.equipmentRows(session)
        assertEquals(1, rows.size)
        assertEquals("7", rows.single().getValue("id").toString())
        assertTrue("nov Keystore ključ postoji", fixture.keyManager.hasKek())

        // Običan tok posle oporavka: zaključavanje i otključavanje novim ključem.
        fixture.manager.lock()
        runBlocking { fixture.manager.awaitClosed() }
        runBlocking { fixture.manager.unlock(fixture.authenticator).join() }
        val reopened = (fixture.manager.state.value as LockState.Unlocked).session
        assertEquals(1, fixture.equipmentRows(reopened).size)
        reopened.closeDatabase()
    }

    @Test
    fun brisanjeSvihPodatakaOstavljaCistPrviStart() {
        val prefsFile = File(fixture.work, "prefs.preferences_pb")
        val preferences = AppPreferences(PreferenceDataStoreFactory.create { prefsFile })
        runBlocking { preferences.setSoundEnabled(false) }
        var cancelled = 0
        val eraser =
            AppDataEraser(
                cancelSteps = listOf({ cancelled++ }),
                wipe =
                    LocalDataWipe(
                        database = fixture.databaseFile,
                        keysDir = fixture.keysDir,
                        deleteKeystoreKeys = { fixture.keyManager.deleteKek() },
                    ),
                clearPreferences = { preferences.clearAll() },
                releaseUriPermissions = {},
                io = Dispatchers.IO,
            )
        runBlocking { fixture.manager.unlock(fixture.authenticator).join() }
        assertTrue(fixture.manager.state.value is LockState.Unlocked)

        val outcome = runBlocking { fixture.manager.replaceDatabase { SessionSwap(null, eraser.erase()) } }

        assertEquals(EraseOutcome.DONE, outcome)
        assertEquals(1, cancelled)
        assertEquals(LockState.FirstStart(), fixture.manager.state.value)
        assertFalse(fixture.databaseFile.exists())
        assertFalse(File(fixture.databaseFile.path + "-wal").exists())
        assertFalse(File(fixture.databaseFile.path + "-shm").exists())
        assertFalse(fixture.keysDir.exists())
        assertFalse(fixture.keyManager.hasKek())
        assertTrue("podešavanja su vraćena na podrazumevana", runBlocking { preferences.soundEnabled.first() })

        // Sledeći start je običan prvi start: novi ključ, prazna baza.
        runBlocking { fixture.manager.startFresh(fixture.authenticator).join() }
        val fresh = (fixture.manager.state.value as LockState.Unlocked).session
        assertTrue(fixture.equipmentRows(fresh).isEmpty())
        fresh.closeDatabase()
    }
}

/** AT32 sa pravom `Activity`: ekran `KljucNevazi` se otvara, aplikacija ne pada. */
class KljucNevaziScreenInstrumentedTest {
    private class KeyGoneRule : ExternalResource() {
        val fixture = RealKeyFixture()
        private val app: TreningApp
            get() = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as TreningApp

        override fun before() {
            fixture.create()
            fixture.invalidateKey()
            fixture.unlockExpectingRecovery()
            app.overrideContainer(AppContainer(app, sessionManagerFactory = { fixture.manager }))
        }

        override fun after() {
            app.overrideContainer(null)
            fixture.destroy()
        }
    }

    private val keyGone = KeyGoneRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(keyGone).around(composeRule)

    @Test
    fun obrisanAliasOtvaraKljucNevaziBezPada() {
        composeRule.waitForIdle()

        composeRule.onNodeWithTag(KLJUC_SCREEN_TAG).assertExists()
        composeRule.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
        composeRule.onNodeWithTag(KLJUC_START_OVER_TAG).assertExists()
        assertTrue(keyGone.fixture.databaseFile.isFile)
    }
}
