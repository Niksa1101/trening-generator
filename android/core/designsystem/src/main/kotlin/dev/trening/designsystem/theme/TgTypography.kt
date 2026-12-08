package dev.trening.designsystem.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import dev.trening.designsystem.R

/** Pakovani fontovi (statički TTF sa latin-ext, TECH 9.3). Licence su u `assets/licenses/`. */
object TgFonts {
    /** Naslovi: Source Sans 3 600/700. */
    val heading: FontFamily =
        FontFamily(
            Font(R.font.source_sans_3_semibold, FontWeight.SemiBold),
            Font(R.font.source_sans_3_bold, FontWeight.Bold),
        )

    /** Tekst, dugmad, oznake: IBM Plex Sans 400/500/600. */
    val body: FontFamily =
        FontFamily(
            Font(R.font.ibm_plex_sans_regular, FontWeight.Normal),
            Font(R.font.ibm_plex_sans_medium, FontWeight.Medium),
            Font(R.font.ibm_plex_sans_semibold, FontWeight.SemiBold),
        )

    /** Brojevi: Geist Mono 400/500/600. */
    val mono: FontFamily =
        FontFamily(
            Font(R.font.geist_mono_regular, FontWeight.Normal),
            Font(R.font.geist_mono_medium, FontWeight.Medium),
            Font(R.font.geist_mono_semibold, FontWeight.SemiBold),
        )
}

/** Tabelarne cifre za sve brojeve (ponavljanja, tajmer, formule). */
internal const val TNUM = "tnum"

/** Stilovi koje M3 [Typography] nema (TECH 9.3). Pristup: `TgTheme.type`. */
@Immutable
data class TgTypeScale(
    /** Prikaz tajmera, 64sp. */
    val timer: TextStyle,
    /** Doza (npr. "3 × 12") i veliki brojevi, 28sp. */
    val dose: TextStyle,
    /** Brojevi u tabelama i kvadratićima serija, 16sp. */
    val number: TextStyle,
)

private fun styleOf(
    family: FontFamily,
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
    features: String? = null,
): TextStyle =
    TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size,
        lineHeight = lineHeight,
        letterSpacing = 0.sp,
        fontFeatureSettings = features,
    )

private fun mono(
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
): TextStyle = styleOf(TgFonts.mono, size, lineHeight, weight, TNUM)

private fun heading(
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
): TextStyle = styleOf(TgFonts.heading, size, lineHeight, weight)

private fun body(
    size: TextUnit,
    lineHeight: TextUnit,
    weight: FontWeight,
): TextStyle = styleOf(TgFonts.body, size, lineHeight, weight)

internal val TgTypeScaleDefault =
    TgTypeScale(
        timer = mono(64.sp, 72.sp, FontWeight.SemiBold),
        dose = mono(28.sp, 34.sp, FontWeight.SemiBold),
        number = mono(16.sp, 24.sp, FontWeight.Medium),
    )

internal val LocalTgType = staticCompositionLocalOf { TgTypeScaleDefault }

/**
 * M3 [Typography]: naslovi Source Sans 3, tekst IBM Plex Sans, `display*` Geist Mono (veliki brojevi).
 * Skala redizajna (D234) ima malo veličina, pa više M3 stilova deli istu: naslov 24 (panel i dijalog 22),
 * podnaslov 18, telo 16, oznaka 13, brojevi 28 i 64. `labelMedium` je stil natpisa donje trake.
 */
internal fun tgTypography(): Typography {
    val title = heading(24.sp, 30.sp, FontWeight.Bold)
    val number = mono(28.sp, 34.sp, FontWeight.SemiBold)
    val text = body(16.sp, 24.sp, FontWeight.Normal)
    val label = body(13.sp, 18.sp, FontWeight.Medium)
    return Typography(
        displayLarge = TgTypeScaleDefault.timer,
        displayMedium = number,
        displaySmall = number,
        headlineLarge = title,
        headlineMedium = title,
        headlineSmall = title,
        titleLarge = heading(22.sp, 28.sp, FontWeight.Bold),
        titleMedium = heading(18.sp, 24.sp, FontWeight.Bold),
        titleSmall = heading(16.sp, 22.sp, FontWeight.SemiBold),
        bodyLarge = text,
        bodyMedium = text,
        bodySmall = body(13.sp, 18.sp, FontWeight.Normal),
        labelLarge = body(16.sp, 22.sp, FontWeight.Medium),
        labelMedium = label,
        labelSmall = label,
    )
}

/** Jedna instanca za celu temu (vidi [TgDarkColorScheme]). */
internal val TgTypographyDefault: Typography = tgTypography()
