package dev.trening.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

// Privremena tamna paleta; tokeni po shadcn stilu dolaze u tiketu design systema (TECH 9).
private val DarkColors = darkColorScheme()

/** Tamna tema aplikacije (dynamic color je iskljucen, TECH 1). */
@Composable
fun TreningTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
