package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi: traka ispod broja aktivnog kvadratića i rečenica stanja grupe. */
const val TG_SET_ACTIVE_MARKER_TAG = "tg_set_active_marker"
const val TG_SET_GROUP_SUMMARY_TAG = "tg_set_group_summary"

/** Stanje jedne serije (ili dela serije: stepenik, krug, TH/BH deo). */
enum class TgSetState { Pending, Active, Done, Skipped }

/**
 * Kvadratić jedne serije, 72dp (znojave ruke, telefon na podu). Stanje nije samo boja:
 * urađeno je puno zeleno polje sa kvačicom, preskočeno oznaka X i precrtan broj, aktivno svetla ivica,
 * podebljan broj i traka ispod broja (oznaka oblikom, ne samo bojom), a TalkBack čita
 * `stateDescription` ("Serija 2, deo 1, urađeno").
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
            TgSetState.Pending, TgSetState.Active -> scheme.surfaceContainerHighest
            TgSetState.Done -> tg.statusDone
            TgSetState.Skipped -> scheme.surfaceContainerLow
        }
    val content =
        when (state) {
            TgSetState.Done -> tg.onStatusDone
            TgSetState.Skipped -> scheme.onSurfaceVariant
            else -> scheme.onSurface
        }
    val border =
        when (state) {
            TgSetState.Active -> BorderStroke(2.dp, scheme.onSurface)
            TgSetState.Skipped -> BorderStroke(1.dp, tg.statusMissed)
            TgSetState.Pending, TgSetState.Done -> null
        }
    TgControlSurface(
        onClick = onClick,
        modifier =
            modifier
                .defaultMinSize(TgTheme.spacing.setSquare, TgTheme.spacing.setSquare)
                .semantics { stateDescription = description },
        enabled = enabled,
        onLongClick = onLongClick,
        onLongClickLabel = onLongClickLabel,
        containerColor = container,
        contentColor = content,
        border = border,
        shape = RoundedCornerShape(TgRadius.card),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = TgTheme.spacing.sm, vertical = TgTheme.spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            when (state) {
                TgSetState.Done -> TgIcon(TgIcons.check, null, size = 16.dp)
                TgSetState.Skipped -> TgIcon(TgIcons.close, null, tint = tg.statusMissed, size = 16.dp)
                else -> Unit
            }
            Text(
                text = label,
                style =
                    TgTheme.type.number.copy(
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        fontWeight = if (state == TgSetState.Active) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                textDecoration = if (state == TgSetState.Skipped) TextDecoration.LineThrough else null,
            )
            if (state == TgSetState.Active) {
                Box(
                    Modifier
                        .padding(top = 2.dp)
                        .width(24.dp)
                        .height(3.dp)
                        .background(content, RoundedCornerShape(percent = 50))
                        .semantics { testTag = TG_SET_ACTIVE_MARKER_TAG },
                )
            }
        }
    }
}

/** Brojevi iz stanja serija jedne grupe, za rečenicu stanja ([setGroupCounts]). */
internal data class SetGroupCounts(
    val done: Int,
    val total: Int,
    val skipped: Int,
    /** Redni broj (od 1) prve aktivne serije u grupi, ili `null`. */
    val activeNumber: Int?,
)

internal fun setGroupCounts(states: List<TgSetState>): SetGroupCounts =
    SetGroupCounts(
        done = states.count { it == TgSetState.Done },
        total = states.size,
        skipped = states.count { it == TgSetState.Skipped },
        activeNumber = states.indexOf(TgSetState.Active).takeIf { it >= 0 }?.plus(1),
    )

/**
 * Grupa kvadratića sa naslovom (npr. "JR 1–6", "Krug 2", "5s TH"): za JR/ladder stepenike i TH/BH
 * delove. Kvadratići se prelamaju u nove redove, bez horizontalnog skrola. Ispod naslova je
 * rečenica stanja izračunata iz [states] ("Urađeno 2 od 5 · sada serija 3"), pa stanje nikad nije
 * samo oblik i boja (PRD F22.2). [states] su stanja kvadratića iz [content], istim redosledom.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TgSetSquareGroup(
    title: String,
    states: List<TgSetState>,
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (states.isNotEmpty()) {
                Text(
                    text = setGroupSummary(setGroupCounts(states)),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { testTag = TG_SET_GROUP_SUMMARY_TAG },
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            content = content,
        )
    }
}

@Composable
private fun setGroupSummary(counts: SetGroupCounts): String {
    val parts =
        buildList {
            add(stringResource(R.string.tg_set_group_done, counts.done, counts.total))
            if (counts.skipped > 0) add(stringResource(R.string.tg_set_group_skipped, counts.skipped))
            counts.activeNumber?.let { add(stringResource(R.string.tg_set_group_active, it)) }
        }
    return parts.joinToString(" · ")
}
