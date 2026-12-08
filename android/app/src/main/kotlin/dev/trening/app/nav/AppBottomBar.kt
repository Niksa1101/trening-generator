package dev.trening.app.nav

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgTheme

/** Test tag stavke donje trake. */
fun bottomBarTabTag(tab: TopLevelTab): String = "tab:${tab.name}"

/** Najmanja visina stavke; traka raste sa većim fontom umesto da seče tekst. */
private val TabMinHeight = 64.dp

/**
 * Donja traka (TECH 5.5, PRD F22): četiri taba, svaki uvek sa ikonom **i** natpisom.
 * Natpis je u jednom redu; širina taba je fiksna, pa natpis raste sa fontom do širine taba i
 * smanjuje se (auto-size) samo ako ne staje, ali nikad ispod veličine koju ima na `fontScale` 1.0.
 * Ostaje ceo vidljiv i na `fontScale` 2.0 i 360dp. Izabrani tab ima popunjenu ikonu, svetao i
 * podebljan tekst i semantiku `selected` (ne samo boju).
 */
@Composable
fun AppBottomBar(
    selected: TopLevelTab?,
    onSelect: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(modifier = modifier, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .selectableGroup(),
            ) {
                TopLevelTab.entries.forEach { tab ->
                    BottomBarItem(
                        tab = tab,
                        isSelected = tab == selected,
                        onClick = { onSelect(tab) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomBarItem(
    tab: TopLevelTab,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelMedium
    // Najmanje onoliko koliko bi natpis bio na fontScale 1.0 (13 dp preračunato u sp): nikad sitniji
    // od normalnog, a raste sa fontom do širine taba.
    val maxFontSize = labelStyle.fontSize
    val normalFontSize = with(LocalDensity.current) { maxFontSize.value.dp.toSp() }
    val minFontSize = if (normalFontSize > maxFontSize) maxFontSize else normalFontSize
    Column(
        modifier =
            modifier
                .heightIn(min = TabMinHeight)
                .selectable(selected = isSelected, role = Role.Tab, onClick = onClick)
                .padding(horizontal = TgTheme.spacing.xs, vertical = TgTheme.spacing.sm)
                .testTag(bottomBarTabTag(tab)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs, Alignment.CenterVertically),
    ) {
        TgIcon(
            icon = if (isSelected) tab.selectedIcon else tab.icon,
            contentDescription = null,
            tint = color,
        )
        BasicText(
            text = stringResource(tab.labelRes),
            style =
                labelStyle.copy(
                    color = color,
                    textAlign = TextAlign.Center,
                    fontWeight = if (isSelected) FontWeight.SemiBold else labelStyle.fontWeight,
                ),
            maxLines = 1,
            softWrap = false,
            autoSize = TextAutoSize.StepBased(minFontSize = minFontSize, maxFontSize = maxFontSize),
        )
    }
}
