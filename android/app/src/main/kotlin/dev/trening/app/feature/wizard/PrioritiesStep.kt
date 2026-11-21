package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.Goal
import dev.trening.engine.periodization.Priorities

private const val PERCENT_STEP = 5

/** Korak `priorities`: predlog iz engine-a, izmenljive proporcije sa zbirom 100 (PRD F13.2). */
@Composable
internal fun PrioritiesStep(
    payload: WizardPayload,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val priorities = payload.priorities
    val summary = priorities.summaryText(payload.goals)
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        WizardBodyText(stringResource(R.string.wizard_priorities_intro))
        Text(
            text = stringResource(R.string.wizard_priorities_summary, summary),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.testTag(WIZARD_PRIORITIES_SUMMARY_TAG),
        )
        if (payload.goals.allZero) {
            WizardBodyText(stringResource(R.string.wizard_priorities_zero_note))
        }
        WizardBodyText(stringResource(R.string.wizard_priorities_edit_hint, Priorities.TOTAL))
        Goal.entries.forEach { goal ->
            TgCard {
                val label = goalName(goal)
                WizardSectionTitle(label)
                TgNumberStepper(
                    value = priorities[goal] ?: 0,
                    onValueChange = { value -> onUpdate { it.withPriorityEdit(goal, value) } },
                    label = stringResource(R.string.wizard_priority_stepper_label, label),
                    range = 0..Priorities.TOTAL,
                    step = PERCENT_STEP,
                )
            }
        }
        WizardBodyText(stringResource(R.string.wizard_priorities_sum, priorities.values.sum()))
        if (payload.priorityEdits != null) {
            TgButton(
                text = stringResource(R.string.wizard_priorities_reset),
                onClick = { onUpdate { it.copy(priorityEdits = null) } },
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Izmena jednog procenta; ostala dva se prilagode (zbir 100), a izmena se cuva u nacrtu. */
internal fun WizardPayload.withPriorityEdit(
    goal: Goal,
    value: Int,
): WizardPayload {
    val next = WizardPriorities.edit(priorities, goal, value)
    return if (next == priorities) this else copy(priorityEdits = next)
}

/** "Max 50%, Izgled 30%, Izdržljivost 20%" (PRD F13.2). */
@Composable
private fun Map<Goal, Int>.summaryText(goals: GoalsAnswers): String {
    val parts = WizardPriorities.ranked(this, goals).map { "${goalName(it.first)} ${it.second}%" }
    return parts.joinToString(", ")
}
