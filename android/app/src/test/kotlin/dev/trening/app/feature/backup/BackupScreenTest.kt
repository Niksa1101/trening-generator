package dev.trening.app.feature.backup

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.podesavanja.assertNoHorizontalScroll
import dev.trening.app.feature.podesavanja.showAtFontScale2
import dev.trening.app.testing.awaitText
import dev.trening.data.prefs.BackupMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ekran Backup (T069): status uvek vidljiv, lozinka dvaput sa upozorenjem, odredište, "Napravi backup sada". */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackupScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val directory = TemporaryFolder()

    private val password = "tačna konjska baterija"
    private lateinit var world: BackupFeatureWorld
    private var restoreOpened = false

    @Before
    fun setUp() {
        world = BackupFeatureWorld(ApplicationProvider.getApplicationContext(), directory.root)
    }

    @After
    fun tearDown() {
        compose.activityRule.scenario.close()
        world.close()
    }

    private fun show(model: BackupViewModel = world.viewModel()) {
        val app = AppContainer(ApplicationProvider.getApplicationContext(), world.clock)
        val dependencies = BackupDependencies(app, SessionContainer(world.db), world.folders)
        compose.showAtFontScale2 {
            BackupScreen(
                dependencies = dependencies,
                title = "Backup",
                onOpenRestore = { restoreOpened = true },
                authenticator = world.confirm,
                model = model,
            )
        }
        compose.awaitText("Status")
    }

    private fun tap(tag: String) = compose.onNodeWithTag(tag).performScrollTo().performClick()

    private fun hasNode(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun `status poslednjeg uspeha i pokusaja je uvek vidljiv, i pre prvog backupa`() {
        show()

        compose.onNodeWithTag(BACKUP_STATUS_TAG).assertIsDisplayed()
        assertTrue(hasNode("Još nema uspešnog backupa."))
        assertTrue(hasNode("Poslednji pokušaj: još nije bilo pokušaja."))
    }

    @Test
    fun `status posle neuspeha pokazuje razlog, a posle uspeha datum poslednjeg backupa`() {
        runBlocking {
            world.preferences.recordBackupFailure(world.clock.instant.toEpochMilli(), "folder_unavailable")
        }
        show()
        assertTrue(hasNode("Poslednji pokušaj: nije uspeo"))
        assertTrue(hasNode("Folder za backup nije dostupan. Izaberi ga ponovo."))

        runBlocking { world.preferences.recordBackupSuccess(world.clock.instant.toEpochMilli(), "a.tgbak") }
        compose.awaitText("Poslednji uspešan backup", substring = true)
        assertTrue(hasNode("16. novembar 2026"))
    }

    @Test
    fun `bez lozinke je napravi backup sada ugasen, a obrazac trazi dva unosa i pokazuje upozorenje`() {
        show()
        compose.onNodeWithTag(BACKUP_NOW_TAG).performScrollTo().assertIsNotEnabled()
        assertTrue(hasNode("Prvo postavi backup lozinku."))

        tap(BACKUP_PASSWORD_OPEN_TAG)

        compose.onNodeWithTag(BACKUP_PASSWORD_WARNING_TAG).assertIsDisplayed()
        assertTrue(hasNode("Lozinka ne može da se povrati"))
        assertTrue(hasNode("menadžeru lozinki"))
        compose.onNodeWithTag(BACKUP_PASSWORD_SUBMIT_TAG).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(BACKUP_PASSWORD_FIELD_TAG).performTextInput(password)
        compose.onNodeWithTag(BACKUP_PASSWORD_SUBMIT_TAG).performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag(BACKUP_PASSWORD_CONFIRM_TAG).performTextInput(password)
        compose.onNodeWithTag(BACKUP_PASSWORD_SUBMIT_TAG).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `kratka lozinka daje gresku sa minimumom 12, razlicit unos daje gresku poklapanja`() {
        show()
        tap(BACKUP_PASSWORD_OPEN_TAG)
        compose.onNodeWithTag(BACKUP_PASSWORD_FIELD_TAG).performTextInput("kratka")
        compose.onNodeWithTag(BACKUP_PASSWORD_CONFIRM_TAG).performTextInput("kratka")
        tap(BACKUP_PASSWORD_SUBMIT_TAG)
        compose.awaitText("najmanje 12 znakova", substring = true)
        assertFalse(world.passwordStore.exists())

        compose.onNodeWithTag(BACKUP_PASSWORD_FIELD_TAG).performTextInput(" je sada dovoljno duga")
        tap(BACKUP_PASSWORD_SUBMIT_TAG)
        compose.awaitText("Dva unosa se ne poklapaju.")
        assertFalse(world.passwordStore.exists())
    }

    @Test
    fun `lozinka se cuva, obrazac nestaje, a lozinka se nikad ne prikazuje`() {
        show()
        tap(BACKUP_PASSWORD_OPEN_TAG)
        compose.onNodeWithTag(BACKUP_PASSWORD_FIELD_TAG).performTextInput(password)
        compose.onNodeWithTag(BACKUP_PASSWORD_CONFIRM_TAG).performTextInput(password)
        tap(BACKUP_PASSWORD_SUBMIT_TAG)

        compose.awaitText("Lozinka je sačuvana", substring = true)
        assertTrue(world.passwordStore.exists())
        assertTrue(hasNode("Lozinka je postavljena. Iz bezbednosti se nikad ne prikazuje."))
        assertFalse(hasNode(password))
        compose
            .onAllNodesWithText("Promeni lozinku")
            .fetchSemanticsNodes()
            .isNotEmpty()
            .let(::assertTrue)
        // Posle čuvanja dugme "Napravi backup sada" je dostupno.
        compose.onNodeWithTag(BACKUP_NOW_TAG).performScrollTo().assertIsEnabled()
    }

    @Test
    fun `izbor rezima menja prikaz, folder dugme postoji samo u folder rezimu`() {
        show()
        compose.onNodeWithTag(BACKUP_FOLDER_BUTTON_TAG).performScrollTo().assertIsDisplayed()
        assertTrue(hasNode("Folder nije izabran."))

        tap(BACKUP_MODE_FILE_TAG)
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Izaberi folder")).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(BackupMode.FILE_BY_FILE, runBlocking { world.preferences.backupMode.first() })
    }

    @Test
    fun `napravi backup sada izvozi u izabrani folder i javlja ime fajla`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupFolderUri("content://fake/tree/backup") }
        show()

        tap(BACKUP_NOW_TAG)

        compose.awaitText("Backup je napravljen i proveren", substring = true)
        assertEquals(1, world.storage.files.size)
        assertTrue(hasNode("trening-backup-20261116-0900.tgbak"))
    }

    @Test
    fun `napravi backup sada trosi zahtev pri otvaranju pickera za novi fajl`() {
        world.passwordStore.set(password)
        runBlocking { world.preferences.setBackupMode(BackupMode.FILE_BY_FILE) }
        val model = world.viewModel()
        show(model)

        tap(BACKUP_NOW_TAG)

        var started: Intent? = null
        compose.waitUntil(5_000) {
            started = shadowOf(compose.activity).nextStartedActivityForResult?.intent
            started != null
        }
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, requireNotNull(started).action)
        compose.waitForIdle()
        assertNull(model.state.value.documentRequest)
    }

    @Test
    fun `automatski nedeljni backup je prekidac sa tekstom i javlja raspored`() {
        show()

        tap(BACKUP_AUTO_TAG)

        compose.waitUntil(5_000) { world.scheduleCalls == 1 }
        assertFalse(runBlocking { world.preferences.backupAutoEnabled.first() })
        assertTrue(hasNode("Automatski nedeljni backup"))
    }

    @Test
    fun `ulaz u Vrati iz backupa postoji i radi`() {
        show()

        tap(BACKUP_RESTORE_TAG)

        assertTrue(restoreOpened)
    }

    @Test
    fun `dugmad su najmanje 48dp, glavno 56dp, bez horizontalnog skrolovanja na fontScale 2`() {
        world.passwordStore.set(password)
        show()

        compose.onNodeWithTag(BACKUP_NOW_TAG).performScrollTo().assertHeightIsAtLeast(56.dp)
        compose.onNodeWithTag(BACKUP_PASSWORD_OPEN_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(BACKUP_RESTORE_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.onNodeWithTag(BACKUP_FOLDER_BUTTON_TAG).performScrollTo().assertHeightIsAtLeast(48.dp)
        compose.assertNoHorizontalScroll()
    }
}
