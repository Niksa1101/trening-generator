package dev.trening.app.feature.kljuc

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.R
import dev.trening.app.feature.podesavanja.assertNoHorizontalScroll
import dev.trening.app.feature.podesavanja.showAtFontScale2
import dev.trening.app.lock.FakeAuthenticator
import dev.trening.app.lock.RecoverOutcome
import dev.trening.data.security.DbOpenFailure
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
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Ekran `KljucNevazi` (T070, AT32): tri puta, brisanje samo uz "OBRIŠI" i bez ponude za prolazne greške. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KljucNevaziScreenTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private val sessions = FakeKljucSessions()
    private val eraser = FakeEraser()
    private val authenticator = FakeAuthenticator()
    private var restoreOpened = 0
    private var backs = 0
    private val password = "tačna konjska baterija"

    @Before
    fun prepare() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun cleanUp() {
        Dispatchers.resetMain()
    }

    private fun show(
        failure: DbOpenFailure,
        escrowPassword: String? = password,
        fontScale2: Boolean = false,
    ) {
        val useCase =
            KljucNevaziUseCase(
                escrow = escrowStore(folder.root, escrowPassword),
                databaseExists = { true },
                sessions = sessions,
                eraser = eraser,
                scope = CoroutineScope(dispatcher),
                io = dispatcher,
            )
        val model = KljucNevaziViewModel(useCase, failure)
        val content: @Composable () -> Unit = {
            KljucNevaziContent(
                failure = failure,
                options = useCase.options(failure),
                model = model,
                onRestore = { restoreOpened++ },
                onBack = { backs++ },
                authenticator = authenticator,
            )
        }
        if (fontScale2) {
            compose.showAtFontScale2(content)
        } else {
            compose.setContent { TgTheme { content() } }
        }
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test
    fun kvarKljucaNudiTriPuta() {
        show(DbOpenFailure.KeyInvalidated)

        compose.onNodeWithTag(KLJUC_PASSWORD_TAG).assertExists()
        compose.onNodeWithTag(KLJUC_UNLOCK_TAG).assertExists()
        compose.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).assertExists()
        compose.onNode(hasText(text(R.string.kljuc_intro_key_title))).assertExists()
    }

    @Test
    fun ostecenaBazaNudiRestoreIPocniOdNuleAliNeLozinku() {
        show(DbOpenFailure.DatabaseCorrupt)

        compose.onNodeWithTag(KLJUC_PASSWORD_TAG).assertDoesNotExist()
        compose.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).assertExists()
    }

    private fun assertNoStartOver(failure: DbOpenFailure) {
        show(failure)
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).assertDoesNotExist()
        compose.onNodeWithTag(KLJUC_PASSWORD_TAG).assertDoesNotExist()
        compose.onNodeWithTag(KLJUC_RESTORE_TAG).assertExists()
    }

    @Test
    fun notAuthenticatedNikadNeNudiPocniOdNule() = assertNoStartOver(DbOpenFailure.NotAuthenticated)

    @Test
    fun keystoreUnavailableNikadNeNudiPocniOdNule() = assertNoStartOver(DbOpenFailure.KeystoreUnavailable)

    @Test
    fun schemaMismatchNikadNeNudiPocniOdNule() = assertNoStartOver(DbOpenFailure.SchemaMismatch)

    @Test
    fun keyFileWriteFailedNikadNeNudiPocniOdNule() = assertNoStartOver(DbOpenFailure.KeyFileWriteFailed)

    @Test
    fun pogresnaLozinkaPrikazujePorukuINiStaNeMenja() {
        show(DbOpenFailure.KeyInvalidated)

        compose.onNodeWithTag(KLJUC_PASSWORD_TAG).performScrollTo().performTextInput("druga lozinka ovde")
        compose.onNodeWithTag(KLJUC_UNLOCK_TAG).performScrollTo().performClick()
        compose.waitForIdle()

        compose.onNodeWithTag(KLJUC_MESSAGE_TAG).assertIsDisplayed()
        compose.onNode(hasText(text(R.string.kljuc_error_wrong_password))).assertExists()
        assertTrue(sessions.recoveredKeys.isEmpty())
        assertEquals(0, eraser.calls)
        assertEquals(0, sessions.replaceCalls)
    }

    @Test
    fun tacnaLozinkaPokrecePovratakBezBrisanja() {
        show(DbOpenFailure.KeyInvalidated)
        sessions.recoverOutcome = RecoverOutcome.Opened

        compose.onNodeWithTag(KLJUC_PASSWORD_TAG).performScrollTo().performTextInput(password)
        compose.onNodeWithTag(KLJUC_UNLOCK_TAG).performScrollTo().performClick()
        compose.waitForIdle()

        assertEquals(1, sessions.recoveredKeys.size)
        assertEquals(0, eraser.calls)
    }

    @Test
    fun restoreOtvaraSeIzOpcije() {
        show(DbOpenFailure.WrongKey)

        compose.onNodeWithTag(KLJUC_RESTORE_TAG).performScrollTo().performClick()

        assertEquals(1, restoreOpened)
    }

    @Test
    fun nazadVracaNaZakljucan() {
        show(DbOpenFailure.KeyInvalidated)

        compose.onNode(hasText(text(R.string.common_back))).performClick()

        assertEquals(1, backs)
    }

    @Test
    fun radiNa360dpSaFontomDva() {
        show(DbOpenFailure.KeyInvalidated, fontScale2 = true)

        compose.assertNoHorizontalScroll()
        listOf(KLJUC_UNLOCK_TAG, KLJUC_RESTORE_TAG, KLJUC_START_OVER_TAG).forEach {
            compose.onNodeWithTag(it).performScrollTo().assertHeightIsAtLeast(48.dp)
        }
    }
}
