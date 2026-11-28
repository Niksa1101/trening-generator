@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.week

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.legacy.CycleCalendarWeek
import dev.trening.engine.legacy.cycleCalendar
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.recovery.RecoveryPhase
import dev.trening.engine.recovery.defaultRecoveryLimits
import dev.trening.engine.recovery.mergeRecoveryPhases
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.templates.Templates
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.json.JsonObject
import java.time.LocalDate

// Baseline plan ciklusa (T078, PRD F3, F14.2, F18.1): svaka nedelja kalendara posle test nedelje kroz `buildWeek`
// (razvoj, lakat deload, prelaz, retest) i planirane prelazne faze, spojene kad se preklapaju (DB 5.7).

/** Ulaz baseline-a: legacy ulaz ciklusa i sve sto `buildWeek` dobija za svaku nedelju. */
@Serializable
data class CyclePlanInput(
    val cycle: CycleInput,
    /** Training max po bazi (F19.2), ukljucujuci izvedene baze. */
    val trainingMaxes: Map<TestCode, Int> = emptyMap(),
    val safety: SafetyConstraints? = null,
    val specialization: SpecializationInput? = null,
    val phaseHistory: List<PhaseHistoryEntry> = emptyList(),
    val equipment: List<EquipmentKind>? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val datedRestrictions: List<DatedRestriction> = emptyList(),
)

/** Planirana prelazna faza: [phase] je spojena (prezivela) faza, [sources] su izvorne faze pre spajanja. */
@Serializable
data class PlannedRecoveryPhase(
    val phase: RecoveryPhase,
    /** Izvorne faze; ona sa `id == phase.id` je prezivela, ostale su spojene u nju (`merged`). */
    val sources: List<RecoveryPhase>,
    /** Nedelje plana (`plan_week.week_index`) koje faza pokriva. */
    val weekIndexes: List<Int>,
    /** Lakat deload pauzira sablon na ovoj nedelji sablona i nastavlja istom (F7.10). */
    val pausedTemplateWeek: Int? = null,
)

/**
 * Baseline ciklusa: dani i nedelje od prve nedelje posle test nedelje do kraja retesta. `weekIndex` je indeks
 * kalendara (0 = test nedelja, kao `plan_week.week_index`), pa test nedelja nema dane (ekran testa cita bateriju).
 */
@Serializable
data class CyclePlan(
    val plan: GeneratedPlan,
    /** Uloga dana po ISO datumu (F15.1). */
    val dayRoles: Map<String, TrainingDayRole>,
    /** Izmene koraka 4-10 svih nedelja, redom (`seq` od 1). */
    val modifications: List<Modification>,
    val recoveryPhases: List<PlannedRecoveryPhase>,
    val trainingMaxBases: Set<TestCode>,
    val stamp: EngineStamp,
)

private const val WEEK_DAYS = 6L

/** Gradi baseline celog ciklusa; isti ulaz, konfiguracija i datum daju identican izlaz (F3.8). */
fun buildCyclePlan(
    input: CyclePlanInput,
    config: RuleConfig,
    on: LocalDate,
): CyclePlan {
    val cycle = input.cycle
    val template = cycle.template ?: Templates.forGoal(cycle.goal)
    val calendar = cycleCalendar(cycle.goal, cycle.startDate, cycle.elbowMode, template)
    val transition = calendar.filter { it.weekKind == WeekKind.DELOAD }.map { it.weekIndex }
    val taperWeeks = if (transition.size > 1) transition.drop(1).toSet() else emptySet()
    val phases = plannedPhases(calendar, taperWeeks, cycle.elbowMode, config)
    val mergedElbowWeeks =
        phases.filter { it.phase.elbowDeload && it.sources.size > 1 }.flatMap { it.weekIndexes }.toSet()

    val days = mutableListOf<GeneratedDay>()
    val weeks = mutableListOf<GeneratedWeek>()
    val roles = linkedMapOf<String, TrainingDayRole>()
    val modifications = mutableListOf<Modification>()
    val bases = sortedSetOf<TestCode>()
    for (week in calendar.drop(1)) {
        val built =
            buildWeek(
                WeekInput(
                    cycle = cycle,
                    weekIndex = week.weekIndex + 1,
                    weekStart = LocalDate.parse(week.startDate),
                    trainingMaxes = input.trainingMaxes,
                    safety = input.safety,
                    specialization = input.specialization,
                    phaseHistory = input.phaseHistory,
                    elbowDeload = week.weekIndex in mergedElbowWeeks,
                    equipment = input.equipment,
                    datedRestrictions = input.datedRestrictions,
                ),
                config,
                on,
            )
        val kind = if (week.weekIndex in taperWeeks) WeekKind.TAPER else built.weekKind
        for (day in built.days) {
            days += day.toGenerated(week.weekIndex, kind)
            day.role?.let { roles[day.date.toString()] = it }
        }
        weeks +=
            GeneratedWeek(week.weekIndex, kind, built.templateWeek, week.startDate, week.endDate, built.omitted)
        val offset = modifications.size
        modifications +=
            built.modifications.sortedBy { it.seq }.mapIndexed { index, change ->
                change.copy(
                    seq = offset + index + 1,
                    target = change.target.copy(weekIndex = change.target.weekIndex?.let { week.weekIndex }),
                )
            }
        bases += built.trainingMaxBases
    }
    val stamp = EngineStamps.create(CyclePlanInput.serializer(), input, config, on)
    val plan =
        GeneratedPlan(
            engineVersion = ENGINE_VERSION,
            inputsHash = stamp.inputsHash,
            days = days,
            endDate = calendar.last().endDate,
            trainingWeeks = Templates.trainingWeeks.getValue(template),
            weeks = weeks,
        )
    return CyclePlan(
        plan = plan,
        dayRoles = roles,
        modifications = modifications,
        recoveryPhases = phases,
        trainingMaxBases = bases,
        stamp = stamp,
    )
}

/** SHA-256 kanonskog JSON-a celog izlaza (`plan_version.output_hash`, AT26). */
fun CyclePlan.outputHash(): String = Canonical.inputsHash(EngineJson.encodeToJsonElement(CyclePlan.serializer(), this))

/** Sirov ulaz za `plan_version.inputs_json`: tacno ovojnica ciji je hes `inputsHash` (TECH 4.9). */
fun cyclePlanInputsJson(
    input: CyclePlanInput,
    config: RuleConfig,
    on: LocalDate,
): String {
    val preimage: JsonObject =
        EngineStamps.inputsPreimage(
            EngineJson.encodeToJsonElement(CyclePlanInput.serializer(), input),
            config.id,
            EngineStamps.overridesOf(config),
            on,
        )
    return EngineJson.encodeToString(JsonObject.serializer(), preimage)
}

/**
 * Faze iz kalendara: lakat deload (F7.10), planirani deload i taper (F18.1). U lakat rezimu tacka provere posle
 * poslednje razvojne nedelje pada na zavrsni deload i spaja se sa njim (DB 5.7, PRD D6), ne duplira se.
 */
private fun plannedPhases(
    calendar: List<CycleCalendarWeek>,
    taperWeeks: Set<Int>,
    elbowMode: Boolean,
    config: RuleConfig,
): List<PlannedRecoveryPhase> {
    val phases = mutableListOf<RecoveryPhase>()

    fun add(
        week: CycleCalendarWeek,
        type: RecoveryPhaseType,
        name: String,
        elbowDeload: Boolean = false,
    ) {
        phases +=
            RecoveryPhase(
                id = "baseline:w${week.weekIndex}:$name",
                type = type,
                start = LocalDate.parse(week.startDate),
                end = LocalDate.parse(week.startDate).plusDays(WEEK_DAYS),
                limits = defaultRecoveryLimits(type, config),
                elbowDeload = elbowDeload,
            )
    }
    val development = calendar.count { it.weekKind == WeekKind.TRENING }
    val every = config.elbow.deloadAfterDevelopmentWeeks
    for (week in calendar) {
        when {
            week.weekKind == WeekKind.LAKAT_DELOAD ->
                add(week, RecoveryPhaseType.INJURY_DELOAD, "elbow_deload", elbowDeload = true)
            week.weekKind == WeekKind.DELOAD && week.weekIndex in taperWeeks ->
                add(week, RecoveryPhaseType.TAPER, "taper")
            week.weekKind == WeekKind.DELOAD -> {
                add(week, RecoveryPhaseType.PLANNED_DELOAD, "planned_deload")
                if (elbowMode && every > 0 && development > 0 && development % every == 0) {
                    add(week, RecoveryPhaseType.INJURY_DELOAD, "elbow_checkpoint", elbowDeload = true)
                }
            }
        }
    }
    return mergeRecoveryPhases(phases).map { merged ->
        val ids = setOf(merged.id) + merged.mergedIds
        val covered =
            calendar.filter {
                val start = LocalDate.parse(it.startDate)
                !start.isAfter(merged.end) && !start.plusDays(WEEK_DAYS).isBefore(merged.start)
            }
        PlannedRecoveryPhase(
            phase = merged,
            sources = phases.filter { it.id in ids }.sortedBy { if (it.id == merged.id) "" else it.id },
            weekIndexes = covered.map { it.weekIndex },
            pausedTemplateWeek = covered.firstOrNull { it.weekKind == WeekKind.LAKAT_DELOAD }?.templateWeek,
        )
    }
}

private fun DraftDay.toGenerated(
    calendarIndex: Int,
    kind: WeekKind,
): GeneratedDay =
    GeneratedDay(
        date = date.toString(),
        weekIndex = calendarIndex,
        weekKind = kind,
        templateWeek = templateWeek,
        templateDay = templateDay,
        dayType = dayType,
        title = title.orEmpty(),
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        notes = notes,
        blocks = blocks,
    )
