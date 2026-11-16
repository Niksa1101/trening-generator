package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/**
 * Linearni indikator napretka 0..1 (8dp). Indikator je `primaryEmphasis` jer `primary` na traci
 * nema dovoljan kontrast (D88). [contentDescription] čita TalkBack; bez animacije (sistemsko
 * smanjenje animacija je time ispoštovano).
 */
@Composable
fun TgProgress(
    progress: Float,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    LinearProgressIndicator(
        progress = { progress.coerceIn(0f, 1f) },
        modifier =
            modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(MaterialTheme.shapes.extraSmall)
                .semantics { this.contentDescription = contentDescription },
        color = TgTheme.colors.primaryEmphasis,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeCap = StrokeCap.Butt,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

/** Napredak wizarda: tekst "Korak X od Y" iznad trake (korak nikad nije samo traka). */
@Composable
fun TgStepProgress(
    step: Int,
    totalSteps: Int,
    modifier: Modifier = Modifier,
) {
    val total = totalSteps.coerceAtLeast(1)
    val current = step.coerceIn(0, total)
    val label = stringResource(R.string.tg_step_progress, current, total)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgProgress(progress = current.toFloat() / total, contentDescription = label)
    }
}
