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
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

/** Širina ekrana za sve testove komponenti (TECH 9.5: bez horizontalnog skrola na 360dp). */
internal const val CORE_QUALIFIERS = "w360dp-h900dp"

/** Renderuje [content] u [TgTheme] sa zadatim `fontScale` i širinom ekrana. */
internal fun ComposeContentTestRule.setCoreContent(
    fontScale: Float = 1f,
    width: Dp = 360.dp,
    content: @Composable () -> Unit,
) {
    setContent {
        val density = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            TgTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.width(width)) { content() }
                }
            }
        }
    }
}

/**
 * Proverava da tekst nije odsečen: nijedan tekst ne prelazi visinu svog rasporeda, svaki tekst
 * stoji unutar granica svih svojih roditelja (fiksna visina bi ga odsekla) i unutar širine ekrana.
 * Radi na nespojenom stablu, pa obuhvata i tekst unutar spojenih elemenata.
 * (`hasVisualOverflow` se ne koristi jer je lažno pozitivan za centriran tekst užeg od rasporeda.)
 */
internal fun ComposeContentTestRule.assertCoreNoClipping() {
    val rootWidth = onRoot().fetchSemanticsNode().size.width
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
        assertTrue("tekst izlazi iz širine ekrana", bounds.right <= rootWidth + 1f)
        var parent = node.parent
        while (parent != null) {
            val outer = parent.boundsInRoot
            val inside =
                bounds.left >= outer.left - 1f && bounds.right <= outer.right + 1f &&
                    bounds.top >= outer.top - 1f && bounds.bottom <= outer.bottom + 1f
            assertTrue("tekst je odsečen roditeljem: $bounds u $outer", inside)
            parent = parent.parent
        }
    }
}

internal fun hasRole(role: Role): SemanticsMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, role)
