package dev.trening.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * shadcn tokeni preseta D02 (tamna tema) u hex-u, TECH 9.1. Izvor: `web/src/app/globals.css` (`.dark`).
 * Imena prate shadcn token, ne M3 ulogu; mapiranje na [ColorScheme] je u [tgDarkColorScheme].
 */
internal object TgPalette {
    val background = Color(0xFF0A0A0A)
    val foreground = Color(0xFFFAFAFA)
    val card = Color(0xFF171717)
    val popover = Color(0xFF171717)
    val primary = Color(0xFF016630)
    val primaryForeground = Color(0xFFF0FDF4)

    /** `sidebar-primary` preseta: zelena za tekst i ikone (primary kao tekst nema kontrast, D88). */
    val primaryEmphasis = Color(0xFF00C950)
    val secondary = Color(0xFF27272A)
    val secondaryForeground = Color(0xFFFAFAFA)
    val muted = Color(0xFF262626)
    val mutedForeground = Color(0xFFA1A1A1)
    val accent = Color(0xFF262626)
    val destructive = Color(0xFFFF6467)

    /** `border` = bela 10% alfa, `input` = bela 15% alfa. */
    const val BORDER_ALPHA = 0.10f
    const val INPUT_ALPHA = 0.15f
    val ring = Color(0xFF737373)
    const val RING_ALPHA = 0.5f

    /** amber-400 / amber-200 (web lakat oznake). */
    val warning = Color(0xFFFFB900)
    val onWarningContainer = Color(0xFFFEE685)
    const val WARNING_CONTAINER_ALPHA = 0.10f

    /** `errorContainer`: destructive 15% preko pozadine, unapred spojeno (T007 odluka). */
    val destructiveContainer = Color(0xFF2F1818)
}

/**
 * Prošireni tokeni koje M3 [ColorScheme] nema. Pristup: `TgTheme.colors` (TECH 9.1).
 * Zeleni tekst i ikone na tamnoj pozadini idu kroz [primaryEmphasis], nikad kroz `primary` (D88).
 */
@Immutable
data class TgColors(
    val primaryEmphasis: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    /** Okvir fokusa, puna boja; za sam okvir videti [ringFocus]. */
    val ring: Color,
    /** `ring` sa 50% alfa (fokus okvir). */
    val ringFocus: Color,
    /** `chart-1…5`, neutralna skala od najsvetlije ka najtamnijoj. */
    val chart: List<Color>,
)

internal val TgDarkColors =
    TgColors(
        primaryEmphasis = TgPalette.primaryEmphasis,
        warning = TgPalette.warning,
        warningContainer = TgPalette.warning.copy(alpha = TgPalette.WARNING_CONTAINER_ALPHA),
        onWarningContainer = TgPalette.onWarningContainer,
        ring = TgPalette.ring,
        ringFocus = TgPalette.ring.copy(alpha = TgPalette.RING_ALPHA),
        chart =
            listOf(
                Color(0xFFE5E5E5),
                Color(0xFFA3A3A3),
                Color(0xFF737373),
                Color(0xFF525252),
                Color(0xFF404040),
            ),
    )

internal val LocalTgColors = staticCompositionLocalOf { TgDarkColors }

/** M3 [ColorScheme] iz shadcn tokena, TECH 9.1. Svaka uloga je zadata da nijedna ne ostane M3 podrazumevana. */
internal fun tgDarkColorScheme(): ColorScheme =
    darkColorScheme(
        primary = TgPalette.primary,
        onPrimary = TgPalette.primaryForeground,
        primaryContainer = TgPalette.primary,
        onPrimaryContainer = TgPalette.primaryForeground,
        inversePrimary = TgPalette.primaryEmphasis,
        secondary = TgPalette.secondary,
        onSecondary = TgPalette.secondaryForeground,
        secondaryContainer = TgPalette.secondary,
        onSecondaryContainer = TgPalette.secondaryForeground,
        tertiary = TgPalette.primaryEmphasis,
        onTertiary = TgPalette.background,
        tertiaryContainer = TgPalette.secondary,
        onTertiaryContainer = TgPalette.secondaryForeground,
        background = TgPalette.background,
        onBackground = TgPalette.foreground,
        surface = TgPalette.background,
        onSurface = TgPalette.foreground,
        surfaceVariant = TgPalette.muted,
        onSurfaceVariant = TgPalette.mutedForeground,
        // Bez tonalnog tinta: izgled je ravan, sa ivicama kao u shadcn-u.
        surfaceTint = Color.Transparent,
        inverseSurface = TgPalette.foreground,
        inverseOnSurface = TgPalette.background,
        error = TgPalette.destructive,
        onError = TgPalette.background,
        errorContainer = TgPalette.destructiveContainer,
        onErrorContainer = TgPalette.destructive,
        outline = Color.White.copy(alpha = TgPalette.INPUT_ALPHA),
        outlineVariant = Color.White.copy(alpha = TgPalette.BORDER_ALPHA),
        scrim = Color.Black,
        surfaceDim = TgPalette.background,
        surfaceBright = TgPalette.accent,
        surfaceContainerLowest = TgPalette.background,
        surfaceContainerLow = TgPalette.card,
        surfaceContainer = TgPalette.card,
        surfaceContainerHigh = TgPalette.popover,
        surfaceContainerHighest = TgPalette.accent,
    )

/** Jedna instanca za celu temu: `TgTheme` ne pravi novu šemu pri svakoj rekompoziciji. */
internal val TgDarkColorScheme: ColorScheme = tgDarkColorScheme()
