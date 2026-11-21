package dev.trening.app.lock

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.MainActivity
import dev.trening.app.R
import dev.trening.app.TreningApp
import dev.trening.app.ui.placeholderTag
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.security.KeyManager
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

private fun dataComposablesCount(rule: ComposeTestRule): Int =
    rule.onAllNodes(hasTestTag(placeholderTag("Danas"))).fetchSemanticsNodes().size

/** AT31 sa pravom `Activity`, lažnom sesijom i monotonim satom. */
class AutoLockInstrumentedTest {
    private val unlocked = UnlockedContainerRule()
    private val composeRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(unlocked).around(composeRule)

    private fun background(awayMinutes: Long) {
        val scenario = composeRule.activityRule.scenario
        scenario.moveToState(Lifecycle.State.CREATED)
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
        assumeFreshSecureEmulator()
        try {
            startFresh(composeRule)
        } finally {
            cleanUpRealDatabase(composeRule)
        }
    }
}

/** Prvi prompt otvara novu bazu, drugi ponovo otvara isti SQLCipher fajl. Daje se proba otiska za oba prompta. */
class RealReunlockInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun posleZakljucavanjaOtvaraPostojecuBazuSaIstimPodacima() {
        assumeFreshSecureEmulator()
        val app = (context.applicationContext as TreningApp).container
        val manager = app.sessionManager
        try {
            startFresh(composeRule)
            val old = (manager.state.value as LockState.Unlocked).session
            val auditId =
                runBlocking {
                    old.auditDao.insertAuditLog(
                        AuditLogEntity(
                            entityType = AuditEntity.APP,
                            entityId = 1,
                            event = "test_reunlock",
                            source = ChangeSource.SYSTEM,
                            occurredAt = app.clock.now(),
                            localDate = app.clock.today(),
                        ),
                    )
                }
            composeRule.runOnIdle { manager.lock() }
            composeRule.waitUntil(PROMPT_TIMEOUT_MS) {
                old.isClosed && (manager.state.value as? LockState.Unlocked)?.session?.let { it !== old } == true
            }
            val reopened = (manager.state.value as LockState.Unlocked).session
            assertEquals("test_reunlock", runBlocking { reopened.auditDao.auditLog(auditId)?.event })
            composeRule.onNodeWithTag(placeholderTag("Danas")).assertExists()
        } finally {
            cleanUpRealDatabase(composeRule)
        }
    }
}

private const val PROMPT_TIMEOUT_MS = 90_000L

private fun assumeFreshSecureEmulator() {
    assumeTrue("treba emulator sa zaključavanjem ekrana", KeyguardScreenLockCheck(context).isDeviceSecure())
    assumeFalse("podaci već postoje", KeyManager.production(context).hasWrappedKey())
    assumeFalse("baza već postoji", context.getDatabasePath(TreningDatabase.FILE_NAME).exists())
}

private fun startFresh(rule: ComposeTestRule) {
    rule.onNodeWithText(context.getString(R.string.lock_first_fresh)).performClick()
    rule.waitUntil(PROMPT_TIMEOUT_MS) { dataComposablesCount(rule) > 0 }
}

private fun cleanUpRealDatabase(rule: AndroidComposeTestRule<ActivityScenarioRule<MainActivity>, MainActivity>) {
    val manager = (context.applicationContext as TreningApp).container.sessionManager
    rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    val session = (manager.state.value as? LockState.Unlocked)?.session
    if (session != null) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { manager.lock() }
        rule.waitUntil(PROMPT_TIMEOUT_MS) { session.isClosed }
    }
    val keys = KeyManager.production(context)
    keys.deleteKek()
    keys.deleteKeyFile()
    context.deleteDatabase(TreningDatabase.FILE_NAME)
}
