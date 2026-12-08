package dev.trening.app.feature.plan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import dev.trening.app.R
import dev.trening.app.feature.napredak.NapredakText
import dev.trening.app.feature.trening.GRAMS_PER_KG
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.Formula
import dev.trening.app.format.Notation
import dev.trening.app.format.capitalize
import dev.trening.app.format.numLabel
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.toGeneratedBlock
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.repo.CalendarDaySummary
import dev.trening.data.repo.StoredPlanDay
import dev.trening.data.repo.StoredPlanDose
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgMenuItem
import dev.trening.designsystem.component.TgOverflowMenu
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.component.TgStatusLabel
import dev.trening.designsystem.component.TgStatusMarker
import dev.trening.designsystem.component.tgStatusColor
import dev.trening.designsystem.component.tgStatusName
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.DayType
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.RestKind
import java.time.LocalDate

internal const val PLAN_ITEM_DETAILS_TAG = "plan_item_details"
internal const val PLAN_DAY_PREV_TAG = "plan_day_prev"
internal const val PLAN_DAY_NEXT_TAG = "plan_day_next"
internal const val PLAN_DAY_MENU_REPORT_TAG = "plan_day_menu_report"
internal const val PLAN_DAY_MENU_TODAY_TAG = "plan_day_menu_today"

internal fun planDayItemTag(itemId: Long): String = "plan_day_item_$itemId"

/** Od ovog `fontScale` naviše strelice za dan stoje jedna ispod druge. */
private const val STACKED_FONT_SCALE = 1.3f

/** Duže doze (šeme, TH/BH, EMOM po krugovima) idu manjim brojevima da ne zauzmu pola ekrana. */
private const val SHORT_DOSE_LENGTH = 14

/**
 * Ekran dana (D240-plan): zaglavlje sa datumom i menijem ⋮, kartica dana sa statusom, po vežbi jedna kartica
 * (uz planirano i odrađeno), sklopljeni izmene/početni plan/trendovi i strelice za susedne dane na dnu.
 */
@Composable
internal fun PlanDayScreen(
    date: LocalDate,
    today: LocalDate,
    state: PlanContent<StoredPlanDay>,
    onBack: () -> Unit,
    onStep: (LocalDate) -> Unit,
    onReport: () -> Unit,
    onToday: () -> Unit,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    /** Formule uz stavku (Podešavanja → Napredno, T081). */
    showFormulas: Boolean = true,
) {
    val menu =
        buildList {
            add(
                TgMenuItem(
                    stringResource(R.string.plan_day_report),
                    onReport,
                    testTag = PLAN_DAY_MENU_REPORT_TAG,
                ),
            )
            if (date == today) {
                add(TgMenuItem(stringResource(R.string.plan_day_go_today), onToday, testTag = PLAN_DAY_MENU_TODAY_TAG))
            }
        }
    Column(modifier = modifier.fillMaxSize().testTag(planScreenTag("PlanDay"))) {
        Column(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(TgTheme.spacing.gutter),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        ) {
            TgScreenHeader(
                title =
                    capitalize(DateFormat.format(date, DateStyle.WEEKDAY)) + ", " +
                        DateFormat.format(date, DateStyle.DAY_MONTH),
                onBack = onBack,
                actions = { TgOverflowMenu(menu) },
            )
            if (readOnly) {
                Secondary(stringResource(R.string.plan_read_only), Modifier.testTag(PLAN_READ_ONLY_TAG))
            }
            PlanResult(state, stringResource(R.string.plan_day_empty)) { stored ->
                PlanDayDetails(stored, today, showFormulas)
            }
        }
        DayArrows(date, onStep)
    }
}

@Composable
private fun DayArrows(
    date: LocalDate,
    onStep: (LocalDate) -> Unit,
) {
    val previous: @Composable (Modifier) -> Unit = { modifier ->
        TgButton(
            text = stringResource(R.string.plan_day_previous),
            onClick = { onStep(date.minusDays(1)) },
            modifier = modifier.testTag(PLAN_DAY_PREV_TAG),
            variant = TgButtonVariant.Secondary,
        )
    }
    val next: @Composable (Modifier) -> Unit = { modifier ->
        TgButton(
            text = stringResource(R.string.plan_day_next),
            onClick = { onStep(date.plusDays(1)) },
            modifier = modifier.testTag(PLAN_DAY_NEXT_TAG),
            variant = TgButtonVariant.Secondary,
        )
    }
    TgBottomAction {
        if (LocalDensity.current.fontScale > STACKED_FONT_SCALE) {
            previous(Modifier.fillMaxWidth())
            next(Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
                previous(Modifier.weight(1f))
                next(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlanDayDetails(
    day: StoredPlanDay,
    today: LocalDate,
    showFormulas: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        val summary = day.summary
        var selectedItemId by rememberSaveable(summary.day.id) { mutableStateOf<Long?>(null) }
        var selectedBaseline by rememberSaveable(summary.day.id) { mutableStateOf(false) }
        val baseline = day.baseline
        val rest = summary.day.dayType == DayType.ODMOR

        DayHeaderCard(day, today)

        val hasBlocks =
            day.adjusted.tree.blocks
                .isNotEmpty()
        if (!rest || hasBlocks) {
            PlanHeading(stringResource(R.string.plan_adjusted))
            PlanDoseContent(day.adjusted, day = day) {
                selectedBaseline = false
                selectedItemId = it
            }
        }

        PlanChangesSection(day)
        if (!rest || baseline?.tree?.blocks?.isNotEmpty() == true) {
            PlanBaselineSection(summary.day.id, baseline) {
                selectedBaseline = true
                selectedItemId = it
            }
        }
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
private fun DayHeaderCard(
    day: StoredPlanDay,
    today: LocalDate,
) {
    val summary = day.summary
    val planDay = summary.day
    val rest = planDay.dayType == DayType.ODMOR
    val marker = calendarStatus(CalendarDaySummary(planDay.date, planDay.cycleId, planDay, summary.status), today)
    val isToday = planDay.date == today
    val status =
        when (marker) {
            TgStatus.Missed, TgStatus.Rest -> tgStatusName(marker)
            else -> summary.status.planLabel()
        }
    TgCard(modifier = Modifier.fillMaxWidth(), tone = TgCardTone.Highlight) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            val title = if (rest) stringResource(R.string.plan_day_rest) else planDay.title
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.semantics { heading() },
            )
            if (rest && planDay.title != planDay.dayRole.planLabel()) Secondary(planDay.title)
            if (!rest) Secondary(planDay.planPhaseLine())
            val chip =
                when {
                    !isToday -> status.takeIf { marker != TgStatus.Rest }
                    marker == TgStatus.Rest -> tgStatusName(TgStatus.Today)
                    else -> stringResource(R.string.plan_day_today_status, status)
                }
            if (chip != null) {
                TgStatusLabel(
                    status = if (isToday && marker == TgStatus.Rest) TgStatus.Today else marker,
                    text = chip,
                    modifier = Modifier.semantics { stateDescription = status },
                )
            }
            if (rest &&
                day.adjusted.tree.blocks
                    .isEmpty()
            ) {
                Secondary(stringResource(R.string.plan_day_rest_empty))
            }
            if (marker == TgStatus.Missed && day.actual.isEmpty()) {
                Secondary(stringResource(R.string.plan_day_missed))
            }
            Notation.dayNotes(planDay.notes).forEach { Text(it) }
        }
    }
}

/** Blokovi jedne doze. [day] se daje samo za važeći plan: tada kartice nose "Izmenjeno" i "Urađeno". */
@Composable
private fun PlanDoseContent(
    dose: StoredPlanDose,
    day: StoredPlanDay? = null,
    onItem: (Long) -> Unit,
) {
    val blocks =
        remember(dose) {
            dose.tree.blocks
                .sortedBy { it.block.position }
                .map { it to it.toGeneratedBlock() }
        }
    if (blocks.isEmpty()) Text(stringResource(R.string.plan_blocks_empty))
    val logs = remember(day) { day?.actual.orEmpty().groupBy(SetLogEntity::planItemId) }
    blocks.forEach { (stored, block) ->
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            TgSectionTitle(Notation.blockTitle(block))
            // Pauza bloka sa više vežbi važi za ceo krug, pa stoji jednom; inače je na kartici vežbe.
            val shared = block.items.size != 1
            val lines =
                listOfNotNull(pauseLine(block).takeIf { shared }, block.text) +
                    Notation.restDetails(block) + Notation.blockHints(block)
            if (lines.isNotEmpty()) {
                Column(Modifier.padding(horizontal = TgTheme.spacing.xs)) {
                    lines.forEach { Secondary(it) }
                }
            }
            val rows = stored.items.associateBy(PlanItemEntity::position)
            block.items.forEach { item ->
                val row = rows.getValue(item.position)
                val actual = day?.let { itemActual(block, item, logs[row.id].orEmpty(), it.summary.status) }
                ExerciseCard(
                    block = block,
                    item = item,
                    row = row,
                    pause = pauseLine(block).takeUnless { shared },
                    changed = day != null && changed(dose, stored.block, row),
                    actual = actual,
                    logs = logs[row.id].orEmpty(),
                    onClick = { onItem(row.id) },
                )
            }
        }
    }
}

private fun changed(
    dose: StoredPlanDose,
    block: PlanBlockEntity,
    item: PlanItemEntity,
): Boolean = dose.itemChanges(block, item).isNotEmpty()

@Composable
private fun ExerciseCard(
    block: GeneratedBlock,
    item: GeneratedItem,
    row: PlanItemEntity,
    pause: String?,
    changed: Boolean,
    actual: ItemActual?,
    logs: List<SetLogEntity>,
    onClick: () -> Unit,
) {
    TgCard(modifier = Modifier.fillMaxWidth().testTag(planDayItemTag(row.id)), onClick = onClick) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = Notation.exerciseName(item.exerciseCode),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(end = TgTheme.spacing.sm),
                )
                if (changed) {
                    TgBadge(text = stringResource(R.string.plan_day_changed), variant = TgBadgeVariant.Warning)
                }
            }
            if (Notation.isPenaltyItem(block, item)) {
                Text(Notation.penaltyLine(block, item))
            } else {
                val dose = Notation.itemDose(block, item)
                if (dose.isNotEmpty()) {
                    Text(
                        text = dose,
                        style = if (dose.length <= SHORT_DOSE_LENGTH) TgTheme.type.dose else TgTheme.type.number,
                    )
                }
            }
            pause?.let { Secondary(it) }
            Notation.substitutionText(item)?.let { Secondary(it) }
            Notation.itemNote(item, block)?.let { Secondary(it) }
            if (actual != null) ActualRows(actual, row, logs)
        }
    }
}

@Composable
private fun ActualRows(
    actual: ItemActual,
    row: PlanItemEntity,
    logs: List<SetLogEntity>,
) {
    val missed = stringResource(R.string.plan_day_set_missed)
    val logged = stringResource(R.string.plan_day_set_logged)
    val values =
        actual.results.joinToString(", ") { result ->
            when (result) {
                is SetResult.Value -> result.text
                SetResult.Logged -> logged
                SetResult.Missed -> missed
            }
        }
    val text =
        when (actual.status) {
            TgStatus.Skipped -> stringResource(R.string.plan_day_not_done)
            TgStatus.Partial -> stringResource(R.string.plan_day_done_partial, values, actual.done, actual.planned)
            else -> stringResource(R.string.plan_day_done, values)
        }
    TgSeparator()
    Row(
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Tekst pored već kaže ishod; opis na oznaci bi u spojenoj kartici zamenio ceo tekst za TalkBack.
        TgStatusMarker(actual.status, contentDescription = null)
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = tgStatusColor(actual.status),
            modifier = Modifier.weight(1f),
        )
    }
    if (row.role == ItemRole.ACCESSORY) {
        logs.filter { it.done }.sortedBy { it.setIndex }.forEach { log ->
            val measures = accessoryMeasures(log, row)
            if (measures.isNotEmpty()) {
                Secondary(stringResource(R.string.plan_set_result, log.setIndex + 1, measures))
            }
        }
    }
}

@Composable
private fun accessoryMeasures(
    log: SetLogEntity,
    item: PlanItemEntity,
): String =
    listOfNotNull(
        (log.loadG ?: item.loadG)?.let { stringResource(R.string.accessory_kg, numLabel(it / GRAMS_PER_KG)) },
        (log.supportHeightCm ?: item.supportHeightCm)?.let { stringResource(R.string.accessory_cm, it) },
        log.rir?.let { stringResource(R.string.accessory_model_rir, it) },
    ).joinToString(" · ")

@Composable
private fun PlanChangesSection(day: StoredPlanDay) {
    val changes = remember(day.adjusted) { day.adjusted.allChanges() }
    if (changes.isEmpty()) return
    var open by rememberSaveable(day.summary.day.id) { mutableStateOf(false) }
    TgSectionTitle(stringResource(R.string.plan_actions_heading))
    ToggleButton(
        text =
            if (open) {
                stringResource(R.string.plan_day_changes_hide)
            } else {
                stringResource(R.string.plan_day_changes_show, changes.size)
            },
        onClick = { open = !open },
    )
    if (open) {
        changes.forEach { change ->
            TgCard(modifier = Modifier.fillMaxWidth()) { PlanChangeDetails(change) }
        }
    }
}

@Composable
private fun PlanBaselineSection(
    dayId: Long,
    baseline: StoredPlanDose?,
    onItem: (Long) -> Unit,
) {
    var open by rememberSaveable(dayId) { mutableStateOf(false) }
    TgSectionTitle(stringResource(R.string.plan_baseline))
    if (baseline == null) {
        Text(stringResource(R.string.plan_baseline_empty))
        return
    }
    ToggleButton(
        text = stringResource(if (open) R.string.plan_day_baseline_hide else R.string.plan_day_baseline_show),
        onClick = { open = !open },
    )
    if (open) PlanDoseContent(baseline, onItem = onItem)
}

@Composable
private fun PlanAccessoryTrends(day: StoredPlanDay) {
    if (day.accessories.isEmpty()) return
    var open by rememberSaveable(day.summary.day.id) { mutableStateOf(false) }
    TgSectionTitle(stringResource(R.string.accessory_plan_trends))
    ToggleButton(
        text =
            if (open) {
                stringResource(R.string.plan_day_trends_hide)
            } else {
                stringResource(R.string.plan_day_trends_show, day.accessories.size)
            },
        onClick = { open = !open },
    )
    if (!open) return
    day.accessories.forEach { series ->
        TgCard(modifier = Modifier.fillMaxWidth()) {
            PlanHeading(NapredakText.accessoryTitle(series))
            Text(NapredakText.accessoryLatest(series.points.last()))
            NapredakText.accessoryLoads(series)?.let { Text(it) }
            Text(NapredakText.accessoryChange(series))
        }
    }
}

@Composable
private fun ToggleButton(
    text: String,
    onClick: () -> Unit,
) {
    TgButton(text = text, onClick = onClick, modifier = Modifier.fillMaxWidth(), variant = TgButtonVariant.Outline)
}

@Composable
private fun Secondary(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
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
        PauseDetails(block)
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

/** Vrsta pauze i tajmer bloka: detalji koji nisu na kartici vežbe. */
@Composable
private fun PauseDetails(block: GeneratedBlock) {
    Column {
        Text(block.restKind.planLabel())
        pauseLine(block)?.let { Text(it) }
        when (block.restKind) {
            RestKind.EMOM -> Text(stringResource(R.string.plan_timer_emom))
            RestKind.FIKSNA, RestKind.DO, RestKind.PO_PONAVLJANJU, RestKind.ACTIVE_REST -> {
                Text(stringResource(R.string.plan_timer_rest))
            }
            RestKind.MINIMALNA, RestKind.NEMA -> Unit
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
