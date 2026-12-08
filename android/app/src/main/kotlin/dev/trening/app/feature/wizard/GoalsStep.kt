package dev.trening.app.feature.wizard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.ui.FormSection
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgRadioRow
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgScales
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TestCode
import dev.trening.engine.templates.ELBOW_EXCLUDED_TESTS
import dev.trening.engine.templates.TEST_DEFS
import java.time.LocalDate

private const val TARGET_TEXT_MAX = 80
private const val TARGET_DATE_MAX = 12

/** Testovi koje korisnik moze da oznaci kao omiljene (PRD F13.2); osnovni testovi, bez varijanti. */
private val PREFERABLE_TESTS: List<TestCode> =
    listOf(TestCode.Z, TestCode.N, TestCode.A, TestCode.P, TestCode.S, TestCode.B, TestCode.BUR)

private val GOAL_ORDER: List<Goal> = listOf(Goal.MAX, Goal.IZDRZLJIVOST, Goal.IZGLED)

@Composable
internal fun goalName(goal: Goal): String =
    stringResource(
        when (goal) {
            Goal.MAX -> R.string.wizard_goal_max
            Goal.IZDRZLJIVOST -> R.string.wizard_goal_izdrzljivost
            Goal.IZGLED -> R.string.wizard_goal_izgled
        },
    )

@Composable
private fun goalQuestion(goal: Goal): String =
    stringResource(
        when (goal) {
            Goal.MAX -> R.string.wizard_goal_question_max
            Goal.IZDRZLJIVOST -> R.string.wizard_goal_question_izdrzljivost
            Goal.IZGLED -> R.string.wizard_goal_question_izgled
        },
    )

/** Korak `goals`: tri pitanja 0-4 (obavezna) i opciona dodatna pitanja (PRD F13.2). */
@Composable
internal fun GoalsStep(
    payload: WizardPayload,
    today: LocalDate,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
    modifier: Modifier = Modifier,
) {
    val goals = payload.goals
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        WizardBodyText(stringResource(R.string.wizard_goals_intro))
        GOAL_ORDER.forEach { goal ->
            FormSection(goalName(goal)) {
                WizardBodyText(goalQuestion(goal))
                TgScaleSelector(
                    range = TgScales.ZeroToFour,
                    selected = goals.answers[goal],
                    onSelect = { value -> onUpdate { it.withGoalAnswer(goal, value) } },
                    lowLabel = stringResource(R.string.wizard_scale_low),
                    highLabel = stringResource(R.string.wizard_scale_high),
                )
            }
        }
        if (!goals.allAnswered) {
            WizardBodyText(stringResource(R.string.wizard_goals_missing))
        }
        if (WizardPriorities.needsMostImportant(goals)) {
            MostImportantQuestion(goals, onUpdate)
        }
        OptionalQuestions(goals, payload.state.elbowInjury, today, onUpdate)
    }
}

/** Nova ocena menja predlog, pa se ranije izmene proporcija odbacuju (D181). */
internal fun WizardPayload.withGoalAnswer(
    goal: Goal,
    value: Int,
): WizardPayload {
    val next = goals.withAnswer(goal, value)
    if (next == goals) return this
    return copy(goals = next, priorityEdits = null)
}

@Composable
private fun MostImportantQuestion(
    goals: GoalsAnswers,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    val allZero = goals.allZero
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_most_important_title))
        WizardBodyText(
            stringResource(if (allZero) R.string.wizard_most_important_zero else R.string.wizard_most_important_tie),
        )
        WizardChoiceGroup {
            GOAL_ORDER.forEach { goal ->
                TgRadioRow(
                    label = goalName(goal),
                    selected = goals.mostImportant == goal,
                    onClick = { onUpdate { it.withMostImportant(goal) } },
                )
            }
            if (allZero) {
                TgRadioRow(
                    label = stringResource(R.string.wizard_most_important_balanced),
                    selected = goals.mostImportant == null,
                    onClick = { onUpdate { it.withMostImportant(null) } },
                )
            }
        }
    }
}

internal fun WizardPayload.withMostImportant(goal: Goal?): WizardPayload =
    if (goals.mostImportant == goal) this else copy(goals = goals.copy(mostImportant = goal), priorityEdits = null)

@Composable
private fun OptionalQuestions(
    goals: GoalsAnswers,
    elbowInjury: Boolean,
    today: LocalDate,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    val hasContent =
        goals.targetText.isNotEmpty() || goals.targetDateText.isNotEmpty() || goals.mode != null ||
            goals.preferredTests.isNotEmpty()
    var expanded by rememberSaveable { mutableStateOf(hasContent) }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        TgButton(
            text = stringResource(if (expanded) R.string.wizard_optional_hide else R.string.wizard_optional_show),
            onClick = { expanded = !expanded },
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.fillMaxWidth(),
        )
        if (!expanded) return@Column
        TgTextField(
            value = goals.targetText,
            onValueChange = { text -> onUpdate { it.withGoals { copy(targetText = text.take(TARGET_TEXT_MAX)) } } },
            label = stringResource(R.string.wizard_target_text_label),
        )
        val dateError =
            when (TargetDate.parse(goals.targetDateText, today)) {
                TargetDate.Malformed -> stringResource(R.string.wizard_target_date_malformed)
                TargetDate.NotInFuture -> stringResource(R.string.wizard_target_date_past)
                else -> null
            }
        TgTextField(
            value = goals.targetDateText,
            onValueChange = { text -> onUpdate { it.withGoals { copy(targetDateText = text.take(TARGET_DATE_MAX)) } } },
            label = stringResource(R.string.wizard_target_date_label),
            placeholder = stringResource(R.string.wizard_target_date_hint),
            errorText = dateError,
        )
        ModeQuestion(goals.mode, onUpdate)
        PreferredTests(goals.preferredTests, elbowInjury, onUpdate)
    }
}

private fun WizardPayload.withGoals(change: GoalsAnswers.() -> GoalsAnswers): WizardPayload =
    copy(goals = goals.change())

@Composable
private fun ModeQuestion(
    mode: GoalMode?,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_mode_title))
        WizardChoiceGroup {
            TgRadioRow(
                label = stringResource(R.string.wizard_mode_progress),
                selected = mode == GoalMode.PROGRESS,
                onClick = { onUpdate { it.withGoals { copy(mode = GoalMode.PROGRESS) } } },
            )
            TgRadioRow(
                label = stringResource(R.string.wizard_mode_maintain),
                selected = mode == GoalMode.MAINTAIN,
                onClick = { onUpdate { it.withGoals { copy(mode = GoalMode.MAINTAIN) } } },
            )
            TgRadioRow(
                label = stringResource(R.string.wizard_mode_any),
                selected = mode == null,
                onClick = { onUpdate { it.withGoals { copy(mode = null) } } },
            )
        }
    }
}

@Composable
private fun PreferredTests(
    selected: Set<TestCode>,
    elbowInjury: Boolean,
    onUpdate: ((WizardPayload) -> WizardPayload) -> Unit,
) {
    val options = PREFERABLE_TESTS.filter { !elbowInjury || it !in ELBOW_EXCLUDED_TESTS }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.wizard_tests_title))
        WizardBodyText(stringResource(R.string.wizard_tests_hint))
        options.forEach { code ->
            val name = TEST_DEFS.getValue(code).name.replaceFirstChar { it.uppercaseChar() }
            TgSwitch(
                checked = code in selected,
                onCheckedChange = { on ->
                    onUpdate { payload ->
                        val current = payload.goals.preferredTests
                        val tests = if (on) current + code else current - code
                        payload.withGoals { copy(preferredTests = tests) }
                    }
                },
                label = name,
            )
        }
    }
}
