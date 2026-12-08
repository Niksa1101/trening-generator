package dev.trening.designsystem.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * Tema aplikacije: uvek tamna, dynamic color isključen (TECH 9.1, D03).
 * Svi ekrani idu kroz ovu temu; boje, tipografija i oblici se čitaju iz `MaterialTheme`,
 * a prošireni tokeni iz [TgTheme].
 * Podrazumevana boja sadržaja je `onBackground`, da tekst ne bude crn ni na ekranu bez `Surface`
 * (zaključavanje, oporavak ključa).
 */
@Composable
fun TgTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalTgColors provides TgDarkColors,
        LocalTgSpacing provides TgSpacingDefault,
        LocalTgType provides TgTypeScaleDefault,
    ) {
        MaterialTheme(
            colorScheme = TgDarkColorScheme,
            typography = TgTypographyDefault,
            shapes = TgShapesDefault,
        ) {
            CompositionLocalProvider(LocalContentColor provides TgDarkColorScheme.onBackground, content = content)
        }
    }
}

/** Pristup proširenim tokenima: `TgTheme.colors.primaryEmphasis`, `TgTheme.type.dose`, `TgTheme.spacing.lg`. */
object TgTheme {
    val colors: TgColors
        @Composable
        @ReadOnlyComposable
        get() = LocalTgColors.current

    val spacing: TgSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalTgSpacing.current

    val type: TgTypeScale
        @Composable
        @ReadOnlyComposable
        get() = LocalTgType.current
}

/** Kratki alias iz TECH 9.1/9.3 (`Tg.colors`, `Tg.type.dose`). */
typealias Tg = TgTheme
