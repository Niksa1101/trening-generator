package dev.trening.app.feature.lakat

import androidx.annotation.StringRes
import dev.trening.app.R
import dev.trening.data.repo.ElbowOverview
import dev.trening.data.repo.PainCellKey
import dev.trening.engine.injury.ElbowExitCriterion
import dev.trening.engine.injury.MissingEvidence
import dev.trening.engine.injury.MissingEvidenceField
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.Side
import java.time.LocalDate

// Tekstovi ekrana Lakat (T080) kao resursi; računanje ostaje u `:data`/`:engine`.

internal object LakatText {
    /** Šta nedostaje za napredovanje, jednom po datumu i polju (L i P traže isto). */
    fun missing(items: List<MissingEvidence>): List<Pair<Int, LocalDate>> =
        items
            .mapNotNull { item ->
                runCatching { LocalDate.parse(item.planDayId) }.getOrNull()?.let { item.field to it }
            }.distinct()
            .sortedWith(compareBy({ it.second }, { it.first.ordinal }))
            .map { (field, date) -> missingText(field) to date }

    @StringRes
    fun missingText(field: MissingEvidenceField): Int =
        when (field) {
            MissingEvidenceField.MORNING_LOG -> R.string.lakat_missing_morning
            MissingEvidenceField.DURING_LOG -> R.string.lakat_missing_during
            MissingEvidenceField.PHASE_CHECK -> R.string.lakat_missing_check
            MissingEvidenceField.PLANNED_DOSE -> R.string.lakat_missing_dose
            MissingEvidenceField.TECHNIQUE -> R.string.lakat_missing_technique
            MissingEvidenceField.FUNCTION -> R.string.lakat_missing_function
            MissingEvidenceField.ROM -> R.string.lakat_missing_rom
            MissingEvidenceField.TREND -> R.string.lakat_missing_trend
        }

    /** Zašto se režim još ne može isključiti (kriterijumi engine-a i otvoren predlog). */
    fun exitReasons(overview: ElbowOverview): List<Int> {
        val unmet =
            overview.exit
                ?.unmet
                .orEmpty()
                .map(::exitText)
        val proposal = if (overview.proposals.isNotEmpty()) listOf(R.string.lakat_exit_proposal) else emptyList()
        return (proposal + unmet).ifEmpty { listOf(R.string.lakat_exit_safety) }
    }

    @StringRes
    fun exitText(criterion: ElbowExitCriterion): Int =
        when (criterion) {
            ElbowExitCriterion.NOT_ACTIVE -> R.string.lakat_exit_not_active
            ElbowExitCriterion.L_NOT_FINAL -> R.string.lakat_exit_l_not_final
            ElbowExitCriterion.P_NOT_FINAL -> R.string.lakat_exit_p_not_final
            ElbowExitCriterion.L_TOO_SHORT -> R.string.lakat_exit_l_too_short
            ElbowExitCriterion.P_TOO_SHORT -> R.string.lakat_exit_p_too_short
            ElbowExitCriterion.NOT_ENOUGH_TRAININGS -> R.string.lakat_exit_trainings
            ElbowExitCriterion.PAIN_NOT_STABLE -> R.string.lakat_exit_pain
            ElbowExitCriterion.FUNCTION_UNKNOWN -> R.string.lakat_exit_function
            ElbowExitCriterion.SAFETY -> R.string.lakat_exit_safety
        }

    @StringRes
    fun cell(cell: PainCellKey): Int =
        when {
            cell.side == Side.LEVI && cell.location == PainLocation.SPOLJA -> R.string.lakat_pain_cell_left_outer
            cell.side == Side.LEVI -> R.string.lakat_pain_cell_left_inner
            cell.location == PainLocation.SPOLJA -> R.string.lakat_pain_cell_right_outer
            else -> R.string.lakat_pain_cell_right_inner
        }

    @StringRes
    fun function(value: FunctionLoss): Int =
        when (value) {
            FunctionLoss.NONE -> R.string.lakat_pain_function_none
            FunctionLoss.MILD -> R.string.lakat_pain_function_mild
            FunctionLoss.SIGNIFICANT -> R.string.lakat_pain_function_significant
        }

    @StringRes
    fun rom(value: RomStatus): Int =
        when (value) {
            RomStatus.FULL -> R.string.lakat_pain_rom_full
            RomStatus.LIMITED -> R.string.lakat_pain_rom_limited
        }
}
