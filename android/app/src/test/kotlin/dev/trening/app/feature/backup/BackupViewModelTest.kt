package dev.trening.app.feature.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.lock.AuthOutcome
import dev.trening.data.backup.PasswordCheck
import dev.trening.data.prefs.BackupMode
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.security.PasswordRead
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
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

/** Ekran Backup (T069): lozinka dvaput i bez prikaza, folder sa trajnom dozvolom, ručni izvoz i "fajl po fajl". */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class BackupViewModelTest {
    @get:Rule
    val directory = TemporaryFolder()

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val password = "tačna konjska baterija"
    private lateinit var world: BackupFeatureWorld
    private lateinit var model: BackupViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        world = BackupFeatureWorld(context, directory.root)
        model = world.viewModel()
    }

    @After
    fun tearDown() {
        world.close()
        Dispatchers.resetMain()
    }

    private val state get() = model.state.value

    /** Ishod ide kroz tokove na više niti (Argon2, DataStore); čeka se kratko, ne spava se unapred. */
    private fun awaitState(condition: (BackupUiState) -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition(state)) {
            check(System.currentTimeMillis() < deadline) { "Stanje nije stiglo: $state" }
            Thread.sleep(20)
        }
    }

    private fun fillPassword(
        first: String = password,
        second: String = first,
    ) {
        model.passwordForm.onPasswordChange(first)
        model.passwordForm.onConfirmationChange(second)
    }

    @Test
    fun `status je ucitan odmah i prikazuje da nista nije podeseno`() {
        val facts = requireNotNull(state.snapshot)
        assertFalse(facts.hasPassword)
        assertNull(facts.lastSuccessAtMs)
        assertNull(facts.lastAttempt)
        assertEquals(BackupMode.FOLDER, facts.mode)
        assertTrue(facts.autoEnabled)
    }

    @Test
    fun `lozinka se postavlja kad su oba unosa ista, uz jedan prompt, a obrazac se brise`() {
        fillPassword()

        model.savePassword(world.confirm)
        awaitState { it.notice != null }

        assertEquals(BackupNotice.PasswordSaved, state.notice)
        assertEquals(1, world.dbKeys.prompts)
        assertTrue(world.passwordStore.exists())
        assertEquals("", model.passwordForm.password)
        assertEquals("", model.passwordForm.confirmation)
        assertTrue(requireNotNull(state.snapshot).hasPassword)
        // Lozinka se nikad ne vraća u stanje ekrana.
        assertFalse(state.toString().contains(password))
        assertEquals(password, (world.passwordStore.read() as PasswordRead.Present).password)
    }

    @Test
    fun `kratka lozinka i razlicit unos se odbijaju bez prompta, obrazac ostaje`() {
        fillPassword("kratka")
        model.savePassword(world.confirm)
        awaitState { it.notice == BackupNotice.PasswordRejected(PasswordCheck.TooShort(12, 6)) }

        fillPassword(password, "druga lozinka ovde")
        model.savePassword(world.confirm)
        awaitState { it.notice == BackupNotice.PasswordRejected(PasswordCheck.Mismatch) }

        assertEquals(0, world.dbKeys.prompts)
        assertFalse(world.passwordStore.exists())
        assertEquals(password, model.passwordForm.password)
    }

    @Test
    fun `otkazana potvrda identiteta ne menja lozinku`() {
        fillPassword()

        model.savePassword { AuthOutcome.Failed }
        awaitState { it.notice != null }

        assertEquals(BackupNotice.PasswordNotConfirmed, state.notice)
        assertFalse(world.passwordStore.exists())
    }

    @Test
    fun `izabran folder dobija trajnu dozvolu i pamti se, prethodni se otpusta`() {
        model.folderPicked("content://tree/a")
        model.folderPicked("content://tree/b")
        awaitState { it.notice == BackupNotice.FolderSaved }

        assertEquals(listOf("content://tree/a", "content://tree/b"), world.folders.persisted)
        assertEquals(listOf("content://tree/a"), world.folders.released)
        assertEquals("content://tree/b", runBlocking { world.preferences.backupFolderUri.first() })
        assertEquals(BackupNotice.FolderSaved, state.notice)
    }

    @Test
    fun `folder bez trajne dozvole se ne pamti`() {
        world.folders.allow = false

        model.folderPicked("content://tree/a")
        awaitState { it.notice != null }

        assertNull(runBlocking { world.preferences.backupFolderUri.first() })
        assertEquals(BackupNotice.FolderNotSaved, state.notice)
    }

    @Test
    fun `odustajanje od pickera foldera ne menja nista`() {
        model.folderPicked(null)

        assertNull(state.notice)
        assertTrue(world.folders.persisted.isEmpty())
    }

    @Test
    fun `napravi backup sada u folder rezimu odmah izvozi i pokazuje status`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupFolderUri("content://fake/tree/backup") }

        model.makeBackupNow()
        awaitState {
            it.notice is BackupNotice.Exported && it.snapshot?.lastAttempt?.outcome == BackupOutcome.SUCCESS
        }

        val notice = state.notice as BackupNotice.Exported
        assertEquals("trening-backup-20261116-0900.tgbak", notice.fileName)
        val facts = requireNotNull(state.snapshot)
        assertEquals(world.clock.instant.toEpochMilli(), facts.lastSuccessAtMs)
        assertEquals(world.clock.instant.toEpochMilli(), facts.lastAttempt?.atEpochMs)
        assertNull(state.documentRequest)
    }

    @Test
    fun `neuspeh izvoza pokazuje razlog i ostaje u statusu poslednjeg pokusaja`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupFolderUri("content://fake/tree/backup") }
        world.storage.createFailure = java.io.FileNotFoundException("nema")

        model.makeBackupNow()
        awaitState {
            it.notice is BackupNotice.ExportFailed && it.snapshot?.lastAttempt?.outcome == BackupOutcome.FAILURE
        }

        assertEquals(BackupNotice.ExportFailed("folder_unavailable", null), state.notice)
        assertEquals("folder_unavailable", requireNotNull(state.snapshot).lastAttempt?.reason)
        assertNull(requireNotNull(state.snapshot).lastSuccessAtMs)
    }

    @Test
    fun `fajl po fajl trazi picker sa datiranim imenom i poslednjom lokacijom`() {
        world.passwordStore.set(password)
        runBlocking {
            world.preferences.setBackupMode(BackupMode.FILE_BY_FILE)
            world.preferences.setBackupLastLocationUri("content://docs/last")
        }

        model.makeBackupNow()
        awaitState { it.documentRequest != null }

        val request = requireNotNull(state.documentRequest)
        assertEquals("trening-backup-20261116-0900.tgbak", request.suggestedName)
        assertEquals("content://docs/last", request.initialUri)
        assertTrue(world.storage.files.isEmpty())
    }

    @Test
    fun `izabran dokument prima backup i pamti se kao pocetak sledeceg pickera`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupMode(BackupMode.FILE_BY_FILE) }
        model.makeBackupNow()
        val document = world.storage.add("trening-backup-20261116-0900.tgbak")

        model.documentPicked(document)
        awaitState { it.notice != null }

        assertTrue(state.notice is BackupNotice.Exported)
        assertNull(state.documentRequest)
        assertEquals(document, runBlocking { world.preferences.backupLastLocationUri.first() })
        assertTrue(
            world.storage.files
                .getValue(document)
                .isNotEmpty(),
        )
    }

    @Test
    fun `odustajanje od pickera dokumenta ne izvozi`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupMode(BackupMode.FILE_BY_FILE) }
        model.makeBackupNow()

        model.documentPicked(null)

        assertNull(state.documentRequest)
        assertNull(state.notice)
        assertTrue(world.storage.files.isEmpty())
    }

    @Test
    fun `folder rezim bez izabranog foldera trazi dokument`() {
        world.passwordStore.set(password)

        model.makeBackupNow()
        awaitState { it.documentRequest != null }
    }

    @Test
    fun `prekidac automatskog backupa cuva podesavanje i obnavlja raspored`() {
        model.setAutomatic(false)
        assertEquals(1, world.scheduleCalls)
        assertFalse(runBlocking { world.preferences.backupAutoEnabled.first() })

        model.setAutomatic(true)

        assertEquals(2, world.scheduleCalls)
        assertTrue(runBlocking { world.preferences.backupAutoEnabled.first() })
    }

    @Test
    fun `izbor rezima se pamti`() {
        model.setMode(BackupMode.FILE_BY_FILE)
        awaitState { it.snapshot?.mode == BackupMode.FILE_BY_FILE }
    }
}
