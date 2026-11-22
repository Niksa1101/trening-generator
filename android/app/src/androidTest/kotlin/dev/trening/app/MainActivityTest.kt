package dev.trening.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.trening.app.feature.danas.DANAS_SCREEN_TAG
import dev.trening.app.lock.UnlockedContainerRule
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class MainActivityTest {
    private val unlocked = UnlockedContainerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(unlocked).around(composeRule)

    @Test
    fun startsOnDanasWhenUnlocked() {
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertExists()
    }
}
