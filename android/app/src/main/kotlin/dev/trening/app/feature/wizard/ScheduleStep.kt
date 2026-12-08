package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.app.ui.FormSection
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.schedule.PRE_HEAVY_PULL_CAP
import dev.trening.engine.schedule.SCHEDULE_RULES
import dev.trening.engine.schedule.slotOrder

private const val PERCENT = 100
private const val ELBOW_EMOM_SLOT = 3

@Composable
private fun slotName(slot: ScheduleSlot): String =
    stringResource(
        when (slot) {
            ScheduleSlot.UPPER -> R.string.wizard_schedule_upper
            ScheduleSlot.NOGE -> R.string.wizard_schedule_legs
            ScheduleSlot.ODMOR -> R.string.wizard_schedule_rest
        },
    )

@Composable
private fun problemText(problem: ScheduleProblem): String =
    when (problem) {
        is ScheduleProblem.UpperCount ->
            stringResource(
                R.string.wizard_schedule_err_upper,
                SCHEDULE_RULES.minUpper,
                SCHEDULE_RULES.maxUpper,
                problem.count,
            )
        is ScheduleProblem.LegCount ->
            stringResource(
                R.string.wizard_schedule_err_legs,
                SCHEDULE_RULES.minLegs,
                SCHEDULE_RULES.maxLegs,
                problem.count,
            )
        is ScheduleProblem.ElbowConsecutive ->
            stringResource(
                R.string.wizard_schedule_err_elbow,
                Labels.scheduleDay(problem.first),
                Labels.scheduleDay(problem.second),
            )
    }

/** Korak `schedule`: sedmodnevna mreža sa proverom (PRD F3.4) i pregledom mapiranja slotova (D10). */
@Composable
internal fun ScheduleStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val elbow = payload.state.elbowInjury
    val problems = ScheduleCheck.problems(payload.schedule, elbow)
    val schedule = payload.resolvedSchedule
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        WizardBodyText(stringResource(R.string.wizard_schedule_intro, SCHEDULE_RULES.minUpper, SCHEDULE_RULES.maxUpper))
        if (elbow) WizardBodyText(stringResource(R.string.wizard_schedule_elbow_rule))
        ScheduleDay.entries.forEach { day ->
            val name = Labels.scheduleDay(day)
            FormSection(name) {
                WizardChipChoice(
                    options = ScheduleSlot.entries,
                    selected = schedule.getValue(day),
                    optionLabel = { slotName(it) },
                    groupLabel = name,
                    onSelect = { slot -> onUpdate { it.withScheduleDay(day, slot) } },
                )
            }
        }
        if (schedule != ScheduleCheck.default) {
            TgButton(
                text = stringResource(R.string.wizard_schedule_reset),
                onClick = { onUpdate { it.copy(schedule = ScheduleCheck.default) } },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (problems.isEmpty()) {
            SchedulePreview(schedule, elbow)
        } else {
            Column(
                modifier = Modifier.testTag(WIZARD_SCHEDULE_PROBLEMS_TAG),
                verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            ) {
                problems.forEach { problem ->
                    TgAlert(title = problemText(problem), variant = TgAlertVariant.Destructive)
                }
            }
        }
    }
}

internal fun WizardPayload.withScheduleDay(
    day: ScheduleDay,
    slot: ScheduleSlot,
): WizardPayload {
    val current = resolvedSchedule
    return if (current.getValue(day) == slot) this else copy(schedule = current + (day to slot))
}

/** Pregled mapiranja šablonske nedelje na dane: slot 1 je prvi gornji dan posle odmora (PRD F3.4). */
@Composable
private fun SchedulePreview(
    schedule: Map<ScheduleDay, ScheduleSlot>,
    elbow: Boolean,
) {
    val order = slotOrder(schedule)
    FormSection(
        title = stringResource(R.string.wizard_schedule_preview_title),
        modifier = Modifier.testTag(WIZARD_SCHEDULE_PREVIEW_TAG),
        tone = TgCardTone.Elevated,
    ) {
        WizardBodyText(stringResource(R.string.wizard_schedule_preview_intro))
        order.upper.forEachIndexed { index, day ->
            val slot = index + 1
            WizardBodyText(
                stringResource(
                    if (slot ==
                        1
                    ) {
                        R.string.wizard_schedule_preview_upper_first
                    } else {
                        R.string.wizard_schedule_preview_upper
                    },
                    slot,
                    Labels.scheduleDay(day),
                ),
            )
        }
        order.legs.forEachIndexed { index, day ->
            WizardBodyText(stringResource(R.string.wizard_schedule_preview_legs, index + 1, Labels.scheduleDay(day)))
        }
        order.preHeavy?.let { day ->
            WizardBodyText(
                stringResource(
                    R.string.wizard_schedule_preview_preheavy,
                    Labels.scheduleDay(day),
                    (PRE_HEAVY_PULL_CAP * PERCENT).toInt(),
                ),
            )
        }
        if (elbow && order.upper.size >= ELBOW_EMOM_SLOT) {
            WizardBodyText(
                stringResource(
                    R.string.wizard_schedule_preview_elbow,
                    Labels.scheduleDay(
                        order.upper[
                            ELBOW_EMOM_SLOT -
                                1,
                        ],
                    ),
                ),
            )
        }
    }
}
