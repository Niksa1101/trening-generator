package dev.trening.app.feature.trening

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgSetSquare
import dev.trening.designsystem.component.TgSetSquareGroup
import dev.trening.designsystem.component.TgSetState
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SkipReason

/** Test tag kvadratica serije (blok, stavka i indeks su isti za plan i snapshot). */
fun treningSquareTag(
    block: Int,
    item: Int,
    index: Int,
): String = "trening_square:$block:$item:$index"

const val TRENING_PENALTY_TAG = "trening_penalty"
const val TRENING_REHAB_TOGGLE_TAG = "trening_rehab_toggle"
const val TRENING_REHAB_DOSE_TAG = "trening_rehab_dose"

private const val MAX_REPS = 999
private const val MAX_SECONDS = 3600
private const val SECONDS_STEP = 5

/** Sve sto kartice i listovi mogu da traze od ekrana; ekran ih povezuje sa [TreningViewModel]. */
internal class TreningActions(
    val onSquare: (ItemKey, Int) -> Unit,
    val onEditRequest: (ItemKey, Int) -> Unit,
    val onOptions: (ItemKey) -> Unit,
    val onPenaltyStep: (ItemKey, Int) -> Unit,
    val onRehabToggle: (RehabKind, Boolean) -> Unit,
    val onRehabDose: (RehabKind) -> Unit,
    val onStartEmom: (Int) -> Unit = {},
    val onStartBeep: (Int) -> Unit = {},
)

const val TRENING_EMOM_START_TAG = "trening_emom_start"
const val TRENING_BEEP_START_TAG = "trening_beep_start"

@Composable
internal fun BlockCard(
    block: BlockModel,
    day: DayModel,
    actions: TreningActions,
    modifier: Modifier = Modifier,
    items: List<ItemModel> = block.items,
) {
    val rehab = block.rehab
    if (rehab != null) {
        RehabCard(block, rehab, actions, modifier)
        return
    }
    // Stranica jedne vežbe (D237): zaglavlje bloka (pauza, uputstva, tajmer) ostaje, ispod je samo ta vežba.
    TgCard(modifier = modifier, tone = TgCardTone.Elevated) {
        Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
            Text(
                text = block.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            block.rest?.let {
                Text(
                    text = stringResource(R.string.trening_block_rest, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            (block.hints + listOfNotNull(block.text)).forEach {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        BlockTimerButton(block, day, actions)
        items.forEach { item -> ItemSection(item, day, actions) }
    }
}

/** Dugme tajmera bloka (F6.2, F6.3): EMOM od prvog neuradjenog intervala, beep test sa pripremom. */
@Composable
private fun BlockTimerButton(
    block: BlockModel,
    day: DayModel,
    actions: TreningActions,
) {
    if (day.closed) return
    if (block.beepTest != null) {
        TgButton(
            text = stringResource(R.string.trening_beep_start),
            onClick = { actions.onStartBeep(block.position) },
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(TRENING_BEEP_START_TAG),
        )
        return
    }
    val interval = block.restBlock.emomIntervalSec ?: return
    if (block.kind != BlockKind.EMOM || interval <= 0 || block.items.isEmpty()) return
    val squares = block.items.flatMap { it.squares }
    val finished = squares.none { it.status == SquareStatus.PENDING }
    val started = squares.any { it.status == SquareStatus.DONE }
    TgButton(
        text =
            stringResource(
                when {
                    finished -> R.string.trening_emom_done
                    started -> R.string.trening_emom_resume
                    else -> R.string.trening_emom_start
                },
            ),
        onClick = { actions.onStartEmom(block.position) },
        enabled = !finished,
        size = TgButtonSize.Large,
        modifier = Modifier.fillMaxWidth().testTag(TRENING_EMOM_START_TAG),
    )
}

@Composable
private fun ItemSection(
    item: ItemModel,
    day: DayModel,
    actions: TreningActions,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.semantics { heading() },
                )
                if (item.dose.isNotEmpty()) Text(text = item.dose, style = TgTheme.type.dose)
                itemDetails(item).forEach {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!day.closed) {
                val description = stringResource(R.string.trening_item_options_for, item.name)
                TgButton(
                    text = stringResource(R.string.trening_item_options),
                    onClick = { actions.onOptions(item.key) },
                    variant = TgButtonVariant.Ghost,
                    modifier = Modifier.semantics { contentDescription = description },
                )
            }
        }
        if (item.penalty) {
            PenaltyCounter(item, day, actions)
        } else {
            SetSquares(item, day, actions)
        }
    }
}

@Composable
private fun itemDetails(item: ItemModel): List<String> =
    buildList {
        addAll(item.notes)
        item.targetRir?.let { add(stringResource(R.string.trening_item_rir, it)) }
        item.band?.let { add(stringResource(R.string.trening_item_band, it)) }
        item.tempo?.let { add(stringResource(R.string.trening_item_tempo, it)) }
        if (item.cancelledCount > 0) add(stringResource(R.string.trening_item_cancelled, item.cancelledCount))
    }

@Composable
private fun SetSquares(
    item: ItemModel,
    day: DayModel,
    actions: TreningActions,
    modifier: Modifier = Modifier,
) {
    val active = if (day.activeItem == item.key) item.nextPending?.index else null
    val caption =
        stringResource(
            when (item.caption) {
                SetsCaption.SETS -> R.string.trening_sets_caption_sets
                SetsCaption.ROUNDS -> R.string.trening_sets_caption_rounds
                SetsCaption.INTERVALS -> R.string.trening_sets_caption_intervals
            },
        )
    val longClickLabel = stringResource(R.string.trening_square_long_click)
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        item.groups.forEachIndexed { groupIndex, group ->
            val title =
                if (item.groups.size > 1) stringResource(R.string.trening_group_title, groupIndex + 1) else caption
            val states = group.map { it.toState(active) }
            TgSetSquareGroup(title = title, states = states) {
                group.forEachIndexed { position, square ->
                    TgSetSquare(
                        label = square.label,
                        state = states[position],
                        onClick = { actions.onSquare(item.key, square.index) },
                        setNumber = square.setNumber,
                        modifier = Modifier.testTag(treningSquareTag(item.blockPosition, item.position, square.index)),
                        partNumber = square.partNumber,
                        enabled = !day.closed && square.status != SquareStatus.CANCELLED,
                        onLongClick = { actions.onEditRequest(item.key, square.index) },
                        onLongClickLabel = longClickLabel,
                    )
                }
            }
        }
    }
}

private fun SquareModel.toState(activeIndex: Int?): TgSetState =
    when (status) {
        SquareStatus.DONE -> TgSetState.Done
        SquareStatus.SKIPPED, SquareStatus.CANCELLED -> TgSetState.Skipped
        SquareStatus.PENDING -> if (index == activeIndex) TgSetState.Active else TgSetState.Pending
    }

@Composable
private fun PenaltyCounter(
    item: ItemModel,
    day: DayModel,
    actions: TreningActions,
    modifier: Modifier = Modifier,
) {
    val max = item.squares.count { it.status != SquareStatus.CANCELLED }
    val done = item.doneCount
    Column(
        modifier = modifier.testTag(TRENING_PENALTY_TAG),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        Text(
            text = stringResource(R.string.trening_penalty_counted, done, max),
            style = MaterialTheme.typography.bodyMedium,
        )
        TgNumberStepper(
            value = done,
            onValueChange = { actions.onPenaltyStep(item.key, if (it > done) 1 else -1) },
            label = stringResource(R.string.trening_penalty_label),
            range = 0..max,
            enabled = !day.closed,
        )
        Text(
            text = stringResource(R.string.trening_penalty_hint, max),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RehabCard(
    block: BlockModel,
    rehab: RehabModel,
    actions: TreningActions,
    modifier: Modifier = Modifier,
) {
    val name =
        stringResource(
            if (rehab.kind ==
                RehabKind.REHAB
            ) {
                R.string.trening_rehab_name_rehab
            } else {
                R.string.trening_rehab_name_prehab
            },
        )
    TgCard(modifier = modifier, tone = TgCardTone.Elevated) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = block.title,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            if (rehab.done) TgBadge(stringResource(R.string.trening_rehab_done), variant = TgBadgeVariant.Default)
        }
        rehab.minutes?.let {
            Text(stringResource(R.string.trening_rehab_logged_minutes, it), style = MaterialTheme.typography.bodyMedium)
        }
        rehab.doseNote?.let {
            Text(stringResource(R.string.trening_rehab_logged_note, it), style = MaterialTheme.typography.bodyMedium)
        }
        val state =
            stringResource(
                if (rehab.done) R.string.trening_rehab_state_done else R.string.trening_rehab_state_pending,
                name,
            )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            TgButton(
                text = stringResource(if (rehab.done) R.string.trening_rehab_unmark else R.string.trening_rehab_mark),
                onClick = { actions.onRehabToggle(rehab.kind, !rehab.done) },
                size = TgButtonSize.Large,
                variant = if (rehab.done) TgButtonVariant.Outline else TgButtonVariant.Default,
                leadingIcon = if (rehab.done) null else TgIcons.check,
                modifier = Modifier.testTag(TRENING_REHAB_TOGGLE_TAG).semantics { contentDescription = state },
            )
            TgButton(
                text = stringResource(R.string.trening_rehab_dose),
                onClick = { actions.onRehabDose(rehab.kind) },
                size = TgButtonSize.Large,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.testTag(TRENING_REHAB_DOSE_TAG),
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Listovi
// ---------------------------------------------------------------------------

/** Izmena stvarnog broja serije (F5.1); izmena nikad ne dira tajmer. */
@Composable
internal fun EditSetSheet(
    item: ItemModel,
    square: SquareModel,
    onSave: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val seconds = square.isDurationBased
    val initial =
        if (seconds) {
            square.actualDurationSec ?: square.targetDurationSec
        } else {
            square.actualReps
                ?: square.targetReps
        }
    var value by rememberSaveable { mutableIntStateOf(initial ?: 0) }
    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.trening_edit_title, item.name, square.setNumber),
        modifier = modifier,
    ) {
        val target = if (seconds) square.targetDurationSec else square.targetReps
        target?.let {
            Text(
                text =
                    stringResource(
                        if (seconds) R.string.trening_edit_target_seconds else R.string.trening_edit_target_reps,
                        it,
                    ),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        TgNumberStepper(
            value = value,
            onValueChange = { value = it },
            label =
                stringResource(
                    if (seconds) R.string.trening_edit_seconds_label else R.string.trening_edit_reps_label,
                ),
            range = 0..(if (seconds) MAX_SECONDS else MAX_REPS),
            step = if (seconds) SECONDS_STEP else 1,
        )
        Text(
            text = stringResource(R.string.trening_edit_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgButton(
            text =
                stringResource(
                    if (square.status == SquareStatus.DONE) R.string.trening_edit_save else R.string.trening_edit_check,
                ),
            onClick = { onSave(value) },
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** "Ne mogu / preskoci / prijavi bol" za jednu stavku (PRD F22). */
@Composable
internal fun ItemOptionsSheet(
    item: ItemModel,
    onCant: () -> Unit,
    onSkipItem: () -> Unit,
    onPain: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasPending = item.nextPending != null
    TgSheet(onDismissRequest = onDismiss, title = item.name, modifier = modifier) {
        OptionRow(
            stringResource(R.string.trening_option_cant),
            stringResource(R.string.trening_option_cant_hint),
            hasPending,
            onCant,
        )
        OptionRow(
            stringResource(R.string.trening_option_skip_item),
            stringResource(R.string.trening_option_skip_item_hint),
            hasPending,
            onSkipItem,
        )
        OptionRow(
            stringResource(R.string.trening_option_pain),
            stringResource(R.string.trening_option_pain_hint),
            true,
            onPain,
        )
    }
}

@Composable
private fun OptionRow(
    label: String,
    hint: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        TgButton(
            text = label,
            onClick = onClick,
            enabled = enabled,
            size = TgButtonSize.Large,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Razlog preskakanja je obavezan: nema dugmeta "preskoci" bez izabranog razloga (F5.2). */
@Composable
internal fun SkipReasonSheet(
    title: String,
    onReason: (SkipReason) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TgSheet(onDismissRequest = onDismiss, title = title, modifier = modifier) {
        Text(
            text = stringResource(R.string.trening_skip_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SkipReason.entries.forEach { reason ->
            TgButton(
                text = stringResource(reason.labelRes()),
                onClick = { onReason(reason) },
                size = TgButtonSize.Large,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

internal fun SkipReason.labelRes(): Int =
    when (this) {
        SkipReason.TIME -> R.string.trening_reason_time
        SkipReason.EQUIPMENT -> R.string.trening_reason_equipment
        SkipReason.FATIGUE -> R.string.trening_reason_fatigue
        SkipReason.PAIN -> R.string.trening_reason_pain
        SkipReason.SAFETY -> R.string.trening_reason_safety
        SkipReason.OTHER -> R.string.trening_reason_other
    }

/** Neobavezna doza rehab/prehab (F9): minute i napomena; prazno znaci da doza nije uneta. */
@Composable
internal fun RehabDoseSheet(
    rehab: RehabModel,
    name: String,
    onSave: (Int?, String?) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var minutes by rememberSaveable { mutableIntStateOf(rehab.minutes ?: 0) }
    var note by rememberSaveable { mutableStateOf(rehab.doseNote.orEmpty()) }
    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.trening_rehab_dose_title, name),
        modifier = modifier,
    ) {
        TgNumberStepper(
            value = minutes,
            onValueChange = { minutes = it },
            label = stringResource(R.string.trening_rehab_minutes_label),
            range = 0..TreningRepository.REHAB_MINUTES.last,
        )
        Text(
            text = stringResource(R.string.trening_rehab_minutes_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgTextField(
            value = note,
            onValueChange = { note = it.take(TreningRepository.REHAB_NOTE_MAX) },
            label = stringResource(R.string.trening_rehab_note_label),
            singleLine = false,
        )
        TgButton(
            text = stringResource(R.string.trening_rehab_save),
            onClick = { onSave(minutes.takeIf { it > 0 }, note) },
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().heightIn(min = TgTheme.spacing.primaryAction),
        )
    }
}
