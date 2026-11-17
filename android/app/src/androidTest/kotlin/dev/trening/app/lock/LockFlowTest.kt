package dev.trening.app.lock

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.MainActivity
import dev.trening.app.R
import dev.trening.app.ui.placeholderTag
import dev.trening.data.db.TreningDatabase
import dev.trening.data.security.KeyManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

private fun dataComposablesCount(rule: androidx.compose.ui.test.junit4.ComposeTestRule): Int =
    rule.onAllNodes(hasTestTag(placeholderTag("Danas"))).fetchSemanticsNodes().size

/** AT31 na emulatoru: pravi `ProcessLifecycleOwner` i prava `Activity`, lažna sesija i monotoni sat. */
class AutoLockInstrumentedTest {
    private val unlocked = UnlockedContainerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(unlocked).around(composeRule)

    private fun background(awayMinutes: Long) {
        val scenario = composeRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
        // ProcessLifecycleOwner javlja ON_STOP tek 700 ms posle poslednjeg stop-a Activity-ja.
        Thread.sleep(PROCESS_STOP_DELAY_MS)
        unlocked.elapsed.advanceMinutes(awayMinutes)
        scenario.moveToState(Lifecycle.State.RESUMED)
        composeRule.waitForIdle()
    }

    @Test
    fun povratakPosleViseOdOpcijeZakljucavaIBezPodataka() {
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertExists()
        background(awayMinutes = 6)
        composeRule.onNodeWithTag(lockScreenTag("Locked")).assertExists()
        assertEquals(0, dataComposablesCount(composeRule))
    }

    @Test
    fun povratakPreIstekaOpcijeOstavljaAplikacijuOtvorenom() {
        background(awayMinutes = 4)
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertExists()
    }

    private companion object {
        const val PROCESS_STOP_DELAY_MS = 1_200L
    }
}

/** Telefon bez zaključavanja ekrana (emulator Pixel_9_Pro_XL ga nema): uputstvo, bez ključa (F1.4). */
class NoScreenLockInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun prikazujeUputstvoINePraviKljuc() {
        assumeFalse("treba telefon bez zaključavanja ekrana", isDeviceSecure())
        composeRule.onNodeWithTag(lockScreenTag("NoScreenLock")).assertExists()
        assertEquals(0, dataComposablesCount(composeRule))
        val keys = KeyManager.production(context)
        assertFalse(keys.hasKek())
        assertFalse(KeyManager.keyFile(context).exists())
    }

    private fun isDeviceSecure(): Boolean = KeyguardScreenLockCheck(context).isDeviceSecure()
}

/**
 * Pravi tok sa pravim Keystore-om i `BiometricPrompt`-om: "Počni od nule" → potvrda → prazna aplikacija. Traži
 * telefon sa PIN-om i upisanim otiskom (emulator: `adb -e emu finger touch 1` kad se prompt pojavi); na uređaju
 * bez zaključavanja ekrana se preskače. Pokreće se ručno, jer potvrdu daje čovek.
 */
class RealFirstStartInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun pocniOdNuleOtvaraPraznuAplikaciju() {
        assumeTrue("treba telefon sa zaključavanjem ekrana", KeyguardScreenLockCheck(context).isDeviceSecure())
        assumeFalse("podaci već postoje", KeyManager.production(context).hasWrappedKey())
        try {
            composeRule.onNodeWithText(context.getString(R.string.lock_first_fresh)).performClick()
            composeRule.waitUntil(PROMPT_TIMEOUT_MS) {
                composeRule.onAllNodes(hasTestTag(placeholderTag("Danas"))).fetchSemanticsNodes().isNotEmpty()
            }
        } finally {
            val keys = KeyManager.production(context)
            keys.deleteKek()
            keys.deleteKeyFile()
            context.getDatabasePath(TreningDatabase.FILE_NAME).delete()
        }
    }

    private companion object {
        const val PROMPT_TIMEOUT_MS = 90_000L
    }
}
