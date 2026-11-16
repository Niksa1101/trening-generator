package dev.trening.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Razmaci na 4dp skali i minimalne mete (TECH 9.2, 9.5). */
@Immutable
data class TgSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    /** Horizontalni gutter ekrana. */
    val gutter: Dp = 16.dp,
    /** Najmanja dodirna meta. */
    val touchTarget: Dp = 48.dp,
    /** Glavna akcija (npr. "Počni trening"). */
    val primaryAction: Dp = 56.dp,
)

/** Jedna instanca za celu temu (vidi `TgDarkColorScheme`). */
internal val TgSpacingDefault = TgSpacing()

internal val LocalTgSpacing = staticCompositionLocalOf { TgSpacingDefault }
