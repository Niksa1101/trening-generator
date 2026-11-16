package dev.trening.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.trening.app.ui.placeholderTag
import org.junit.Rule
import org.junit.Test

class MainActivityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun startsOnDanas() {
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertExists()
    }
}
