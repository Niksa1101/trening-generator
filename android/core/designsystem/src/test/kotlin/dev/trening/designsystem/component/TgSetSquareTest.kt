package dev.trening.designsystem.component

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasAnySibling
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgSetSquareTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private fun stateIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun stateDescriptionsNameSetPartAndState() {
        composeRule.setCoreContent {
            TgSetSquareGroup(
                title = "JR 1–6",
                states = listOf(TgSetState.Done, TgSetState.Active, TgSetState.Pending, TgSetState.Skipped),
            ) {
                TgSetSquare("1", TgSetState.Done, onClick = {}, setNumber = 2, partNumber = 1)
                TgSetSquare("2", TgSetState.Active, onClick = {}, setNumber = 2, partNumber = 2)
                TgSetSquare("3", TgSetState.Pending, onClick = {}, setNumber = 2, partNumber = 3)
                TgSetSquare("4", TgSetState.Skipped, onClick = {}, setNumber = 2, partNumber = 4)
                TgSetSquare("12", TgSetState.Done, onClick = {}, setNumber = 3)
            }
        }
        composeRule.onNodeWithText("1").assert(stateIs("Serija 2, deo 1, urađeno"))
        composeRule.onNodeWithText("2").assert(stateIs("Serija 2, deo 2, aktivna"))
        composeRule.onNodeWithText("3").assert(stateIs("Serija 2, deo 3, nije urađeno"))
        composeRule.onNodeWithText("4").assert(stateIs("Serija 2, deo 4, preskočeno"))
        composeRule.onNodeWithText("12").assert(stateIs("Serija 3, urađeno"))
        composeRule.onNodeWithText("JR 1–6").assertExists()
    }

    @Test
    fun squareIsTrainingSizeAndClickable() {
        var clicks = 0
        composeRule.setCoreContent { TgSetSquare("12", TgSetState.Pending, onClick = { clicks++ }, setNumber = 1) }
        composeRule
            .onNodeWithText("12")
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun longClickEditsActualCount() {
        var longClicks = 0
        composeRule.setCoreContent {
            TgSetSquare(
                label = "12",
                state = TgSetState.Done,
                onClick = {},
                setNumber = 1,
                onLongClick = { longClicks++ },
                onLongClickLabel = "Izmeni broj",
            )
        }
        composeRule.onNodeWithText("12").performTouchInput { longClick() }
        assertEquals(1, longClicks)
    }

    @Test
    fun worksAtFontScaleTwo() {
        val states = List(6) { TgSetState.Done }
        composeRule.setCoreContent {
            TgSetSquareGroup(title = "Krug 1", states = states) {
                states.forEachIndexed { i, state -> TgSetSquare("${i + 1}", state, onClick = {}, setNumber = i + 1) }
            }
        }
        composeRule.onNode(hasText("6")).assertWidthIsAtLeast(56.dp).assertHeightIsAtLeast(56.dp)
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun activeSquareIsMarkedByShapeNotOnlyColor() {
        composeRule.setCoreContent {
            TgSetSquare("1", TgSetState.Done, onClick = {}, setNumber = 1)
            TgSetSquare("2", TgSetState.Active, onClick = {}, setNumber = 2)
            TgSetSquare("3", TgSetState.Pending, onClick = {}, setNumber = 3)
        }
        val markers = composeRule.onAllNodesWithTag(TG_SET_ACTIVE_MARKER_TAG, useUnmergedTree = true)
        assertEquals(1, markers.fetchSemanticsNodes().size)
        markers[0].assertExists()
        composeRule
            .onNodeWithTag(TG_SET_ACTIVE_MARKER_TAG, useUnmergedTree = true)
            .assert(hasAnySibling(hasText("2")))
    }

    @Test
    fun groupShowsStateSentence() {
        val states =
            listOf(TgSetState.Done, TgSetState.Done, TgSetState.Active, TgSetState.Pending, TgSetState.Pending)
        composeRule.setCoreContent {
            TgSetSquareGroup(title = "Serije 5 × 8", states = states) {
                states.forEachIndexed { i, state -> TgSetSquare("8", state, onClick = {}, setNumber = i + 1) }
            }
        }
        composeRule.onNodeWithTag(TG_SET_GROUP_SUMMARY_TAG).assertTextEquals("Urađeno 2 od 5 · sada serija 3")
    }

    @Test
    fun sentenceCoversDoneAndSkippedStates() {
        assertEquals(
            SetGroupCounts(done = 5, total = 5, skipped = 0, activeNumber = null),
            setGroupCounts(
                List(5) {
                    TgSetState.Done
                },
            ),
        )
        assertEquals(
            SetGroupCounts(done = 1, total = 3, skipped = 1, activeNumber = 3),
            setGroupCounts(listOf(TgSetState.Done, TgSetState.Skipped, TgSetState.Active)),
        )
        composeRule.setCoreContent {
            TgSetSquareGroup(title = "Završeno", states = List(5) { TgSetState.Done }) {}
            TgSetSquareGroup(
                title = "Sa preskokom",
                states = listOf(TgSetState.Done, TgSetState.Skipped, TgSetState.Active),
            ) {}
        }
        composeRule.onNodeWithText("Urađeno 5 od 5").assertExists()
        composeRule.onNodeWithText("Urađeno 1 od 3 · preskočeno 1 · sada serija 3").assertExists()
    }

    @Test
    fun sentenceAndActiveMarkerAreNotClippedAtFontScaleTwo() {
        val states = listOf(TgSetState.Done, TgSetState.Skipped, TgSetState.Active, TgSetState.Pending)
        composeRule.setCoreContent {
            TgSetSquareGroup(title = "Serije 4 × 12", states = states) {
                states.forEachIndexed { i, state -> TgSetSquare("12", state, onClick = {}, setNumber = i + 1) }
            }
        }
        composeRule.onNodeWithTag(TG_SET_GROUP_SUMMARY_TAG).assertExists()
        composeRule.onNodeWithTag(TG_SET_ACTIVE_MARKER_TAG, useUnmergedTree = true).assertExists()
        composeRule.assertCoreNoClipping()
    }
}
