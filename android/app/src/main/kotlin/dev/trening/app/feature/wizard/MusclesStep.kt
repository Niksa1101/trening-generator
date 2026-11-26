package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.SpecPriority

/** Izbor "ne ističem" je `null` prioritet (grupa nije u profilu). */
private val PRIORITY_CHOICES: List<SpecPriority?> =
    listOf(null, SpecPriority.MAINTAIN, SpecPriority.DEVELOP, SpecPriority.HIGH)

@Composable
internal fun muscleName(group: MuscleGroup): String =
    stringResource(
        when (group) {
            MuscleGroup.CHEST_UPPER -> R.string.wizard_muscle_chest_upper
            MuscleGroup.CHEST -> R.string.wizard_muscle_chest
            MuscleGroup.DELT_FRONT -> R.string.wizard_muscle_delt_front
            MuscleGroup.DELT_SIDE -> R.string.wizard_muscle_delt_side
            MuscleGroup.DELT_REAR -> R.string.wizard_muscle_delt_rear
            MuscleGroup.TRICEPS -> R.string.wizard_muscle_triceps
            MuscleGroup.BICEPS -> R.string.wizard_muscle_biceps
            MuscleGroup.FOREARM -> R.string.wizard_muscle_forearm
            MuscleGroup.LATS -> R.string.wizard_muscle_lats
            MuscleGroup.UPPER_BACK -> R.string.wizard_muscle_upper_back
            MuscleGroup.CORE -> R.string.wizard_muscle_core
            MuscleGroup.QUADS -> R.string.wizard_muscle_quads
            MuscleGroup.HAMSTRINGS -> R.string.wizard_muscle_hamstrings
            MuscleGroup.GLUTES -> R.string.wizard_muscle_glutes
            MuscleGroup.CALVES -> R.string.wizard_muscle_calves
        },
    )

@Composable
internal fun priorityName(priority: SpecPriority?): String =
    stringResource(
        when (priority) {
            null -> R.string.wizard_muscle_none
            SpecPriority.MAINTAIN -> R.string.wizard_muscle_maintain
            SpecPriority.DEVELOP -> R.string.wizard_muscle_develop
            SpecPriority.HIGH -> R.string.wizard_muscle_high
        },
    )

/**
 * Korak `muscles`: grupe koje zaostaju i prioritet (PRD F20.1). Unapred je popunjen podrazumevani profil (gornji deo
 * grudi i srednje rame, visok prioritet); sačuva se tek kad korisnik potvrdi korak sa "Dalje" (D188).
 */
@Composable
internal fun MusclesStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = payload.muscles.shown
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        WizardBodyText(stringResource(R.string.wizard_muscles_intro))
        if (payload.muscles.targets == null) {
            WizardBodyText(stringResource(R.string.wizard_muscles_prefilled))
        }
        TgAlert(
            title = stringResource(R.string.wizard_muscles_note_title),
            description = stringResource(R.string.wizard_muscles_note_body),
        )
        MuscleGroup.entries.forEach { group ->
            val name = muscleName(group)
            TgCard {
                WizardSectionTitle(name)
                WizardChipChoice(
                    options = PRIORITY_CHOICES,
                    selected = shown[group],
                    optionLabel = { priorityName(it) },
                    groupLabel = name,
                    onSelect = { priority -> onUpdate { it.withMuscle(group, priority) } },
                )
            }
        }
        if (shown.isEmpty()) {
            WizardBodyText(stringResource(R.string.wizard_muscles_empty))
        }
    }
}

internal fun WizardPayload.withMuscle(
    group: MuscleGroup,
    priority: SpecPriority?,
): WizardPayload {
    val next = muscles.with(group, priority)
    return if (next == muscles) this else copy(muscles = next)
}
