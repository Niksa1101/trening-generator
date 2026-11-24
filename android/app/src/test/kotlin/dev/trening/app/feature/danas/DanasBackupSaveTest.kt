package dev.trening.app.feature.danas

import androidx.test.core.app.ApplicationProvider
import dev.trening.app.feature.backup.BackupFeatureWorld
import dev.trening.data.repo.BackupFacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.FileNotFoundException

/** Čuvanje nedeljnog backupa sa kartice "Danas" u režimu "fajl po fajl" (T069, TECH 7.3). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DanasBackupSaveTest {
    @get:Rule
    val directory = TemporaryFolder()

    private lateinit var world: BackupFeatureWorld
    private lateinit var model: DanasViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        world = BackupFeatureWorld(ApplicationProvider.getApplicationContext(), directory.root)
        world.passwordStore.set("tačna konjska baterija")
        val loader =
            TodayLoader(
                // Bez baze: osvežavanje "Danas" ovde nije predmet testa, a pozadinski upit posle zatvaranja baze
                // bi procurio kao neuhvaćen izuzetak u druge testove. ViewModel hvata IllegalStateException.
                reconciler = { error("bez baze") },
                reader = { error("bez baze") },
                clock = world.clock,
                backup = { BackupFacts() },
            )
        model = DanasViewModel(loader, world.documents, world.runner)
    }

    @After
    fun tearDown() {
        world.close()
        Dispatchers.resetMain()
    }

    private fun awaitSave(condition: (DanasBackupSave) -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition(model.backupSave.value)) {
            check(System.currentTimeMillis() < deadline) { "Stanje nije stiglo: ${model.backupSave.value}" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `dugme kartice trazi picker sa datiranim imenom`() {
        model.saveBackup()

        awaitSave { it is DanasBackupSave.Choosing }
        val request = (model.backupSave.value as DanasBackupSave.Choosing).request
        assertEquals("trening-backup-20261116-0900.tgbak", request.suggestedName)
    }

    @Test
    fun `otvaranje pickera trosi zahtev i ponovni pozivi ga ne vracaju`() {
        model.saveBackup()
        awaitSave { it is DanasBackupSave.Choosing }
        val choosing = model.backupSave.value
        model.saveBackup()
        assertTrue(choosing === model.backupSave.value)

        model.backupPickerLaunched()
        assertEquals(DanasBackupSave.Picking, model.backupSave.value)

        model.backupPickerLaunched()
        model.saveBackup()
        assertEquals(DanasBackupSave.Picking, model.backupSave.value)
    }

    @Test
    fun `izabran dokument prima backup i kartica se vraca u mirovanje`() {
        val document = world.storage.add("trening-backup-20261116-0900.tgbak")
        model.saveBackup()
        awaitSave { it is DanasBackupSave.Choosing }
        model.backupPickerLaunched()
        assertEquals(DanasBackupSave.Picking, model.backupSave.value)

        model.backupDocumentPicked(document)

        awaitSave { it == DanasBackupSave.Idle }
        assertTrue(
            world.storage.files
                .getValue(document)
                .isNotEmpty(),
        )
    }

    @Test
    fun `neuspeh upisa pokazuje razlog na kartici`() {
        val document = world.storage.add("trening-backup-20261116-0900.tgbak")
        world.storage.writeFailure = FileNotFoundException("nestalo")

        model.backupDocumentPicked(document)

        awaitSave { it is DanasBackupSave.Failed }
        assertEquals(DanasBackupSave.Failed("folder_unavailable"), model.backupSave.value)
    }

    @Test
    fun `odustajanje od pickera ne izvozi`() {
        model.saveBackup()
        awaitSave { it is DanasBackupSave.Choosing }
        model.backupPickerLaunched()
        assertEquals(DanasBackupSave.Picking, model.backupSave.value)

        model.backupDocumentPicked(null)

        assertEquals(DanasBackupSave.Idle, model.backupSave.value)
        assertTrue(world.storage.files.isEmpty())
    }
}
