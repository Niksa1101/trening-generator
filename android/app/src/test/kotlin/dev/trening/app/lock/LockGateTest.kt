package dev.trening.app.lock

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.R
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.Restore
import dev.trening.app.feature.kljuc.KLJUC_RESTORE_TAG
import dev.trening.app.feature.kljuc.KLJUC_SCREEN_TAG
import dev.trening.app.feature.kljuc.KLJUC_START_OVER_TAG
import dev.trening.app.nav.AppRoute
import dev.trening.app.time.FakeAppClock
import dev.trening.data.prefs.LockTimeout
import dev.trening.data.security.DbOpenFailure
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Kapija zaključavanja: ekrani, AT31 (nema composable-a sa podacima pre otključavanja) i ViewModel-i sesije. */
@RunWith(RobolectricTestRunner::class)
class LockGateTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private var startRoute: AppRoute? = null
    private var vm: GateViewModel? = null

    class GateViewModel : ViewModel() {
        var cleared = false

        public override fun onCleared() {
            cleared = true
        }
    }

    private fun fixture(
        stored: Boolean = true,
        secure: Boolean = true,
        timeout: LockTimeout = LockTimeout.FIVE_MINUTES,
        closeDatabase: (SessionContainer) -> Unit = SessionContainer::closeDatabase,
    ) = LockFixture(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined), stored, secure, timeout, closeDatabase)

    private fun show(fixture: LockFixture) {
        val app = AppContainer(context, FakeAppClock(), sessionManagerFactory = { fixture.manager })
        composeRule.setContent {
            TgTheme {
                LockGate(app, authenticator = fixture.authenticator, autoPrompt = false) { entry ->
                    startRoute = entry.startRoute
                    vm = viewModel<GateViewModel> { GateViewModel() }
                    Box(Modifier.testTag(DATA_TAG)) { Text("DATA") }
                }
            }
        }
    }

    private fun text(
        @StringRes id: Int,
    ): String = context.getString(id)

    private fun click(
        @StringRes id: Int,
    ) {
        composeRule.onNodeWithText(text(id)).performClick()
        composeRule.waitForIdle()
    }

    private fun assertScreen(name: String) {
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(lockScreenTag(name)).assertIsDisplayed()
        assertNoData()
    }

    private fun assertNoData() {
        assertEquals(0, composeRule.onAllNodes(hasTestTag(DATA_TAG)).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(hasText("DATA")).fetchSemanticsNodes().size)
    }

    private fun awaitCloseTransition(tag: String) {
        val screen = composeRule.onNodeWithTag(tag)
        composeRule.waitUntil("ekran $tag je prikazan", timeoutMillis = 10_000) { screen.isDisplayed() }
    }

    @Test
    fun telefonBezZakljucavanjaPrikazujeUputstvoBezKljuca() {
        val f = fixture(stored = false, secure = false)
        show(f)
        assertScreen("NoScreenLock")
        composeRule.onNodeWithText(text(R.string.lock_noscreen_step2)).assertIsDisplayed()
        assertEquals(0, f.opener.createCalls)
        assertEquals(0, f.authenticator.calls)

        // Posle postavljanja zakljucavanja "Proveri ponovo" vodi na prvi start.
        f.screenLock.secure = true
        click(R.string.lock_noscreen_recheck)
        assertScreen("FirstStart")
        assertEquals(0, f.opener.createCalls)
    }

    @Test
    fun pocniOdNuleOtvaraAplikaciju() {
        val f = fixture(stored = false)
        show(f)
        assertScreen("FirstStart")
        click(R.string.lock_first_fresh)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
        assertEquals(1, f.opener.createCalls)
        assertNull(startRoute)
    }

    @Test
    fun imamBackupOtvaraRestoreKaoPocetnuRutu() {
        val f = fixture(stored = false)
        show(f)
        click(R.string.lock_first_backup)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
        assertEquals(Restore, startRoute)
    }

    @Test
    fun otkljucavanjeOtvaraAplikaciju() {
        val f = fixture(stored = true)
        show(f)
        assertScreen("Locked")
        click(R.string.lock_unlock)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
        assertEquals(1, f.opener.unlockCalls)
    }

    @Test
    fun at31PosleVisePozadineNemaNijednogComposableaSaPodacima() {
        val f = fixture(stored = true)
        show(f)
        click(R.string.lock_unlock)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()

        f.manager.onProcessStopped()
        f.elapsed.advanceMinutes(6)
        f.manager.onProcessStarted()
        assertScreen("Locked")
    }

    @Test
    fun krajeOdOpcijeOstavljaAplikacijuOtvorenom() {
        val f = fixture(stored = true)
        show(f)
        click(R.string.lock_unlock)
        f.manager.onProcessStopped()
        f.elapsed.advanceMinutes(4)
        f.manager.onProcessStarted()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
    }

    @Test
    fun opcijaOdmahZakljucavaPriSvakomPovratku() {
        val f = fixture(stored = true, timeout = LockTimeout.IMMEDIATELY)
        show(f)
        click(R.string.lock_unlock)
        f.manager.onProcessStopped()
        f.manager.onProcessStarted()
        assertScreen("Locked")
    }

    @Test
    fun zakljucavanjeBriseViewModelSesije() {
        val f = fixture(stored = true)
        show(f)
        click(R.string.lock_unlock)
        val first = vm
        assertTrue(first != null && !first.cleared)
        f.manager.lock()
        assertScreen("Locked")
        assertTrue(first?.cleared == true)
        // Novo otkljucavanje pravi novu sesiju i nove ViewModel-e.
        click(R.string.lock_unlock)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
        assertTrue(vm !== first)
    }

    @Test
    fun cekanjePrikazujeZauzetostIListenerNePreskaceZatvaranje() {
        val f = fixture()
        show(f)
        click(R.string.lock_unlock)
        val old = f.opener.created.single()
        val lease = requireNotNull(f.manager.acquire())
        f.manager.addLockListener { error("listener failed") }
        var notified = false
        f.manager.addLockListener { notified = true }
        composeRule.runOnIdle { f.manager.lock() }
        assertScreen("Locked")
        click(R.string.lock_unlock)
        composeRule.onNodeWithText(text(R.string.lock_busy)).assertIsDisplayed()
        composeRule.onNodeWithText(text(R.string.lock_unlock)).assertIsNotEnabled()
        assertEquals(1, f.opener.unlockCalls)
        assertTrue(notified)
        assertFalse(old.isClosed)
        composeRule.runOnIdle { lease.release() }
        awaitCloseTransition(DATA_TAG)
        assertTrue(old.isClosed)
        assertEquals(2, f.opener.unlockCalls)
    }

    @Test
    fun greskaZatvaranjaBlokiraNovoOtvaranjeIZahtevKojiCeka() {
        var closeAttempts = 0
        val f =
            fixture {
                closeAttempts++
                error("close failed")
            }
        show(f)
        click(R.string.lock_unlock)
        val lease = requireNotNull(f.manager.acquire())
        composeRule.runOnIdle { f.manager.lock() }
        assertScreen("Locked")
        click(R.string.lock_unlock)
        composeRule.runOnIdle { lease.release() }
        awaitCloseTransition(lockScreenTag("CloseFailed"))
        assertScreen("CloseFailed")
        composeRule.onNodeWithText(text(R.string.lock_error_close)).assertIsDisplayed()
        f.manager.refresh()
        f.manager.unlock(f.authenticator)
        assertScreen("CloseFailed")
        assertEquals(1, closeAttempts)
        assertEquals(1, f.opener.unlockCalls)
    }

    @Test
    fun posleTriNeuspehaNudiSeKljucNevazi() {
        val f = fixture(stored = true)
        repeat(3) { f.opener.unlockFailures += DbOpenFailure.KeystoreUnavailable }
        show(f)
        click(R.string.lock_unlock)
        click(R.string.lock_unlock)
        composeRule.onNodeWithText(text(R.string.lock_error_keystore)).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText(text(R.string.lock_recovery_open))).fetchSemanticsNodes().size)
        click(R.string.lock_unlock)
        click(R.string.lock_recovery_open)
        composeRule.onNodeWithTag(KLJUC_SCREEN_TAG).assertIsDisplayed()
        // Prolazna greška otvara samo restore: "Počni od nule" se ne nudi (T070, D140).
        composeRule.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
        composeRule.onNodeWithTag(KLJUC_START_OVER_TAG).assertDoesNotExist()
        assertNoData()
    }

    @Test
    fun kvarKljucaOdmahVodiNaKljucNevazi() {
        val f = fixture(stored = true)
        f.opener.unlockFailures += DbOpenFailure.KeyInvalidated
        show(f)
        click(R.string.lock_unlock)
        composeRule.onNodeWithTag(KLJUC_SCREEN_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
        composeRule.onNodeWithTag(KLJUC_START_OVER_TAG).assertExists()
        assertNoData()
    }

    @Test
    fun svakaGreskaKojaTraziOporavakOtvaraKljucNevazi() {
        listOf(
            DbOpenFailure.KeyInvalidated,
            DbOpenFailure.KeyFileMissing,
            DbOpenFailure.KeyFileCorrupt,
            DbOpenFailure.WrongKey,
            DbOpenFailure.DatabaseCorrupt,
        ).forEach { failure ->
            val f = fixture(stored = true)
            f.opener.unlockFailures += failure
            val app = AppContainer(context, FakeAppClock(), sessionManagerFactory = { f.manager })
            f.manager.unlock(f.authenticator)
            assertEquals(LockState.Recovery(failure), f.manager.state.value)
            assertEquals(true, app.kljucNevazi.options(failure).canStartOver)
        }
    }

    @Test
    fun greskeKojeNisuKvarNikadNeOtvarajuKljucNevaziSaBrisanjem() {
        listOf(
            DbOpenFailure.NotAuthenticated,
            DbOpenFailure.KeystoreUnavailable,
            DbOpenFailure.KeyFileReadFailed,
        ).forEach { failure ->
            val f = fixture(stored = true)
            f.opener.unlockFailures += failure
            f.manager.unlock(f.authenticator)
            assertEquals(LockState.Locked(failure, 1), f.manager.state.value)
        }
        val schema = fixture(stored = true)
        schema.opener.unlockFailures += DbOpenFailure.SchemaMismatch
        schema.manager.unlock(schema.authenticator)
        assertEquals(LockState.SchemaMismatch, schema.manager.state.value)
        val write = fixture(stored = false)
        write.opener.createFailures += DbOpenFailure.KeyFileWriteFailed
        write.manager.startFresh(write.authenticator)
        assertEquals(LockState.FirstStart(DbOpenFailure.KeyFileWriteFailed), write.manager.state.value)
    }

    @Test
    fun schemaMismatchNudiAzuriranjeAFirstStartNeVidi() {
        val f = fixture(stored = true)
        f.opener.unlockFailures += DbOpenFailure.SchemaMismatch
        show(f)
        click(R.string.lock_unlock)
        assertScreen("SchemaMismatch")
        composeRule.onNodeWithText(text(R.string.lock_schema_title)).assertIsDisplayed()
        assertEquals(0, composeRule.onAllNodes(hasText(text(R.string.lock_first_fresh))).fetchSemanticsNodes().size)
        assertEquals(0, composeRule.onAllNodes(hasTestTag(KLJUC_SCREEN_TAG)).fetchSemanticsNodes().size)
        click(R.string.lock_schema_retry)
        assertScreen("Locked")
    }

    @Test
    fun keyFileWriteFailedPrikazujePorukuOSlobodnomProstoru() {
        val f = fixture(stored = false)
        f.opener.createFailures += DbOpenFailure.KeyFileWriteFailed
        show(f)
        click(R.string.lock_first_fresh)
        assertScreen("FirstStart")
        composeRule.onNodeWithText(text(R.string.lock_error_write)).assertIsDisplayed()
        click(R.string.lock_first_fresh)
        composeRule.onNodeWithTag(DATA_TAG).assertIsDisplayed()
    }

    private companion object {
        const val DATA_TAG = "podaci"
    }
}
