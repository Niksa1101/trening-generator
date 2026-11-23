package dev.trening.app.feature.kljuc

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.R
import dev.trening.app.lock.FakeAuthenticator
import dev.trening.data.security.DbOpenFailure
import dev.trening.designsystem.component.TG_CONFIRM_BUTTON_TAG
import dev.trening.designsystem.component.TG_CONFIRM_INPUT_TAG
import dev.trening.designsystem.component.TG_DISMISS_BUTTON_TAG
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Dijalog "Počni od nule" (T070): potvrda kucanjem "OBRIŠI". Namerno bez `@GraphicsMode(NATIVE)`: polje za unos u
 * prozoru dijaloga u NATIVE modu nikad ne miruje (isto kao `TgConfirmDialogTypedTest`).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class KljucNevaziStartOverDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val dispatcher = UnconfinedTestDispatcher()
    private val sessions = FakeKljucSessions()
    private val eraser = FakeEraser()

    @Before
    fun prepare() {
        Dispatchers.setMain(dispatcher)
        val failure = DbOpenFailure.KeyInvalidated
        val useCase =
            KljucNevaziUseCase(
                escrow = escrowStore(folder.root, null),
                databaseExists = { true },
                sessions = sessions,
                eraser = eraser,
                scope = CoroutineScope(dispatcher),
                io = dispatcher,
            )
        val model = KljucNevaziViewModel(useCase, failure)
        compose.setContent {
            TgTheme {
                KljucNevaziContent(
                    failure = failure,
                    options = useCase.options(failure),
                    model = model,
                    onRestore = {},
                    onBack = {},
                    authenticator = FakeAuthenticator(),
                )
            }
        }
    }

    @After
    fun cleanUp() {
        Dispatchers.resetMain()
    }

    private fun text(id: Int): String = ApplicationProvider.getApplicationContext<Context>().getString(id)

    @Test
    fun dugmeZaPotvrduJeIskljucenoDokSeNeUkucaObrisi() {
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        compose.onNode(hasText(text(R.string.kljuc_start_over_dialog_body), substring = true)).assertIsDisplayed()

        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("obriši")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsNotEnabled()
        assertEquals(0, eraser.calls)
        assertEquals(0, sessions.replaceCalls)
    }

    @Test
    fun pocniOdNuleBrisePosleKucanjaObrisi() {
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TG_CONFIRM_INPUT_TAG).performTextInput("OBRIŠI")
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertIsEnabled().performClick()
        compose.waitForIdle()

        assertEquals(1, eraser.calls)
        assertEquals(1, sessions.replaceCalls)
    }

    @Test
    fun odustajanjeNeBrisaNista() {
        compose.onNodeWithTag(KLJUC_START_OVER_TAG).performScrollTo().performClick()
        compose.onNodeWithTag(TG_DISMISS_BUTTON_TAG).performClick()
        compose.onNodeWithTag(TG_CONFIRM_BUTTON_TAG).assertDoesNotExist()
        assertEquals(0, eraser.calls)
    }
}
