package dev.trening.app.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.trening.app.R
import dev.trening.app.feature.napredak.NapredakText
import dev.trening.app.feature.trening.GRAMS_PER_KG
import dev.trening.app.format.DateFormat
import dev.trening.app.format.Formula
import dev.trening.app.format.Notation
import dev.trening.app.format.capitalize
import dev.trening.app.format.numLabel
import dev.trening.app.format.secLabel
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.toGeneratedBlock
import dev.trening.data.db.mapper.toGeneratedItem
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.repo.StoredPlanDay
import dev.trening.data.repo.StoredPlanDose
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.RestKind

internal const val PLAN_ITEM_DETAILS_TAG = "plan_item_details"

@Composable
internal fun PlanDayScreen(
    state: PlanContent<StoredPlanDay>,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    /** Formule uz stavku (Podešavanja → Napredno, T081). */
    showFormulas: Boolean = true,
) {
    PlanPage(stringResource(R.string.plan_day_title), "PlanDay", modifier, onBack, readOnly) {
        PlanResult(state, stringResource(R.string.plan_day_empty)) { stored ->
            PlanDayDetails(stored, showFormulas)
        }
    }
}

@Composable
private fun PlanDayDetails(
    day: StoredPlanDay,
    showFormulas: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val summary = day.summary
        var selectedItemId by rememberSaveable(summary.day.id) { mutableStateOf<Long?>(null) }
        var selectedBaseline by rememberSaveable(summary.day.id) { mutableStateOf(false) }
        val status = summary.status.planLabel()
        PlanHeading(summary.day.title)
        Text(capitalize(DateFormat.format(summary.day.date)))
        Text(summary.day.planPhaseLine())
        Text(text = status, modifier = Modifier.semantics { stateDescription = status })
        Notation.dayNotes(summary.day.notes).forEach { Text(it) }

        PlanHeading(stringResource(R.string.plan_baseline))
        val baseline = day.baseline
        if (baseline == null) {
            Text(stringResource(R.string.plan_baseline_empty))
        } else {
            PlanDoseContent(baseline) {
                selectedBaseline = true
                selectedItemId = it
            }
        }
        PlanHeading(stringResource(R.string.plan_adjusted))
        PlanDoseContent(day.adjusted) {
            selectedBaseline = false
            selectedItemId = it
        }
        val adjustments = remember(day.adjusted) { day.adjusted.allChanges() }
        if (adjustments.isNotEmpty()) {
            PlanHeading(stringResource(R.string.plan_changes))
            adjustments.forEach { PlanChangeDetails(it) }
        }

        PlanHeading(stringResource(R.string.plan_actual))
        PlanActualContent(day)
        PlanAccessoryTrends(day)

        val selectedDose = if (selectedBaseline) baseline else day.adjusted
        val id = selectedItemId
        if (selectedDose != null && id != null) {
            val block = selectedDose.tree.blocks.firstOrNull { it.items.any { item -> item.id == id } }
            val item = block?.items?.firstOrNull { it.id == id }
            if (block != null && item != null) {
                PlanItemSheet(selectedDose, block, item, showFormulas, onClose = { selectedItemId = null })
            }
        }
    }
}

@Composable
private fun PlanDoseContent(
    dose: StoredPlanDose,
    onItem: (Long) -> Unit,
) {
    val blocks =
        remember(dose) {
            dose.tree.blocks
                .sortedBy { it.block.position }
                .map { it to it.toGeneratedBlock() }
        }
    if (blocks.isEmpty()) Text(stringResource(R.string.plan_blocks_empty))
    blocks.forEach { (stored, block) ->
        TgCard {
            PlanHeading(Notation.blockTitle(block))
            block.text?.let { Text(it) }
            Text(block.restKind.planLabel())
            Notation.rest(block)?.let { Text(it) }
            when (block.restKind) {
                RestKind.EMOM -> Text(stringResource(R.string.plan_timer_emom))
                RestKind.FIKSNA, RestKind.DO, RestKind.PO_PONAVLJANJU, RestKind.ACTIVE_REST -> {
                    Text(stringResource(R.string.plan_timer_rest))
                }
                RestKind.MINIMALNA, RestKind.NEMA -> Unit
            }
            (Notation.restDetails(block) + Notation.blockHints(block)).forEach { Text(it) }
            val ids = stored.items.associate { it.position to it.id }
            block.items.forEach { item ->
                val id = ids.getValue(item.position)
                PlanItemRow(block, item, onClick = { onItem(id) })
            }
        }
    }
}

@Composable
private fun PlanItemRow(
    block: GeneratedBlock,
    item: GeneratedItem,
    onClick: () -> Unit,
) {
    val name = Notation.exerciseName(item.exerciseCode)
    val dose =
        if (Notation.isPenaltyItem(block, item)) Notation.penaltyLine(block, item) else Notation.itemDose(block, item)
    TgListItem(
        headline = name,
        supporting =
            listOfNotNull(
                dose.takeIf(String::isNotEmpty),
                Notation.substitutionText(item),
                Notation.itemNote(item, block),
            ).joinToString("\n"),
        onClick = onClick,
    )
}

@Composable
private fun PlanActualContent(day: StoredPlanDay) {
    if (day.actual.isEmpty()) {
        Text(stringResource(R.string.plan_actual_empty))
        return
    }
    val logs = day.actual.groupBy(SetLogEntity::planItemId)
    day.adjusted.tree.blocks.sortedBy { it.block.position }.forEach { block ->
        block.items.sortedBy(PlanItemEntity::position).forEach { item ->
            val entries = logs[item.id].orEmpty()
            if (entries.isNotEmpty()) {
                TgCard {
                    PlanHeading(Notation.exerciseName(item.toGeneratedItem().exerciseCode))
                    entries.forEach { log ->
                        val reps = log.actualReps ?: log.targetReps
                        val duration = log.actualDurationSec ?: log.targetDurationSec
                        val result =
                            when {
                                !log.done -> stringResource(R.string.plan_not_done)
                                reps != null -> stringResource(R.string.plan_reps, reps)
                                duration != null -> secLabel(duration)
                                else -> stringResource(R.string.plan_done)
                            }
                        Text(stringResource(R.string.plan_set_result, log.setIndex + 1, result))
                        if (log.done && item.role == ItemRole.ACCESSORY) {
                            val measures =
                                listOfNotNull(
                                    (log.loadG ?: item.loadG)?.let {
                                        stringResource(
                                            R.string.accessory_kg,
                                            numLabel(it / GRAMS_PER_KG),
                                        )
                                    },
                                    (log.supportHeightCm ?: item.supportHeightCm)?.let {
                                        stringResource(
                                            R.string.accessory_cm,
                                            it,
                                        )
                                    },
                                    log.rir?.let { stringResource(R.string.accessory_model_rir, it) },
                                )
                            if (measures.isNotEmpty()) Text(measures.joinToString(" · "))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlanAccessoryTrends(day: StoredPlanDay) {
    if (day.accessories.isEmpty()) return
    PlanHeading(stringResource(R.string.accessory_plan_trends))
    day.accessories.forEach { series ->
        TgCard {
            PlanHeading(NapredakText.accessoryTitle(series))
            Text(NapredakText.accessoryLatest(series.points.last()))
            NapredakText.accessoryLoads(series)?.let { Text(it) }
            Text(NapredakText.accessoryChange(series))
        }
    }
}

@Composable
private fun PlanItemSheet(
    dose: StoredPlanDose,
    storedBlock: PlanBlockWithItems,
    storedItem: PlanItemEntity,
    showFormulas: Boolean,
    onClose: () -> Unit,
) {
    val block = remember(storedBlock) { storedBlock.toGeneratedBlock() }
    val item = block.items.first { it.position == storedItem.position }
    val trainingMax = storedItem.trainingMaxRevisionId != null || item.baseCode in dose.trainingMaxBases
    TgSheet(
        title = Notation.exerciseName(item.exerciseCode),
        onDismissRequest = onClose,
        modifier = Modifier.testTag(PLAN_ITEM_DETAILS_TAG),
    ) {
        Text(Notation.itemDose(block, item))
        if (showFormulas) {
            PlanHeading(stringResource(R.string.plan_formula))
            Formula.lines(block, item, trainingMax).forEach { Text(it) }
        }
        if (trainingMax) Text(Formula.TRAINING_MAX_NOTE)
        item.band?.let { Text(stringResource(R.string.plan_band, it)) }
        Notation.substitutionText(item)?.let { Text(it) }
        val changes = dose.itemChanges(storedBlock.block, storedItem)
        if (changes.isNotEmpty()) {
            PlanHeading(stringResource(R.string.plan_changes))
            changes.forEach { PlanChangeDetails(it) }
        }
    }
}

@Composable
private fun PlanChangeDetails(change: PlanChange) {
    Column {
        Text(text = change.reason, style = MaterialTheme.typography.bodyLarge)
        change.explanation?.let { Text(it) }
        Text(stringResource(R.string.plan_before_dose, change.before?.planLabel() ?: "—"))
        Text(stringResource(R.string.plan_after_dose, change.after?.planLabel() ?: "—"))
    }
}
