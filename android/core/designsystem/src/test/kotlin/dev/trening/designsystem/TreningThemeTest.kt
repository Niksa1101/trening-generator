package dev.trening.designsystem

import androidx.compose.material3.Text
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import dev.trening.designsystem.theme.TreningTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

// JUnit 4 + Robolectric kroz vintage engine (TECH 1, Compose UI testovi)
@RunWith(RobolectricTestRunner::class)
class TreningThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themeRendersContent() {
        composeRule.setContent { TreningTheme { Text("Trening") } }
        composeRule.onNodeWithText("Trening").assertExists()
    }
}
