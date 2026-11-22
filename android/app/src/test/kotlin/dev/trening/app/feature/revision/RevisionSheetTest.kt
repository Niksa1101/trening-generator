package dev.trening.app.feature.revision

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RevisionSheetTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var confirms = 0
    private var rejects = 0
    private var recomputes = 0
    private var dismisses = 0

    private fun show(
        state: RevisionSheetState,
        fontScale: Float = 1f,
    ) {
        compose.activity.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                TgTheme {
                    RevisionSheet(
                        state = state,
                        onDismiss = { dismisses++ },
                        onConfirm = { confirms++ },
                        onReject = { rejects++ },
                        onRecompute = { recomputes++ },
                    )
                }
            }
        }
    }

    @Test
    fun `list ima razlog pre-posle i tacno jednu potvrdu`() {
        show(RevisionSheetState.Open(RevisionTestSupport.preview()))
        compose.onNodeWithText("Potvrdi promenu").assertIsDisplayed()
        compose.onNodeWithTag(REVISION_REASON_TAG).assertIsDisplayed()
        compose.onNodeWithText("Sledeća nedelja je rasterećenje.").assertIsDisplayed()
        compose.onNodeWithTag(REVISION_DIFF_TAG).assertIsDisplayed()
        compose.onNodeWithText("Serija ukupno: 214 → 190").assertIsDisplayed()
        compose.onNodeWithText("Kraj ciklusa: 24. jan → 31. jan").assertIsDisplayed()
        compose
            .onAllNodes(
                hasClickAction() and hasText("Potvrdi"),
            ).fetchSemanticsNodes()
            .also { assertEquals(1, it.size) }

        compose.onNodeWithTag(REVISION_CONFIRM_TAG).performScrollTo().performClick()
        assertEquals(1, confirms)
        // Nema dijaloga posle tapa: nema drugog dugmeta za potvrdu.
        compose
            .onAllNodes(
                hasClickAction() and hasText("Potvrdi"),
            ).fetchSemanticsNodes()
            .also { assertEquals(1, it.size) }
        assertEquals(0, rejects)
    }

    @Test
    fun `odbijanje je odvojena akcija i potvrda je zakljucana dok traje`() {
        show(RevisionSheetState.Open(RevisionTestSupport.preview()))
        compose.onNodeWithTag(REVISION_REJECT_TAG).performScrollTo().performClick()
        assertEquals(1, rejects)
        assertEquals(0, confirms)
    }

    @Test
    fun `zauzeto stanje onemogucava obe komande`() {
        show(RevisionSheetState.Open(RevisionTestSupport.preview(), busy = true))
        compose.onNodeWithTag(REVISION_CONFIRM_TAG).assertIsNotEnabled()
        compose.onNodeWithTag(REVISION_REJECT_TAG).assertIsNotEnabled()
    }

    @Test
    fun `radi i pri fontScale 2`() {
        show(RevisionSheetState.Open(RevisionTestSupport.preview()), fontScale = 2f)
        compose
            .onNodeWithTag(REVISION_CONFIRM_TAG)
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertEquals(1, confirms)
    }

    @Test
    fun `zastareo predlog javlja da se stanje promenilo i nudi ponovno racunanje`() {
        show(RevisionSheetState.Stale(canRecompute = true))
        compose.onNodeWithText("Stanje se promenilo").assertIsDisplayed()
        compose
            .onAllNodes(
                hasText("Potvrdi") and hasClickAction(),
            ).fetchSemanticsNodes()
            .also { assertEquals(0, it.size) }
        compose.onNodeWithTag(REVISION_RECOMPUTE_TAG).performScrollTo().performClick()
        assertEquals(1, recomputes)
    }

    @Test
    fun `zastareo predlog bez izvora racunanja nema dugme`() {
        show(RevisionSheetState.Stale(canRecompute = false))
        compose.onNodeWithTag(REVISION_STALE_TAG).assertIsDisplayed()
        compose.onAllNodes(hasText("Izračunaj ponovo")).fetchSemanticsNodes().also { assertEquals(0, it.size) }
    }

    @Test
    fun `ishod i greska se prikazuju tekstom`() {
        show(RevisionSheetState.Decided(RevisionOutcome.CONFIRMED, RevisionTestSupport.preview()))
        compose.onNodeWithText("Promena je potvrđena").assertIsDisplayed()
    }

    @Test
    fun `greska ostaje na predlogu`() {
        show(RevisionSheetState.Open(RevisionTestSupport.preview(), failed = true))
        compose.onNodeWithTag(REVISION_FAILED_TAG).assertIsDisplayed()
        compose.onNodeWithTag(REVISION_CONFIRM_TAG).performScrollTo().performClick()
        assertEquals(1, confirms)
    }
}
