package dev.trening.app.feature.podesavanja

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.unit.Density
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.podesavanja.export.ExportJsonUseCase
import dev.trening.app.lock.LockFixture
import dev.trening.app.lock.unlockFresh
import dev.trening.app.time.FakeAppClock
import dev.trening.data.prefs.AppPreferences
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Zajednička priprema testova Podešavanja: pravi DataStore u privremenom folderu, otključanu lažnu sesiju
 * (`SessionManager` sa lažnim opener-om) i `AppContainer` koji ih koristi. Ekran se crta sa `fontScale` 2.0.
 */
internal class PodesavanjaFixture(
    folder: File,
) {
    val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val preferences =
        AppPreferences(PreferenceDataStoreFactory.create(scope = scope) { File(folder, "prefs.preferences_pb") })
    val lock = LockFixture(CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)).also { it.unlockFresh() }
    val clock = FakeAppClock()
    val app =
        AppContainer(context, clock, preferencesFactory = { preferences }, sessionManagerFactory = { lock.manager })

    fun dependencies(exportJson: ExportJsonUseCase? = null): PodesavanjaDependencies =
        if (exportJson == null) {
            PodesavanjaDependencies(app, SessionContainer())
        } else {
            PodesavanjaDependencies(app, SessionContainer(), exportJson = exportJson)
        }

    fun close() {
        scope.cancel()
    }
}

internal fun ComposeContentTestRule.showAtFontScale2(content: @Composable () -> Unit) {
    setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
            TgTheme { content() }
        }
    }
}

/** Nijedan element se ne skroluje vodoravno (nema horizontalnog skrolovanja na 360dp). */
internal fun ComposeContentTestRule.assertNoHorizontalScroll() {
    onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange)).assertCountEquals(0)
}

/**
 * Čeka da DataStore upis (u pozadini) postane vidljiv. `runBlocking` unutar `waitUntil` ne radi pouzdano, pa se
 * uslov proverava petljom sa kratkim čekanjem.
 */
internal fun ComposeContentTestRule.awaitPreference(condition: suspend () -> Boolean) {
    val deadline = System.currentTimeMillis() + 5_000
    while (!runBlocking { condition() }) {
        check(System.currentTimeMillis() < deadline) { "Podešavanje nije sačuvano" }
        Thread.sleep(50)
        waitForIdle()
    }
}
