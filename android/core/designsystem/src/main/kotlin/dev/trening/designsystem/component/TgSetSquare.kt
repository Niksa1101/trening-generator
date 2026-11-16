package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

/** Stanje jedne serije (ili dela serije: stepenik, krug, TH/BH deo). */
enum class TgSetState { Pending, Active, Done, Skipped }

/**
 * Kvadratić jedne serije, najmanje 56dp (znojave ruke, telefon na podu). Stanje nije samo boja:
 * urađeno nosi kvačicu, preskočeno oznaku X i precrtan broj, aktivno puno polje sa debljom ivicom,
 * a TalkBack čita `stateDescription` ("Serija 2, deo 1, urađeno").
 * [label] je ono što se vidi (broj ponavljanja, "5s"). Dugi pritisak ([onLongClick]) je izmena stvarnog broja.
 */
@Composable
fun TgSetSquare(
    label: String,
    state: TgSetState,
    onClick: () -> Unit,
    setNumber: Int,
    modifier: Modifier = Modifier,
    partNumber: Int? = null,
    enabled: Boolean = true,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
) {
    val setText = stringResource(R.string.tg_set_square_set, setNumber)
    val partText = partNumber?.let { stringResource(R.string.tg_set_square_part, it) }
    val stateText =
        stringResource(
            when (state) {
                TgSetState.Pending -> R.string.tg_set_state_pending
                TgSetState.Active -> R.string.tg_set_state_active
                TgSetState.Done -> R.string.tg_set_state_done
                TgSetState.Skipped -> R.string.tg_set_state_skipped
            },
        )
    val description = listOfNotNull(setText, partText, stateText).joinToString(", ")
    val scheme = MaterialTheme.colorScheme
    val tg = TgTheme.colors
    val container =
        when (state) {
            TgSetState.Pending -> scheme.surface
            TgSetState.Active -> scheme.primary
            TgSetState.Done -> scheme.surfaceContainerHighest
            TgSetState.Skipped -> scheme.surfaceVariant
        }
    val content =
        when (state) {
            TgSetState.Active -> scheme.onPrimary
            TgSetState.Skipped -> scheme.onSurfaceVariant
            else -> scheme.onSurface
        }
    val border =
        when (state) {
            TgSetState.Active -> BorderStroke(2.dp, tg.primaryEmphasis)
            TgSetState.Done -> BorderStroke(1.dp, tg.primaryEmphasis)
            else -> BorderStroke(1.dp, scheme.outline)
        }
    TgControlSurface(
        onClick = onClick,
        modifier =
            modifier
                .defaultMinSize(TgTheme.spacing.primaryAction, TgTheme.spacing.primaryAction)
                .semantics { stateDescription = description },
        enabled = enabled,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        containerColor = container,
        contentColor = content,
        border = border,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                TgSetState.Done -> TgIcon(TgIcons.check, null, tint = tg.primaryEmphasis, size = 16.dp)
                TgSetState.Skipped -> TgIcon(TgIcons.close, null, size = 16.dp)
                else -> Unit
            }
            Text(
                text = label,
                style = TgTheme.type.number,
                textDecoration = if (state == TgSetState.Skipped) TextDecoration.LineThrough else null,
            )
        }
    }
}

/**
 * Grupa kvadratića sa naslovom (npr. "JR 1–6", "Krug 2", "5s TH"): za JR/ladder stepenike i TH/BH
 * delove. Kvadratići se prelamaju u nove redove, bez horizontalnog skrola.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TgSetSquareGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            content = content,
        )
    }
}
