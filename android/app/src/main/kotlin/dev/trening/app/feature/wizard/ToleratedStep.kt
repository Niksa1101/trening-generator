package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.catalog.getExercise

private const val MAX_REPS_PER_SET = 100
private const val MAX_TOTAL_PER_SESSION = 500
private const val TOTAL_STEP = 5

/** Korak `tolerated` (samo uz lakat rezim): referentna doza po vezbi, ne donja granica (PRD F7.4, D11). */
@Composable
internal fun ToleratedStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        WizardBodyText(stringResource(R.string.wizard_tolerated_intro))
        ToleratedExercises.available(payload.state).forEach { code ->
            val entry = payload.tolerated.firstOrNull { it.exercise == code } ?: ToleratedEntry(code)
            val name = getExercise(code).name
            TgCard {
                WizardSectionTitle(name)
                WizardBodyText(stringResource(R.string.wizard_tolerated_reps))
                TgNumberStepper(
                    value = entry.repsPerSet,
                    onValueChange = { value -> onUpdate { it.withTolerated(entry.copy(repsPerSet = value)) } },
                    label = stringResource(R.string.wizard_tolerated_reps_desc, name),
                    range = 0..MAX_REPS_PER_SET,
                )
                WizardBodyText(stringResource(R.string.wizard_tolerated_total))
                TgNumberStepper(
                    value = entry.totalPerSession,
                    onValueChange = { value -> onUpdate { it.withTolerated(entry.copy(totalPerSession = value)) } },
                    label = stringResource(R.string.wizard_tolerated_total_desc, name),
                    range = 0..MAX_TOTAL_PER_SESSION,
                    step = TOTAL_STEP,
                )
            }
        }
    }
}

/** Upisuje dozu; red bez pozitivne vrednosti se izbacuje, redosled ostaje kao u [ToleratedExercises.all]. */
internal fun WizardPayload.withTolerated(entry: ToleratedEntry): WizardPayload {
    val others = tolerated.filter { it.exercise != entry.exercise }
    val next = if (entry.repsPerSet > 0 || entry.totalPerSession > 0) others + entry else others
    val ordered = next.sortedBy { ToleratedExercises.all.indexOf(it.exercise) }
    return if (ordered == tolerated) this else copy(tolerated = ordered)
}
