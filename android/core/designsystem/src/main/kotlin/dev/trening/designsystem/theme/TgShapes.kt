package dev.trening.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** `--radius` 0.875rem = 14dp; ostali su proizvodi iz shadcn skale, TECH 9.2. */
object TgRadius {
    val sm: Dp = 8.dp
    val md: Dp = 11.dp
    val lg: Dp = 14.dp
    val xl: Dp = 20.dp
    val xxl: Dp = 25.dp
}

internal fun tgShapes(): Shapes =
    Shapes(
        extraSmall = RoundedCornerShape(TgRadius.sm),
        small = RoundedCornerShape(TgRadius.md),
        medium = RoundedCornerShape(TgRadius.lg),
        large = RoundedCornerShape(TgRadius.xl),
        extraLarge = RoundedCornerShape(TgRadius.xxl),
    )

/** Jedna instanca za celu temu (vidi [TgDarkColorScheme]). */
internal val TgShapesDefault: Shapes = tgShapes()
