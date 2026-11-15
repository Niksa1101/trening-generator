package dev.trening.designsystem.theme

import androidx.compose.runtime.Composable

/** Privremeni alias za `MainActivity` iz T001; T016 prelazi na [TgTheme]. */
@Composable
fun TreningTheme(content: @Composable () -> Unit) = TgTheme(content)
