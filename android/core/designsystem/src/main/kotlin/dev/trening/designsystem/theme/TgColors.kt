package dev.trening.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Tokeni redizajna (D234): toplija tamna tema sa više nivoa površina. Imena i hex vrednosti prate
 * tabelu na dnu `design/redesign-mockup.html`; mapiranje na [ColorScheme] je u [tgDarkColorScheme].
 * Zelena je samo za glavno dugme i "urađeno"; crvena samo za bezbednost i "preskočeno/propušteno".
 */
internal object TgPalette {
    val background = Color(0xFF0F0E0D)

    /** Kartice, redovi, kalendar, donja traka. */
    val surface1 = Color(0xFF1A1917)

    /** Istaknuta kartica (današnji dan), panel, dijalog. */
    val surface2 = Color(0xFF24221F)

    /** Kontrole: sporedno dugme, kvadratić serije, čip, meni. */
    val surface3 = Color(0xFF2E2B27)
    val textPrimary = Color(0xFFF5F3EF)
    val textSecondary = Color(0xFFB5B0A8)

    /** `outline` = bela 8% alfa (razdelnici), `outlineStrong` = bela 20% (polja i isključene kontrole). */
    const val OUTLINE_ALPHA = 0.08f
    const val OUTLINE_STRONG_ALPHA = 0.20f
    val primary = Color(0xFF22C55E)
    val onPrimary = Color(0xFF04210F)

    val statusPartial = Color(0xFFF5B942)
    val onStatusPartial = Color(0xFF2A1B00)
    val statusToday = Color(0xFF7DC4FF)
    val onStatusToday = Color(0xFF04182B)
    val statusPlanned = Color(0xFFD3CCC0)
    val statusRest = Color(0xFF9E988F)
    val statusProvisional = Color(0xFFBFA9F7)
    val onStatusProvisional = Color(0xFF1A0F38)

    /** `danger` je ista crvena kao `statusMissed`. */
    val danger = Color(0xFFFF7A70)
    val onDanger = Color(0xFF2B0603)
    val dangerContainer = Color(0xFF391B18)
    val onDangerContainer = Color(0xFFFFB4AC)
    val changedContainer = Color(0xFF382C12)
    val onChangedContainer = Color(0xFFF8D58B)

    const val RING_ALPHA = 0.5f
}

/**
 * Prošireni tokeni koje M3 [ColorScheme] nema. Pristup: `TgTheme.colors`.
 * `danger`/`dangerContainer` iz mockup-a su M3 uloge `error`/`errorContainer`.
 * Boja nikad nije jedini signal: status uvek nosi i oblik i reč (`TgStatusMarker`, `TgStatusLabel`).
 */
@Immutable
data class TgColors(
    /** Zelena za tekst i ikone ("urađeno", potvrda). */
    val primaryEmphasis: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    /** Okvir fokusa (`focusRing`), puna boja; za providan okvir videti [ringFocus]. */
    val ring: Color,
    /** `ring` sa 50% alfa. */
    val ringFocus: Color,
    /** `chart-1…5`, neutralna skala od najsvetlije ka najtamnijoj. */
    val chart: List<Color>,
    val statusDone: Color,
    val onStatusDone: Color,
    val statusPartial: Color,
    val onStatusPartial: Color,
    /** Preskočeno i propušteno. */
    val statusMissed: Color,
    val onStatusMissed: Color,
    val statusToday: Color,
    val onStatusToday: Color,
    val statusPlanned: Color,
    /** Odmor i dan bez plana (broj dana, bez oznake). */
    val statusRest: Color,
    val statusProvisional: Color,
    val onStatusProvisional: Color,
    /** Oznaka "Izmenjeno". */
    val changedContainer: Color,
    val onChangedContainer: Color,
    /** Linija i tačke grafika. */
    val chartLine: Color,
)

internal val TgDarkColors =
    TgColors(
        primaryEmphasis = TgPalette.primary,
        warning = TgPalette.statusPartial,
        warningContainer = TgPalette.changedContainer,
        onWarningContainer = TgPalette.onChangedContainer,
        ring = TgPalette.statusToday,
        ringFocus = TgPalette.statusToday.copy(alpha = TgPalette.RING_ALPHA),
        chart =
            listOf(
                Color(0xFFE5E5E5),
                Color(0xFFA3A3A3),
                Color(0xFF737373),
                Color(0xFF525252),
                Color(0xFF404040),
            ),
        statusDone = TgPalette.primary,
        onStatusDone = TgPalette.onPrimary,
        statusPartial = TgPalette.statusPartial,
        onStatusPartial = TgPalette.onStatusPartial,
        statusMissed = TgPalette.danger,
        onStatusMissed = TgPalette.onDanger,
        statusToday = TgPalette.statusToday,
        onStatusToday = TgPalette.onStatusToday,
        statusPlanned = TgPalette.statusPlanned,
        statusRest = TgPalette.statusRest,
        statusProvisional = TgPalette.statusProvisional,
        onStatusProvisional = TgPalette.onStatusProvisional,
        changedContainer = TgPalette.changedContainer,
        onChangedContainer = TgPalette.onChangedContainer,
        chartLine = TgPalette.statusToday,
    )

internal val LocalTgColors = staticCompositionLocalOf { TgDarkColors }

/** M3 [ColorScheme] iz tokena redizajna. Svaka uloga je zadata da nijedna ne ostane M3 podrazumevana. */
internal fun tgDarkColorScheme(): ColorScheme =
    darkColorScheme(
        primary = TgPalette.primary,
        onPrimary = TgPalette.onPrimary,
        primaryContainer = TgPalette.primary,
        onPrimaryContainer = TgPalette.onPrimary,
        inversePrimary = TgPalette.primary,
        secondary = TgPalette.surface3,
        onSecondary = TgPalette.textPrimary,
        secondaryContainer = TgPalette.surface3,
        onSecondaryContainer = TgPalette.textPrimary,
        tertiary = TgPalette.statusToday,
        onTertiary = TgPalette.onStatusToday,
        tertiaryContainer = TgPalette.surface3,
        onTertiaryContainer = TgPalette.textPrimary,
        background = TgPalette.background,
        onBackground = TgPalette.textPrimary,
        surface = TgPalette.background,
        onSurface = TgPalette.textPrimary,
        surfaceVariant = TgPalette.surface3,
        onSurfaceVariant = TgPalette.textSecondary,
        // Bez tonalnog tinta: slojevi se razlikuju samo po površini.
        surfaceTint = Color.Transparent,
        inverseSurface = TgPalette.textPrimary,
        inverseOnSurface = TgPalette.background,
        error = TgPalette.danger,
        onError = TgPalette.onDanger,
        errorContainer = TgPalette.dangerContainer,
        onErrorContainer = TgPalette.onDangerContainer,
        outline = Color.White.copy(alpha = TgPalette.OUTLINE_STRONG_ALPHA),
        outlineVariant = Color.White.copy(alpha = TgPalette.OUTLINE_ALPHA),
        scrim = Color.Black,
        surfaceDim = TgPalette.background,
        surfaceBright = TgPalette.surface3,
        surfaceContainerLowest = TgPalette.background,
        surfaceContainerLow = TgPalette.surface1,
        surfaceContainer = TgPalette.surface1,
        surfaceContainerHigh = TgPalette.surface2,
        surfaceContainerHighest = TgPalette.surface3,
    )

/** Jedna instanca za celu temu: `TgTheme` ne pravi novu šemu pri svakoj rekompoziciji. */
internal val TgDarkColorScheme: ColorScheme = tgDarkColorScheme()
