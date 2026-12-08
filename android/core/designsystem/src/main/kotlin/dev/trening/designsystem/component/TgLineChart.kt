package dev.trening.designsystem.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme
import java.util.Locale
import kotlin.math.roundToInt

/** Test tag crteža linije u [TgLineChart]. */
const val TG_LINE_CHART_CANVAS_TAG = "tg_line_chart_canvas"

private val ChartHeight = 96.dp

/** Ceo broj bez decimala ("12"), inače jedna decimala sa zarezom ("12,5"). */
fun tgFormatChartValue(value: Float): String =
    if (value == value.roundToInt().toFloat()) {
        value.roundToInt().toString()
    } else {
        "%.1f".format(Locale.ROOT, value).replace('.', ',')
    }

/** Tačke grafika u pikselima: x ravnomerno, y od najmanje (dole) do najveće vrednosti (gore). */
internal fun tgChartOffsets(
    values: List<Float>,
    width: Float,
    height: Float,
    inset: Float,
): List<Offset> {
    if (values.isEmpty()) return emptyList()
    val min = values.min()
    val span = values.max() - min
    return values.mapIndexed { i, value ->
        val x =
            if (values.size == 1) {
                width / 2
            } else {
                inset + i * (width - 2 * inset) / (values.size - 1)
            }
        val share = if (span == 0f) 0.5f else (value - min) / span
        Offset(x, inset + (1 - share) * (height - 2 * inset))
    }
}

/**
 * Linijski grafik jedne serije vrednosti. [points] su (oznaka x ose, vrednost) po redosledu.
 * Iznad linije su "Poslednja" i "Najbolja" kao tekst, ispod su oznake prve i poslednje tačke.
 * [best] zamenjuje najveću vrednost iz tačaka (npr. rekord van prikazanog opsega).
 * TalkBack čita samo [a11ySummary]. Bez tačaka se ne prikazuje ništa.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TgLineChart(
    points: List<Pair<String, Float>>,
    a11ySummary: String,
    modifier: Modifier = Modifier,
    best: Float? = null,
    formatValue: (Float) -> String = ::tgFormatChartValue,
) {
    if (points.isEmpty()) return
    val values = points.map { it.second }
    Column(
        modifier = modifier.fillMaxWidth().semantics(mergeDescendants = true) { contentDescription = a11ySummary },
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xl)) {
            ChartValue(stringResource(R.string.tg_chart_last), formatValue(values.last()))
            ChartValue(stringResource(R.string.tg_chart_best), formatValue(best ?: values.max()))
        }
        val line = TgTheme.colors.chartLine
        val axis = MaterialTheme.colorScheme.outlineVariant
        Canvas(Modifier.fillMaxWidth().height(ChartHeight).semantics { testTag = TG_LINE_CHART_CANVAS_TAG }) {
            val offsets = tgChartOffsets(values, size.width, size.height, inset = 6.dp.toPx())
            drawLine(axis, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            val path = Path()
            offsets.forEachIndexed { i, point ->
                if (i == 0) path.moveTo(point.x, point.y) else path.lineTo(point.x, point.y)
            }
            drawPath(path, line, style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round))
            offsets.forEach { drawCircle(line, 4.5.dp.toPx(), it) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            AxisLabel(points.first().first, TextAlign.Start, Modifier.weight(1f))
            if (points.size > 1) {
                AxisLabel(points.last().first, TextAlign.End, Modifier.weight(1f))
            } else {
                Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ChartValue(
    label: String,
    value: String,
) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { hideFromAccessibility() },
        )
        Text(
            text = value,
            style = TgTheme.type.dose,
            modifier = Modifier.semantics { hideFromAccessibility() },
        )
    }
}

@Composable
private fun AxisLabel(
    text: String,
    align: TextAlign,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = align,
        modifier = modifier.semantics { hideFromAccessibility() },
    )
}
