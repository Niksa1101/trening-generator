package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.robolectric.RuntimeEnvironment

/** Širina ekrana za sve testove komponenti (TECH 9.5: bez horizontalnog skrola na 360dp). */
internal const val CORE_QUALIFIERS = "w360dp-h900dp"

/**
 * Renderuje [content] u [TgTheme] sa zadatom širinom ekrana. [fontScale] (ako je zadat) se samo
 * ubacuje u `LocalDensity` kompozicije; prozori dijaloga i sheet-a ga ne nasleđuju, pa za njih
 * koristi [SystemFontScaleRule] (pravi sistemski font).
 */
internal fun ComposeContentTestRule.setCoreContent(
    fontScale: Float? = null,
    width: Dp = 360.dp,
    content: @Composable () -> Unit,
) {
    setContent {
        val density = LocalDensity.current
        val scaled = fontScale?.let { Density(density.density, it) } ?: density
        CompositionLocalProvider(LocalDensity provides scaled) {
            TgTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.width(width)) { content() }
                }
            }
        }
    }
}

/**
 * Pravi sistemski `fontScale` (`RuntimeEnvironment.setFontScale`) za ceo test: stiže i u prozore
 * dijaloga i sheet-a, koji ne nasleđuju `LocalDensity` iz kompozicije. Mora da bude pre
 * `createComposeRule()` (`@get:Rule(order = 0)` naspram `order = 1`), jer promena fonta posle
 * pravljenja Activity-ja ga ponovo pravi. Posle testa se vraća na 1.0.
 */
class SystemFontScaleRule(
    private val scale: Float,
) : TestWatcher() {
    override fun starting(description: Description?) {
        RuntimeEnvironment.setFontScale(scale)
    }

    override fun finished(description: Description?) {
        RuntimeEnvironment.setFontScale(1f)
    }
}

/**
 * Proverava da tekst nije odsečen: nijedan tekst ne prelazi visinu svog rasporeda, svaki tekst
 * stoji unutar granica svih svojih roditelja (fiksna visina bi ga odsekla) i unutar širine ekrana.
 * Radi na nespojenom stablu, pa obuhvata i tekst unutar spojenih elemenata i svih prozora (dijalog, sheet).
 * (`hasVisualOverflow` se ne koristi jer je lažno pozitivan za centriran tekst užeg od rasporeda.)
 */
internal fun ComposeContentTestRule.assertCoreNoClipping() {
    val nodes =
        onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
    assertTrue("nema teksta za proveru", nodes.isNotEmpty())
    nodes.forEach { node ->
        val results = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        results.forEach { assertFalse("tekst prelazi visinu: ${it.layoutInput.text.text}", it.didOverflowHeight) }
        val bounds = node.boundsInRoot
        // Dijalog i sheet su zasebni prozori (više korena): širina se meri prema korenu čvora.
        var parent = node.parent
        var top = node
        while (parent != null) {
            top = parent
            val outer = parent.boundsInRoot
            val inside =
                bounds.left >= outer.left - 1f && bounds.right <= outer.right + 1f &&
                    bounds.top >= outer.top - 1f && bounds.bottom <= outer.bottom + 1f
            assertTrue("tekst je odsečen roditeljem: $bounds u $outer", inside)
            parent = parent.parent
        }
        assertTrue("tekst izlazi iz širine prozora", bounds.right <= top.size.width + 1f)
    }
}

internal fun hasRole(role: Role): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
