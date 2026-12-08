package dev.trening.app.feature.napredak

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.feature.revision.RevisionDependencies
import dev.trening.app.feature.revision.RevisionSheetHost
import dev.trening.app.format.Labels
import dev.trening.data.progress.AccessorySeries
import dev.trening.data.progress.CycleVolume
import dev.trening.data.progress.PainSeries
import dev.trening.data.progress.PriorityWeeks
import dev.trening.data.progress.ProgressSnapshot
import dev.trening.data.progress.TRACKED_FAMILIES
import dev.trening.data.progress.TestSeries
import dev.trening.data.progress.ToleratedSeries
import dev.trening.data.progress.TrainingMaxSeries
import dev.trening.data.progress.Trend
import dev.trening.data.progress.WeekVolume
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgLineChart
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgStatTile
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.theme.TgTheme

internal const val NAPREDAK_SCREEN_TAG = "napredak_screen"
internal const val NAPREDAK_ELBOW_TAG = "napredak_elbow"

/** Od ovog `fontScale` naviše pločice statistike idu u jednu kolonu. */
private const val SINGLE_COLUMN_FONT_SCALE = 1.3f

/** Koliko redova svake liste je podrazumevano vidljivo; ostalo je na zahtev ("Prikaži sve"). */
private const val COLLAPSED_ROWS = 3
private const val COLLAPSED_WEEKS = 4

/**
 * Napredak (PRD F22): statistika treninga, grafici testova po protokolu, ulaz za Lakat, training max odvojeno, bol i tolerisano opterećenje, volumen i
 * gustina po porodici (početno / prilagođeno / urađeno), dodatne vežbe i nedelje po prioritetima. Samo čita
 * sačuvane zapise; nikad ne generiše plan.
 */
@Composable
internal fun NapredakScreen(
    dependencies: NapredakDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onOpenHistory: () -> Unit = {},
    onOpenElbow: () -> Unit = {},
    viewModel: NapredakViewModel =
        viewModel { NapredakViewModel { dependencies.reader.observe(dependencies.today()) } },
    elbowViewModel: NapredakElbowViewModel =
        viewModel {
            // Isti izvor kao nekadašnje dugme Lakat na Danas (D243): aktivan lakat i bez profila treninga.
            NapredakElbowViewModel {
                dependencies.session.todayReader
                    .read(dependencies.today())
                    .snapshot.elbowMode
            }
        },
) {
    val content by viewModel.content.collectAsStateWithLifecycle()
    val elbowMode by elbowViewModel.elbowMode.collectAsStateWithLifecycle()
    // Ponovo se čita pri svakom povratku na tab (npr. posle prijave problema).
    LaunchedEffect(elbowViewModel) { elbowViewModel.refresh() }
    var editing by remember { mutableStateOf<TrainingMaxSeries?>(null) }
    var revisionId by rememberSaveable { mutableStateOf<Long?>(null) }
    NapredakView(
        content = content,
        title = title,
        onRetry = viewModel::retry,
        onOpenHistory = onOpenHistory,
        onEditTrainingMax = { editing = it },
        elbowMode = elbowMode,
        onOpenElbow = onOpenElbow,
        modifier = modifier,
    )
    editing?.let { series ->
        TrainingMaxEditSheet(
            series = series,
            onDismiss = { editing = null },
            onPropose = { value ->
                val clock = dependencies.app.clock
                dependencies.session.trainingMaxRevisionRepository.proposeManual(
                    base = series.baseCode,
                    expectedValue = series.current.value,
                    value = value,
                    now = clock.now(),
                    today = clock.today(),
                )
            },
            onReady = { id ->
                editing = null
                revisionId = id
            },
        )
    }
    revisionId?.let { id ->
        val revision = remember(dependencies) { RevisionDependencies(dependencies.app, dependencies.session) }
        RevisionSheetHost(
            dependencies = revision,
            planVersionId = id,
            onDismiss = { revisionId = null },
        )
    }
}

@Composable
internal fun NapredakView(
    content: NapredakContent,
    title: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenHistory: () -> Unit = {},
    onEditTrainingMax: ((TrainingMaxSeries) -> Unit)? = null,
    elbowMode: Boolean = false,
    onOpenElbow: () -> Unit = {},
) {
    val snapshot = (content as? NapredakContent.Ready)?.snapshot?.takeUnless { it.isEmpty }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .testTag(NAPREDAK_SCREEN_TAG)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = TgTheme.spacing.gutter, vertical = TgTheme.spacing.md),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(title = title)
        when (content) {
            NapredakContent.Loading -> Muted(stringResource(R.string.napredak_loading))
            NapredakContent.Failed ->
                TgEmptyState(
                    title = stringResource(R.string.napredak_error_title),
                    description = stringResource(R.string.napredak_error_body),
                    action = {
                        TgButton(
                            text = stringResource(R.string.napredak_retry),
                            onClick = onRetry,
                            size = TgButtonSize.Large,
                        )
                    },
                )
            is NapredakContent.Ready ->
                if (content.snapshot.isEmpty) {
                    TgEmptyState(
                        title = stringResource(R.string.napredak_empty_title),
                        description = stringResource(R.string.napredak_empty_body),
                    )
                } else {
                    StatsSection(content.snapshot)
                    TestsSection(content.snapshot.tests)
                }
        }
        // Lakat i istorija ciklusa (T065) su dostupni i kad još nema podataka za statistiku.
        if (elbowMode) ElbowSection(onOpenElbow)
        TgButton(
            text = stringResource(R.string.napredak_history_open),
            onClick = onOpenHistory,
            variant = TgButtonVariant.Outline,
            modifier = Modifier.fillMaxWidth(),
        )
        if (snapshot != null) DetailSections(snapshot, onEditTrainingMax)
    }
}

@Composable
private fun ColumnScope.DetailSections(
    snapshot: ProgressSnapshot,
    onEditTrainingMax: ((TrainingMaxSeries) -> Unit)?,
) {
    TrainingMaxSection(snapshot.trainingMaxes, onEditTrainingMax)
    BodySection(snapshot.pain, snapshot.tolerated)
    VolumeSection(snapshot.volume)
    AccessorySection(snapshot.accessories)
    PrioritySection(snapshot.priorities)
    Muted(stringResource(R.string.napredak_intro))
}

// --- statistika i lakat ---

@Composable
private fun StatsSection(snapshot: ProgressSnapshot) {
    val stats = trainingStats(snapshot)
    val tiles: List<@Composable (Modifier) -> Unit> =
        listOf(
            { m ->
                val label = stringResource(R.string.napredak_stats_completed)
                TgStatTile(stats.completed.toString(), label, m, TgStatus.Done)
            },
            { m ->
                val label = stringResource(R.string.napredak_stats_partial)
                TgStatTile(stats.partial.toString(), label, m, TgStatus.Partial)
            },
            { m ->
                val label = stringResource(R.string.napredak_stats_skipped)
                TgStatTile(stats.skipped.toString(), label, m, TgStatus.Skipped)
            },
            { m ->
                val value =
                    stats.planPct?.let { stringResource(R.string.napredak_stats_pct, it) }
                        ?: stringResource(R.string.napredak_stats_pct_none)
                TgStatTile(value, stringResource(R.string.napredak_stats_plan), m)
            },
        )
    val columns = if (LocalDensity.current.fontScale > SINGLE_COLUMN_FONT_SCALE) 1 else 2
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.napredak_stats_title))
        tiles.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
                row.forEach { tile -> tile(Modifier.weight(1f)) }
            }
        }
        Muted(
            stringResource(
                if (stats.planPct == null) {
                    R.string.napredak_stats_note_none
                } else {
                    R.string.napredak_stats_note
                },
            ),
        )
    }
}

@Composable
private fun ElbowSection(onOpen: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.napredak_elbow_title))
        TgCard(tone = TgCardTone.Elevated) {
            Text(stringResource(R.string.napredak_elbow_on), style = MaterialTheme.typography.bodyMedium)
            TgButton(
                text = stringResource(R.string.napredak_elbow_open),
                onClick = onOpen,
                variant = TgButtonVariant.Outline,
                modifier = Modifier.fillMaxWidth().testTag(NAPREDAK_ELBOW_TAG),
            )
        }
    }
}

// --- zajedničke komponente ---

@Composable
private fun Muted(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
private fun Section(
    title: String,
    hint: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(title)
        TgCard {
            Muted(hint)
            content()
        }
    }
}

/** Lista sa najviše [collapsed] vidljivih redova; ostalo se otvara dugmetom (sažet prikaz je podrazumevan). */
@Composable
private fun <T> ExpandableList(
    items: List<T>,
    key: String,
    collapsed: Int = COLLAPSED_ROWS,
    separators: Boolean = true,
    row: @Composable (T) -> Unit,
) {
    var expanded by rememberSaveable(key) { mutableStateOf(false) }
    val visible = if (expanded || items.size <= collapsed) items else items.take(collapsed)
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        visible.forEachIndexed { index, item ->
            if (separators && index > 0) TgSeparator()
            row(item)
        }
        if (items.size > collapsed) {
            TgButton(
                text =
                    if (expanded) {
                        stringResource(R.string.napredak_show_less)
                    } else {
                        stringResource(R.string.napredak_show_all, items.size)
                    },
                onClick = { expanded = !expanded },
                variant = TgButtonVariant.Ghost,
            )
        }
    }
}

@Composable
private fun RowTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().semantics { heading() },
    )
}

@Composable
private fun trendLabel(trend: Trend): String =
    when (trend) {
        Trend.UP -> stringResource(R.string.napredak_trend_up)
        Trend.SAME -> stringResource(R.string.napredak_trend_same)
        Trend.DOWN -> stringResource(R.string.napredak_trend_down)
    }

private fun trendVariant(trend: Trend): TgBadgeVariant =
    if (trend == Trend.UP) TgBadgeVariant.Default else TgBadgeVariant.Secondary

// --- testovi ---

@Composable
private fun TestsSection(tests: List<TestSeries>) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgSectionTitle(stringResource(R.string.napredak_tests_title))
        Muted(stringResource(R.string.napredak_tests_hint))
        if (tests.isEmpty()) {
            TgCard { Muted(stringResource(R.string.napredak_tests_none)) }
        } else {
            ExpandableList(tests, "tests", separators = false) { TestSeriesCard(it) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestSeriesCard(series: TestSeries) {
    val description = "${NapredakText.protocol(series.method)} · ${NapredakText.conditions(series.conditions)}"
    TgCard(header = { TgCardHeader(title = NapredakText.testTitle(series), description = description) }) {
        val points = NapredakText.chartPoints(series)
        if (points.isNotEmpty()) {
            TgLineChart(
                points = points,
                a11ySummary = NapredakText.chartSummary(series),
                best = series.record?.toFloat(),
            )
        }
        TestSeriesDetails(series, showLastDate = points.isEmpty())
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TestSeriesDetails(
    series: TestSeries,
    showLastDate: Boolean,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        Text(NapredakText.values(series), style = MaterialTheme.typography.bodyMedium)
        // Uz grafik datume već nosi x osa.
        if (showLastDate) NapredakText.lastDate(series)?.let { Muted(it) }
        Text(
            text = NapredakText.record(series),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        ) {
            series.change?.let { TgBadge(trendLabel(it.trend), variant = trendVariant(it.trend)) }
            if (NapredakText.newReference(series)) {
                TgBadge(stringResource(R.string.napredak_badge_new_reference), variant = TgBadgeVariant.Outline)
            }
        }
        NapredakText.change(series)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        if (NapredakText.newReference(series)) Muted(stringResource(R.string.napredak_tests_new_reference))
        NapredakText.estimate(series)?.let {
            TgBadge(stringResource(R.string.napredak_badge_estimate), variant = TgBadgeVariant.Outline)
            Muted(it)
        }
        NapredakText.omitted(series.omitted)?.let { Muted(it) }
    }
}

// --- training max ---

@Composable
private fun TrainingMaxSection(
    maxes: List<TrainingMaxSeries>,
    onEdit: ((TrainingMaxSeries) -> Unit)?,
) {
    Section(stringResource(R.string.napredak_tm_title), stringResource(R.string.napredak_tm_hint)) {
        if (maxes.isEmpty()) {
            Muted(stringResource(R.string.napredak_tm_none))
        } else {
            ExpandableList(maxes, "tm") { series ->
                Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
                    RowTitle(NapredakText.trainingMaxTitle(series))
                    Text(NapredakText.trainingMaxCurrent(series), style = MaterialTheme.typography.bodyMedium)
                    NapredakText
                        .trainingMaxHistory(
                            series,
                        )?.let { Muted(stringResource(R.string.napredak_tm_history, it)) }
                    NapredakText.trainingMaxNotes(series).forEach { Muted(it) }
                    if (onEdit != null) {
                        TgButton(
                            text = stringResource(R.string.napredak_tm_edit, Labels.base(series.baseCode)),
                            onClick = { onEdit(series) },
                            variant = TgButtonVariant.Ghost,
                        )
                    }
                }
            }
        }
    }
}

// --- bol i tolerisano opterećenje ---

@Composable
private fun BodySection(
    pain: List<PainSeries>,
    tolerated: List<ToleratedSeries>,
) {
    Section(stringResource(R.string.napredak_body_title), stringResource(R.string.napredak_body_hint)) {
        if (pain.isEmpty()) {
            Muted(stringResource(R.string.napredak_pain_none))
        } else {
            pain.forEach { PainRow(it) }
        }
        TgSeparator()
        if (tolerated.isEmpty()) {
            Muted(stringResource(R.string.napredak_tolerated_none))
        } else {
            ExpandableList(tolerated, "tolerated") { ToleratedRow(it) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PainRow(series: PainSeries) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        RowTitle(NapredakText.painTitle(series))
        Text(NapredakText.painLatest(series), style = MaterialTheme.typography.bodyMedium)
        Muted(NapredakText.painWeeks(series))
        series.change?.let { change ->
            val variant = if (change.trend == Trend.UP) TgBadgeVariant.Warning else TgBadgeVariant.Secondary
            FlowRow { TgBadge(trendLabel(change.trend), variant = variant) }
        }
        NapredakText.painChange(series.change)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun ToleratedRow(series: ToleratedSeries) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        val name = NapredakText.exerciseName(series.exerciseCode)
        val variant = NapredakText.variant(series.variantCode)?.let { " ($it)" }.orEmpty()
        RowTitle(stringResource(R.string.napredak_tolerated_title, name + variant))
        series.points.takeLast(COLLAPSED_ROWS).forEach {
            Text(NapredakText.toleratedDose(it), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

// --- volumen i gustina ---

@Composable
private fun VolumeSection(cycles: List<CycleVolume>) {
    val withWeeks = cycles.filter { it.weeks.isNotEmpty() }
    Section(stringResource(R.string.napredak_volume_title), stringResource(R.string.napredak_volume_hint)) {
        if (withWeeks.isEmpty()) {
            Muted(stringResource(R.string.napredak_volume_none))
        } else {
            VolumeCycles(withWeeks)
        }
    }
}

@Composable
private fun VolumeCycles(cycles: List<CycleVolume>) {
    var selected by rememberSaveable { mutableStateOf(cycles.first().cycleId) }
    val cycle = cycles.firstOrNull { it.cycleId == selected } ?: cycles.first()
    val chosen = stringResource(R.string.napredak_volume_cycle_selected)
    if (cycles.size > 1) {
        cycles.forEach { option ->
            val isSelected = option.cycleId == cycle.cycleId
            TgButton(
                text = cycleLabel(option),
                onClick = { selected = option.cycleId },
                variant = if (isSelected) TgButtonVariant.Default else TgButtonVariant.Outline,
                modifier =
                    Modifier.fillMaxWidth().semantics {
                        if (isSelected) stateDescription = chosen
                    },
            )
        }
    } else {
        RowTitle(cycleLabel(cycle))
    }
    ExpandableList(cycle.weeks, "weeks:${cycle.cycleId}", COLLAPSED_WEEKS) { WeekCard(it) }
}

@Composable
private fun cycleLabel(cycle: CycleVolume): String =
    stringResource(R.string.napredak_volume_cycle, cycle.sequenceNo, Labels.goal(cycle.goal))

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WeekCard(week: WeekVolume) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        RowTitle(NapredakText.weekTitle(week))
        Muted(NapredakText.weekDates(week))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        ) {
            if (week.inProgress) {
                TgBadge(stringResource(R.string.napredak_week_in_progress), variant = TgBadgeVariant.Outline)
            }
            if (week.planChanged) {
                TgBadge(stringResource(R.string.napredak_week_changed), variant = TgBadgeVariant.Secondary)
            }
        }
        for (family in TRACKED_FAMILIES) {
            val baseline = week.baseline[family]
            val adjusted = week.adjusted[family]
            val actual = week.actual[family]
            if (baseline == null && adjusted == null && actual == null) continue
            Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
                Text(NapredakText.family(family), fontWeight = FontWeight.SemiBold)
                Text(stringResource(R.string.napredak_volume_baseline, NapredakText.dose(baseline)))
                Text(stringResource(R.string.napredak_volume_adjusted, NapredakText.dose(adjusted)))
                Text(stringResource(R.string.napredak_volume_actual, NapredakText.dose(actual)))
            }
        }
        NapredakText.weekProgress(week)?.let { Text(it, fontWeight = FontWeight.SemiBold) }
        NapredakText.planChange(week)?.let { Muted(it) }
        NapredakText.baselinePct(week)?.let { Muted(it) }
        Muted(NapredakText.sessions(week))
    }
}

// --- dodatne vežbe ---

@Composable
private fun AccessorySection(series: List<AccessorySeries>) {
    Section(stringResource(R.string.napredak_accessory_title), stringResource(R.string.napredak_accessory_hint)) {
        if (series.isEmpty()) {
            Muted(stringResource(R.string.napredak_accessory_none))
        } else {
            ExpandableList(series, "accessories") { AccessoryRow(it) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccessoryRow(series: AccessorySeries) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
        RowTitle(NapredakText.accessoryTitle(series))
        Text(NapredakText.accessoryLatest(series.points.last()), style = MaterialTheme.typography.bodyMedium)
        NapredakText.accessoryLoads(series)?.let { Muted(it) }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        ) {
            if (series.stagnant) {
                TgBadge(stringResource(R.string.napredak_badge_stagnation), variant = TgBadgeVariant.Outline)
            } else {
                series.change?.let { TgBadge(trendLabel(it.trend), variant = trendVariant(it.trend)) }
            }
        }
        Text(NapredakText.accessoryChange(series), style = MaterialTheme.typography.bodyMedium)
    }
}

// --- prioriteti ---

@Composable
private fun PrioritySection(priorities: List<PriorityWeeks>) {
    Section(stringResource(R.string.napredak_priority_title), stringResource(R.string.napredak_priority_hint)) {
        if (priorities.isEmpty()) {
            Muted(stringResource(R.string.napredak_priority_none))
        } else {
            priorities.forEachIndexed { index, priority ->
                if (index > 0) TgSeparator()
                Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs)) {
                    RowTitle(NapredakText.priorityTitle(priority))
                    Text(NapredakText.priorityLine(priority), style = MaterialTheme.typography.bodyMedium)
                    NapredakText.priorityTarget(priority)?.let { Muted(it) }
                }
            }
        }
    }
}
