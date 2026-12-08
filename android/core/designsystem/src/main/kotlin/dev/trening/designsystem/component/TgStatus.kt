package dev.trening.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/**
 * Status dana ili treninga. Vidi se po obliku **i** boji, a reč uvek ide uz njega
 * ([TgStatusLabel], legenda kalendara ili `contentDescription`).
 */
enum class TgStatus { Done, Partial, Skipped, Missed, Today, Planned, Rest, Provisional }

/** Oblik oznake statusa; [None] je odmor (bez oznake). */
internal enum class TgStatusShape { FilledCircle, HalfCircle, SlashedCircle, Ring, Dot, None, Diamond }

internal val TgStatus.shape: TgStatusShape
    get() =
        when (this) {
            TgStatus.Done -> TgStatusShape.FilledCircle
            TgStatus.Partial -> TgStatusShape.HalfCircle
            TgStatus.Skipped, TgStatus.Missed -> TgStatusShape.SlashedCircle
            TgStatus.Today -> TgStatusShape.Ring
            TgStatus.Planned -> TgStatusShape.Dot
            TgStatus.Rest -> TgStatusShape.None
            TgStatus.Provisional -> TgStatusShape.Diamond
        }

/** Srpski naziv statusa ("Urađeno", "Propušteno"). */
@Composable
fun tgStatusName(status: TgStatus): String =
    stringResource(
        when (status) {
            TgStatus.Done -> R.string.tg_status_done
            TgStatus.Partial -> R.string.tg_status_partial
            TgStatus.Skipped -> R.string.tg_status_skipped
            TgStatus.Missed -> R.string.tg_status_missed
            TgStatus.Today -> R.string.tg_status_today
            TgStatus.Planned -> R.string.tg_status_planned
            TgStatus.Rest -> R.string.tg_status_rest
            TgStatus.Provisional -> R.string.tg_status_provisional
        },
    )

/** Boja statusa iz teme; kao tekst ima kontrast ≥ 4,5 na svim površinama. */
@Composable
fun tgStatusColor(status: TgStatus): Color {
    val colors = TgTheme.colors
    return when (status) {
        TgStatus.Done -> colors.statusDone
        TgStatus.Partial -> colors.statusPartial
        TgStatus.Skipped, TgStatus.Missed -> colors.statusMissed
        TgStatus.Today -> colors.statusToday
        TgStatus.Planned -> colors.statusPlanned
        TgStatus.Rest -> colors.statusRest
        TgStatus.Provisional -> colors.statusProvisional
    }
}

/** Prostor koji oznaka zauzima (isti za sve statuse, da se redovi ne pomeraju). */
internal val TgStatusMarkerSize = 14.dp

/**
 * Oznaka statusa (oblik + boja), 14dp. Podrazumevano nosi naziv statusa za TalkBack;
 * `contentDescription = null` samo kad tekst pored već kaže status.
 */
@Composable
fun TgStatusMarker(
    status: TgStatus,
    modifier: Modifier = Modifier,
    contentDescription: String? = tgStatusName(status),
) {
    val color = tgStatusColor(status)
    val description =
        if (contentDescription != null) {
            Modifier.semantics { this.contentDescription = contentDescription }
        } else {
            Modifier
        }
    Canvas(modifier = modifier.size(TgStatusMarkerSize).then(description)) { drawStatus(status.shape, color) }
}

private fun DrawScope.drawStatus(
    shape: TgStatusShape,
    color: Color,
) {
    val radius = 6.dp.toPx()
    val line = 2.dp.toPx()
    val outline = Stroke(width = line)
    when (shape) {
        TgStatusShape.FilledCircle -> drawCircle(color, radius)
        TgStatusShape.HalfCircle -> {
            drawCircle(color, radius - line / 2, style = outline)
            drawArc(
                color = color,
                startAngle = 90f,
                sweepAngle = 180f,
                useCenter = true,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2, radius * 2),
            )
        }
        TgStatusShape.SlashedCircle -> {
            drawCircle(color, radius - line / 2, style = outline)
            drawLine(color, Offset(line / 2, size.height - line / 2), Offset(size.width - line / 2, line / 2), line)
        }
        TgStatusShape.Ring -> {
            val ring = 3.dp.toPx()
            drawCircle(color, 7.dp.toPx() - ring / 2, style = Stroke(width = ring))
        }
        TgStatusShape.Dot -> drawCircle(color, 3.dp.toPx())
        TgStatusShape.Diamond -> {
            val half = 5.dp.toPx()
            val path =
                Path().apply {
                    moveTo(center.x, center.y - half)
                    lineTo(center.x + half, center.y)
                    lineTo(center.x, center.y + half)
                    lineTo(center.x - half, center.y)
                    close()
                }
            drawPath(path, color, style = outline)
        }
        TgStatusShape.None -> Unit
    }
}

/** Čip sa oznakom i rečju (npr. "Urađeno", "Danas"). Odmor je bez oznake. */
@Composable
fun TgStatusLabel(
    status: TgStatus,
    text: String,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.semantics(mergeDescendants = true) {},
        shape = RoundedCornerShape(percent = 50),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 28.dp).padding(horizontal = 10.dp, vertical = TgTheme.spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (status.shape != TgStatusShape.None) TgStatusMarker(status, contentDescription = null)
            Text(text = text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
        }
    }
}
