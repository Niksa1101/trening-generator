package dev.trening.designsystem.gallery

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme

/** Test tag korena galerije. */
const val TG_GALLERY_TAG = "tg_gallery"

private data class Swatch(
    val name: String,
    val color: Color,
    val onColor: Color,
)

/**
 * Galerija tokena za vizuelnu proveru (boje, oblici, razmaci, tipografija, ikone).
 * Svaki uzorak ima ime i hex u tekstu, jer boja nikad nije jedini nosilac značenja.
 * Koristi se iz pregleda (`@Preview`), Robolectric testa i kasnijeg debug ekrana.
 */
@Composable
fun TgThemeGallery(modifier: Modifier = Modifier) {
    TgTheme {
        Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                modifier =
                    Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(TgTheme.spacing.gutter)
                        .semantics { testTag = TG_GALLERY_TAG },
                verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xl),
            ) {
                Text("Galerija teme", style = MaterialTheme.typography.headlineMedium)
                ColorSection()
                ShapeSection()
                SpacingSection()
                TypographySection()
                IconSection()
                TgOverlayControlsGallery()
                TgCoreComponentsGallery()
                TgLayoutGallery()
            }
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
private fun ColorSection() {
    val scheme = MaterialTheme.colorScheme
    val tg = TgTheme.colors
    val swatches =
        listOf(
            Swatch("background", scheme.background, scheme.onBackground),
            Swatch("surfaceContainer (card)", scheme.surfaceContainer, scheme.onSurface),
            Swatch("surfaceContainerHigh (popover)", scheme.surfaceContainerHigh, scheme.onSurface),
            Swatch("surfaceContainerHighest (accent)", scheme.surfaceContainerHighest, scheme.onSurface),
            Swatch("primary", scheme.primary, scheme.onPrimary),
            Swatch("secondaryContainer", scheme.secondaryContainer, scheme.onSecondaryContainer),
            Swatch("surfaceVariant (muted)", scheme.surfaceVariant, scheme.onSurfaceVariant),
            Swatch("error (destructive)", scheme.error, scheme.onError),
            Swatch("errorContainer", scheme.errorContainer, scheme.onErrorContainer),
            Swatch("outline (input)", scheme.outline, scheme.onSurface),
            Swatch("outlineVariant (border)", scheme.outlineVariant, scheme.onSurface),
            Swatch("primaryEmphasis", tg.primaryEmphasis, scheme.background),
            Swatch("warning", tg.warning, scheme.background),
            Swatch("warningContainer", tg.warningContainer, tg.onWarningContainer),
            Swatch("ring", tg.ring, scheme.background),
            Swatch("ringFocus", tg.ringFocus, scheme.onBackground),
            Swatch("statusDone", tg.statusDone, tg.onStatusDone),
            Swatch("statusPartial", tg.statusPartial, tg.onStatusPartial),
            Swatch("statusMissed", tg.statusMissed, tg.onStatusMissed),
            Swatch("statusToday", tg.statusToday, tg.onStatusToday),
            Swatch("statusPlanned", tg.statusPlanned, scheme.background),
            Swatch("statusRest", tg.statusRest, scheme.background),
            Swatch("statusProvisional", tg.statusProvisional, tg.onStatusProvisional),
            Swatch("changedContainer", tg.changedContainer, tg.onChangedContainer),
            Swatch("chartLine", tg.chartLine, scheme.background),
        ) + tg.chart.mapIndexed { i, c -> Swatch("chart[$i]", c, scheme.background) }
    Section("Boje") {
        swatches.forEach { SwatchRow(it) }
        Text(
            "Zeleni tekst na tamnom: primaryEmphasis",
            color = tg.primaryEmphasis,
            style = MaterialTheme.typography.bodyLarge,
        )
        Text(
            "Sporedni tekst: onSurfaceVariant",
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun SwatchRow(swatch: Swatch) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(swatch.color, MaterialTheme.shapes.small)
                .border(BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), MaterialTheme.shapes.small)
                .padding(TgTheme.spacing.md),
    ) {
        Text(
            "${swatch.name}  ${swatch.color.toHex()}",
            color = swatch.onColor,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

private fun Color.toHex(): String {
    val argb =
        (alpha * 255f + 0.5f).toInt() shl 24 or
            ((red * 255f + 0.5f).toInt() shl 16) or
            ((green * 255f + 0.5f).toInt() shl 8) or
            (blue * 255f + 0.5f).toInt()
    return "#%08X".format(argb)
}

@Composable
private fun ShapeSection() {
    val radii =
        listOf(
            "extraSmall" to TgRadius.sm,
            "small" to TgRadius.md,
            "medium" to TgRadius.lg,
            "large" to TgRadius.xl,
            "extraLarge" to TgRadius.xxl,
        )
    Section("Oblici") {
        radii.forEach { (name, radius) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier
                        .size(48.dp)
                        .border(
                            BorderStroke(1.dp, MaterialTheme.colorScheme.onSurfaceVariant),
                            RoundedCornerShape(radius),
                        ),
                )
                Text("$name: ${radius.value.toInt()}dp", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun SpacingSection() {
    val s = TgTheme.spacing
    val steps: List<Pair<String, Dp>> =
        listOf("xs" to s.xs, "sm" to s.sm, "md" to s.md, "lg" to s.lg, "xl" to s.xl, "xxl" to s.xxl)
    Section("Razmaci") {
        steps.forEach { (name, value) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(value).height(12.dp).background(TgTheme.colors.primaryEmphasis))
                Text("$name: ${value.value.toInt()}dp", style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(
            "gutter ${s.gutter.value.toInt()}dp, meta ${s.touchTarget.value.toInt()}dp, " +
                "glavna akcija ${s.primaryAction.value.toInt()}dp",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun TypographySection() {
    val t = MaterialTheme.typography
    val styles: List<Pair<String, TextStyle>> =
        listOf(
            "displayLarge 64sp (tajmer)" to t.displayLarge,
            "headlineMedium 24sp" to t.headlineMedium,
            "titleLarge 22sp" to t.titleLarge,
            "titleMedium 18sp" to t.titleMedium,
            "bodyLarge 16sp" to t.bodyLarge,
            "bodyMedium 16sp" to t.bodyMedium,
            "labelLarge 16sp/500" to t.labelLarge,
            "labelMedium 13sp/500" to t.labelMedium,
            "type.dose 28sp" to TgTheme.type.dose,
            "type.number 16sp" to TgTheme.type.number,
        )
    Section("Tipografija") {
        styles.forEach { (name, style) ->
            val sample = if (style.fontSize.value >= 40f) "12:45" else "Ćevapi, šljiva, žito, đuveč, čaj: 3 × 12 = 36"
            Column {
                Text(name, style = t.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(sample, style = style)
            }
        }
    }
}

@Composable
private fun IconSection() {
    Section("Ikone (Phosphor)") {
        TgIcons.all.forEach { (name, icon) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TgIcon(icon = icon, contentDescription = "Ikona: $name", tint = TgTheme.colors.primaryEmphasis)
                Text(name, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
