package dev.trening.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.theme.TgTheme

private const val COMPACT_FONT_SCALE = 1.5f
private const val COMPACT_HEIGHT_DP = 600

/** Veliki font ili nizak ekran: zakačena zona zadržava samo ono bez čega se ekran ne može koristiti. */
@Composable
internal fun isCompactScreen(): Boolean =
    LocalDensity.current.fontScale >= COMPACT_FONT_SCALE ||
        LocalConfiguration.current.screenHeightDp < COMPACT_HEIGHT_DP

/**
 * Okvir forme: sadržaj se skroluje, a [action] je zakačen na dnu. [message] (greška upisa) je uvek uz dugme.
 * [hint] (npr. šta još nedostaje) je uz dugme, a na [isCompactScreen] ide na kraj skrola.
 */
@Composable
internal fun FormFrame(
    action: @Composable ColumnScope.() -> Unit,
    message: @Composable () -> Unit = {},
    hint: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val compact = isCompactScreen()
    val scrolledHint: @Composable () -> Unit = if (compact) hint else ({})
    val pinnedHint: @Composable () -> Unit = if (compact) ({}) else hint
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            content()
            scrolledHint()
        }
        TgBottomAction {
            message()
            pinnedHint()
            action()
        }
    }
}

/** Odeljak forme: naslov iznad kartice. [modifier] (npr. test tag) obuhvata i naslov i karticu. */
@Composable
internal fun FormSection(
    title: String,
    modifier: Modifier = Modifier,
    tone: TgCardTone = TgCardTone.Default,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        TgSectionTitle(title)
        TgCard(modifier = Modifier.fillMaxWidth(), tone = tone, content = content)
    }
}
