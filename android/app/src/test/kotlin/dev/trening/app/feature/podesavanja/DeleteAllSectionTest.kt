package dev.trening.app.feature.podesavanja

import android.content.Context
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.R
import dev.trening.app.feature.backup.BackupResult
import dev.trening.app.feature.backup.DbKeyProvider
import dev.trening.app.feature.kljuc.DataEraser
import dev.trening.app.feature.kljuc.EraseOutcome
import dev.trening.app.feature.kljuc.FakeEraser
import dev.trening.app.feature.kljuc.FakeKljucSessions
import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.data.backup.BackupFailureReason
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_CONFIRM_INPUT_TAG
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.CoroutineScope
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
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * "Obriši sve podatke" (T070): ponuda kopije, dijalog sa upozorenjem i kucanjem "OBRIŠI", pa biometrija. Bez
 * `@GraphicsMode(NATIVE)`: polje za unos u prozoru dijaloga u NATIVE modu ne miruje (kao `TgConfirmDialogTypedTest`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DeleteAllSectionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val dispatcher = UnconfinedTestDispatcher()
    private val sessions = FakeKljucSessions()
    private val eraser = FakeEraser()
    private var identity: () -> OpenResult<ByteArray> = { OpenResult.Success(ByteArray(32) { 1 }) }
    private val exported = mutableListOf<String>()
    private var exportResult: BackupResult = BackupResult.Success("trening-backup.tgbak", 10)
    private var jsonRequests = 0
    private val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    private lateinit var model: DeleteAllViewModel

    @Before
    fun prepare() {
        Dispatchers.setMain(dispatcher)
        val useCase =
            DeleteAllDataUseCase(
                dbKeys = DbKeyProvider { identity() },
                sessions = sessions,
                eraser = eraser,
                scope = CoroutineScope(dispatcher),
            )
        model =
            DeleteAllViewModel(
                delete = { useCase },
                exportBackup = { uri ->
                    exported += uri
                    exportResult
                },
                suggestedBackupName = { "trening-backup-test.tgbak" },
            )
        compose.setContent {
            TgTheme {
                val state by model.state.collectAsStateWithLifecycle()
                Column {
                    DeleteAllSection(
                        state = state,
                        suggestedBackupName = model::suggestedBackupFileName,
                        onStart = model::start,
                        onCancel = model::cancel,
                        onPickBackupFile = model::backupFilePicked,
                        onExportJson = { jsonRequests++ },
                        onContinue = model::continueToConfirmation,
                        onConfirm = { model.confirm(DataEraser.CONFIRMATION_WORD, it) },
                        authenticator = authenticator,
                    )
                }
            }
        }
    }

    @After
    fun cleanUp() {
        Dispatchers.resetMain()
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    private fun clickDelete() = compose.onNodeWithTag(DELETE_ALL_BUTTON_TAG).performClick()

    private fun continueToConfirmation() {
        compose.onNodeWithTag(DELETE_ALL_OFFER_CONTINUE_TAG).performClick()
        compose.waitForIdle()
    }

    @Test
    fun prvoSeNudiKopijaPaTekTadaPotvrda() {
        clickDelete()

        compose.onNodeWithTag(DELETE_ALL_OFFER_TAG).assertIsDisplayed()
        compose.onNodeWithTag(DELETE_ALL_OFFER_BACKUP_TAG).assertIsDisplayed()
        compose.onNodeWithTag(DELETE_ALL_OFFER_JSON_TAG).assertIsDisplayed()
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertDoesNotExist()
        assertEquals(0, eraser.calls)

        continueToConfirmation()
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        assertEquals(DeleteAllState.Confirming, model.state.value)
    }

    @Test
    fun dijalogKazeDaSeNeMozeVratitiIDaFajloviNaDriveuOstaju() {
        clickDelete()
        continueToConfirmation()

        val body = text(R.string.obrisi_confirm_body)
        assertTrue(body.contains("ne može da se poništi"))
        assertTrue(body.contains("Drive"))
        assertTrue(body.contains("OBRIŠI"))
        compose.onNode(hasText(body)).assertIsDisplayed()
    }

    @Test
    fun pogresnaRecNeOmogucavaBrisanje() {
        clickDelete()
        continueToConfirmation()
        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("obriši")

        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        assertEquals(0, eraser.calls)
        assertEquals(0, sessions.replaceCalls)
    }

    @Test
    fun tacnaRecIPotvrdaIdentitetaBrisu() {
        clickDelete()
        continueToConfirmation()
        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("OBRIŠI")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(1, sessions.replaceCalls)
        assertEquals(1, eraser.calls)
    }

    @Test
    fun otkazanaBiometrijaNeBriseNistaIPrikazujePoruku() {
        identity = { OpenResult.Failure(DbOpenFailure.NotAuthenticated) }
        clickDelete()
        continueToConfirmation()
        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("OBRIŠI")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        compose.waitForIdle()

        assertEquals(0, eraser.calls)
        assertEquals(DeleteAllState.Failed(DeleteAllFailure.NOT_AUTHENTICATED), model.state.value)
        compose.onNodeWithTag(DELETE_ALL_STATUS_TAG).assertIsDisplayed()
        compose.onNode(hasText(text(R.string.obrisi_failed_not_authenticated))).assertExists()
    }

    @Test
    fun odustajanjeNaPonudiIliPotvrdiNeBriseNista() {
        clickDelete()
        compose.onNode(hasText(text(R.string.obrisi_offer_cancel))).performClick()
        compose.waitForIdle()
        assertEquals(DeleteAllState.Idle, model.state.value)

        clickDelete()
        continueToConfirmation()
        model.cancel()
        compose.waitForIdle()
        assertEquals(DeleteAllState.Idle, model.state.value)
        assertEquals(0, eraser.calls)
    }

    @Test
    fun izvozJsonaZatvaraPonuduIPokrecePostojeciTok() {
        clickDelete()
        compose.onNodeWithTag(DELETE_ALL_OFFER_JSON_TAG).performClick()
        compose.waitForIdle()

        assertEquals(1, jsonRequests)
        assertEquals(DeleteAllState.Idle, model.state.value)
        assertEquals(0, eraser.calls)
    }

    @Test
    fun sacuvanBackupSePisePreBrisanja() {
        clickDelete()
        val target = Uri.parse("content://test/trening-backup.tgbak")

        model.backupFilePicked(target)
        compose.waitForIdle()

        assertEquals(listOf(target.toString()), exported)
        assertEquals(DeleteAllState.OfferingExport(DeleteExport.Done), model.state.value)
        compose.onNode(hasText(text(R.string.obrisi_offer_continue_saved))).assertIsDisplayed()
        assertEquals(0, eraser.calls)
    }

    @Test
    fun neuspelBackupNeBrisePaPrikazujeRazlog() {
        exportResult = BackupResult.Failure(BackupFailureReason.NO_PASSWORD)
        clickDelete()

        model.backupFilePicked(Uri.parse("content://test/trening-backup.tgbak"))
        compose.waitForIdle()

        assertEquals(
            DeleteAllState.OfferingExport(DeleteExport.Failed(BackupFailureReason.NO_PASSWORD)),
            model.state.value,
        )
        compose.onNode(hasText(text(R.string.obrisi_export_failed_no_password))).assertIsDisplayed()
        assertEquals(0, eraser.calls)
    }

    @Test
    fun neuspeloBrisanjeSePrijavljuje() {
        eraser.outcome = EraseOutcome.DATABASE_NOT_DELETED
        clickDelete()
        continueToConfirmation()
        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("OBRIŠI")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).performClick()
        compose.waitForIdle()

        assertEquals(1, eraser.calls)
        assertEquals(DeleteAllState.Failed(DeleteAllFailure.DATABASE_NOT_DELETED), model.state.value)
    }
}
