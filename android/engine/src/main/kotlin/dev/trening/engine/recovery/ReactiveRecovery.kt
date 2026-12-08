@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.recovery

import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.injuryConstraints
import dev.trening.engine.injury.relativeToStoredPhases
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate
import java.time.temporal.ChronoUnit

// Reaktivni deload ili pauza kao revizija plana (PRD F18.1, F16.3; T076). Čisto: polazi od sačuvanog važećeg plana,
// ne generiše ciklus iznova. Šablon se pauzira: ubacuje se jedna nedelja deloada (ili pauze), pa, ako postoji
// stvarno tolerisana nedelja, njeno ponavljanje (postepen povratak, bez automatskog vraćanja velikog volumena), a
// sve ostalo se pomera za ceo broj nedelja. Propušteni blokovi se ne preskaču i ne nadoknađuju.

/**
 * Ulaz: [days] i [weeks] su važeći plan ciklusa (cele nedelje, i one pre [from]); [from] je `effective_from`
 * revizije (DB 5.4); [executed] su stvarno izvedene nedelje (T040); [phaseId] je stabilan ID faze.
 */
@Serializable
data class ReactiveRecoveryInput(
    val from: LocalDate,
    val weeks: List<GeneratedWeek>,
    val days: List<GeneratedDay>,
    val executed: List<ExecutedWeek>,
    val planEndDate: String,
    val phaseId: String,
)

/** Zašto predlog nije moguć ili nije potreban. */
enum class ReactiveSkip {
    /** Nema nedelje koja počinje od `effective_from`. */
    NO_FUTURE_WEEK,

    /** Sledeća nedelja već nije razvojna (deload, taper, test, pauza): oporavak je već u planu. */
    ALREADY_RECOVERING,

    /** Aktivan sigurnosni stop ili doza koja se ne može bezbedno izračunati: to vodi sigurnosni tok (F17). */
    NOT_SAFE,
}

sealed interface ReactiveRecoveryOutcome {
    data class NotApplicable(
        val reason: ReactiveSkip,
    ) : ReactiveRecoveryOutcome

    data class Proposal(
        val plan: ReactiveRecoveryPlan,
    ) : ReactiveRecoveryOutcome
}

/** Revidiran plan od `effective_from` i činjenice za `recovery_phase` (DB 3.8). */
data class ReactiveRecoveryPlan(
    /** `REACTIVE_DELOAD` kad postoji tolerisana nedelja kao oslonac, inače `PAUSE`. */
    val type: RecoveryPhaseType,
    val phase: RecoveryPhase,
    /** Indeks nedelje deloada (ili pauze) u revidiranom planu. */
    val recoveryWeekIndex: Int,
    /** Dani od `effective_from` u novom planu (nepromenjen ostatak tekuće nedelje, deload, povratak, pomereni dani). */
    val days: List<GeneratedDay>,
    val weeks: List<GeneratedWeek>,
    val endDate: String,
    /** Za koliko dana se pomera sve posle deloada (7 ili 14). */
    val shiftDays: Int,
    /** Nedelja šablona na kojoj se šablon pauzira (`recovery_phase.paused_template_week`). */
    val pausedTemplateWeek: Int,
    /** Nedelja šablona od koje se nastavlja (`recovery_phase.resume_template_week`). */
    val resumeTemplateWeek: Int,
    /** Posle deloada se ponavlja prethodna tolerisana nedelja (F18.1), inače se nastavlja sa sledećom. */
    val repeatsToleratedWeek: Boolean,
    val modifications: List<Modification>,
    /** Izvorni datum po datumu novog dana; `null` za dan pauze. Služi da se prenesu uloge dana. */
    val originByDate: Map<String, String?>,
    /** Uloge koje engine menja (dan bez treninga posle skraćenja je odmor). */
    val roleOverrides: Map<String, TrainingDayRole>,
    val stamp: EngineStamp,
)

private const val WEEK_DAYS = 7

/**
 * Gradi reaktivni deload (ili pauzu kad nema tolerisane nedelje kao oslonca) od prve nedelje koja počinje na ili
 * posle `input.from`. Ostatak tekuće nedelje ostaje kakav jeste.
 */
fun buildReactiveRecovery(
    input: ReactiveRecoveryInput,
    config: RuleConfig,
    on: LocalDate,
): ReactiveRecoveryOutcome {
    val weeks = input.weeks.sortedBy { it.weekIndex }
    val anchor =
        weeks.firstOrNull { LocalDate.parse(it.startDate) >= input.from }
            ?: return ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.NO_FUTURE_WEEK)
    val template = anchor.templateWeek
    val byWeek = input.days.groupBy { it.weekIndex }
    val anchorDays = byWeek[anchor.weekIndex].orEmpty().sortedBy { it.date }
    if (anchor.weekKind != WeekKind.TRENING || template == null || anchorDays.isEmpty()) {
        return ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.ALREADY_RECOVERING)
    }
    val safety = safetyOf(anchorDays, on)
    if (safety.hardStop) return ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.NOT_SAFE)

    val anchorStart = LocalDate.parse(anchor.startDate)
    val anchorEnd = LocalDate.parse(anchor.endDate)
    val draft =
        WeekDraft(
            weekIndex = anchor.weekIndex,
            weekKind = WeekKind.REAKTIVNI_DELOAD,
            days = anchorDays.map { it.toDraft(WeekKind.REAKTIVNI_DELOAD) },
        )
    val shape =
        shapeRecoveryWeek(
            draft,
            listOf(RecoveryPhase(input.phaseId, RecoveryPhaseType.REACTIVE_DELOAD, anchorStart, anchorEnd)),
            input.executed,
            safety,
            config,
        )
    val pause = shape.week == null
    if (pause && shape.disposition != RecoveryDisposition.NEEDS_TOLERATED_WEEK) {
        return ReactiveRecoveryOutcome.NotApplicable(ReactiveSkip.NOT_SAFE)
    }
    val tolerated = if (pause) null else toleratedWeek(input.executed, anchor.weekIndex)
    val repeated =
        tolerated
            ?.let { week -> weeks.firstOrNull { it.weekIndex == week.actual.weekIndex } }
            ?.takeIf { it.weekKind == WeekKind.TRENING && it.templateWeek != null }

    val type = if (pause) RecoveryPhaseType.PAUSE else RecoveryPhaseType.REACTIVE_DELOAD
    val kind = if (pause) WeekKind.PAUZA else WeekKind.REAKTIVNI_DELOAD
    val builder = PlanBuilder(input, anchor, config)
    val recovery = if (pause) builder.pauseDays(anchorDays) else builder.deloadDays(shape, safety)
    val added = if (repeated != null) 2 else 1
    val shiftDays = added * WEEK_DAYS
    val kept = builder.kept(weeks)
    val origins = mutableMapOf<String, String?>()
    kept.days.forEach { origins[it.date] = it.date }
    origins += recovery.origins
    val resume = repeated?.let { builder.resumeDays(it, byWeek[it.weekIndex].orEmpty(), anchorDays, on, origins) }
    val shifted = builder.shifted(weeks, byWeek, added, shiftDays, origins)

    val cursor = TemplateCursor(template, repeated?.templateWeek, developmentWeeksBefore(weeks, anchor))
    val paused = advanceTemplate(cursor, kind, tolerated = false)
    val resumed =
        resumeTemplate(paused, if (repeated != null) ResumeChoice.REPEAT_TOLERATED else ResumeChoice.MODIFIED_NEXT)
    val recoveryWeek = anchor.copy(weekKind = kind, templateWeek = null, omitted = emptyList())
    val plan =
        ReactiveRecoveryPlan(
            type = type,
            phase = RecoveryPhase(input.phaseId, type, anchorStart, anchorEnd, shape.phase?.limits ?: RecoveryLimits()),
            recoveryWeekIndex = anchor.weekIndex,
            days = (kept.days + recovery.days + resume?.days.orEmpty() + shifted.days).sortedBy { it.date },
            weeks = (kept.weeks + recoveryWeek + listOfNotNull(resume?.week) + shifted.weeks).sortedBy { it.weekIndex },
            endDate = LocalDate.parse(input.planEndDate).plusDays(shiftDays.toLong()).toString(),
            shiftDays = shiftDays,
            pausedTemplateWeek = paused.nextTemplateWeek,
            resumeTemplateWeek = resumed.nextTemplateWeek,
            repeatsToleratedWeek = repeated != null,
            modifications =
                (recovery.modifications + resume?.modifications.orEmpty()).mapIndexed { index, change ->
                    change.copy(seq = index + 1)
                },
            originByDate = origins.toSortedMap(),
            roleOverrides = recovery.roles + resume?.roles.orEmpty(),
            stamp = EngineStamps.create(ReactiveRecoveryInput.serializer(), input, config, on),
        )
    return ReactiveRecoveryOutcome.Proposal(plan)
}

private fun toleratedWeek(
    executed: List<ExecutedWeek>,
    before: Int,
): ExecutedWeek? =
    executed
        .filter { it.actual.weekIndex < before && it.completed && it.tolerated && it.representative }
        .maxByOrNull { it.actual.weekIndex }

private fun developmentWeeksBefore(
    weeks: List<GeneratedWeek>,
    anchor: GeneratedWeek,
): Int = weeks.count { it.weekIndex < anchor.weekIndex && it.weekKind == WeekKind.TRENING }

/** Faze dana su iste cele nedelje; ograničenja tkiva se računaju kao u `evaluateReadiness`. */
private fun safetyOf(
    days: List<GeneratedDay>,
    on: LocalDate,
): SafetyConstraints {
    val elbow = days.firstNotNullOfOrNull { it.elbowPhase }
    val dips = days.firstNotNullOfOrNull { it.dipsPhase }
    if (elbow == null && dips == null) return SafetyConstraints()
    return injuryConstraints(InjuryInput(BodyRegion.ELBOW), elbow, dips, emptyList(), on)
}

private fun GeneratedDay.toDraft(kind: WeekKind): DraftDay =
    DraftDay(
        date = LocalDate.parse(date),
        weekIndex = weekIndex,
        weekKind = kind,
        dayType = dayType,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        blocks = blocks,
        title = title,
        notes = notes,
    )

private fun DraftDay.toGenerated(): GeneratedDay =
    GeneratedDay(
        date = date.toString(),
        weekIndex = weekIndex,
        weekKind = weekKind,
        templateWeek = templateWeek,
        templateDay = templateDay,
        dayType = dayType,
        title = title.orEmpty(),
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        notes = notes,
        blocks = blocks,
    )

/** Dani ubačene nedelje deloada ili pauze i izmene koje su ih napravile. */
private class Inserted(
    val days: List<GeneratedDay>,
    val modifications: List<Modification>,
    val origins: Map<String, String?>,
    val roles: Map<String, TrainingDayRole>,
)

private class Resumed(
    val days: List<GeneratedDay>,
    val week: GeneratedWeek,
    val modifications: List<Modification>,
    val roles: Map<String, TrainingDayRole>,
)

private class Shifted(
    val days: List<GeneratedDay>,
    val weeks: List<GeneratedWeek>,
)

private class Kept(
    val days: List<GeneratedDay>,
    val weeks: List<GeneratedWeek>,
)

private class PlanBuilder(
    private val input: ReactiveRecoveryInput,
    private val anchor: GeneratedWeek,
    private val config: RuleConfig,
) {
    /** Deload ostaje na mestu sidrene nedelje: ista nedelja kalendara, isti datumi. */
    fun deloadDays(
        shape: RecoveryOutcome,
        safety: SafetyConstraints,
    ): Inserted {
        val week = checkNotNull(shape.week)
        // Sidreni dani već sadrže faktore svojih faza; deload je smanjenje iz `shapeRecoveryWeek` (D232).
        val draft = PlanDraft(week.days, week.modifications)
        val validated =
            validatePlan(draft, config, draft) { safety.relativeToStoredPhases(it.elbowPhase, it.dipsPhase) }
        val roles = mutableMapOf<String, TrainingDayRole>()
        val generated =
            validated.draft.days.map { day ->
                day.copy(templateWeek = null).restIfEmpty(roles).toGenerated()
            }
        return Inserted(generated, validated.draft.modifications, generated.associate { it.date to it.date }, roles)
    }

    fun pauseDays(anchorDays: List<GeneratedDay>): Inserted {
        val days =
            anchorDays.map {
                it.copy(
                    weekKind = WeekKind.PAUZA,
                    dayType = DayType.ODMOR,
                    title = REST_TITLE,
                    templateWeek = null,
                    templateDay = null,
                    blocks = emptyList(),
                )
            }
        val entry =
            Modification(
                seq = 1,
                stage = PipelineStage.RECOVERY,
                reason = ReasonCode.PAUSE_ENTRY,
                source = RuleRef(config.id, "recovery.reactivePause"),
                target = ItemRef(weekIndex = anchor.weekIndex),
                scope = Scope.WEEK,
                requiresConfirmation = false,
                action = AdjustmentAction.SKIP_SESSION,
                args = mapOf("disposition" to RecoveryDisposition.NEEDS_TOLERATED_WEEK.name),
            )
        return Inserted(
            days = days,
            modifications = listOf(entry),
            origins = days.associate { it.date to null },
            roles = days.associate { it.date to TrainingDayRole.REST },
        )
    }

    /** Ponavljanje tolerisane nedelje odmah posle deloada, uz važeće bezbednosne plafone. */
    fun resumeDays(
        source: GeneratedWeek,
        sourceDays: List<GeneratedDay>,
        anchorDays: List<GeneratedDay>,
        on: LocalDate,
        origins: MutableMap<String, String?>,
    ): Resumed {
        val elbow = anchorDays.firstNotNullOfOrNull { it.elbowPhase }
        val dips = anchorDays.firstNotNullOfOrNull { it.dipsPhase }
        val anchorStart = LocalDate.parse(anchor.startDate)
        val offset =
            ChronoUnit.DAYS.between(LocalDate.parse(source.startDate), anchorStart.plusDays(WEEK_DAYS.toLong()))
        val index = anchor.weekIndex + 1
        val originals = mutableMapOf<LocalDate, GeneratedDay>()
        val days =
            sourceDays.sortedBy { it.date }.map { day ->
                val date = LocalDate.parse(day.date).plusDays(offset).toString()
                origins[date] = day.date
                originals[LocalDate.parse(date)] = day
                day.copy(
                    date = date,
                    weekIndex = index,
                    elbowPhase = listOfNotNull(day.elbowPhase, elbow).minOrNull(),
                    dipsPhase = listOfNotNull(day.dipsPhase, dips).minOrNull(),
                )
            }
        val week =
            source.copy(
                weekIndex = index,
                startDate = LocalDate.parse(source.startDate).plusDays(offset).toString(),
                endDate = LocalDate.parse(source.endDate).plusDays(offset).toString(),
            )
        val safety = safetyOf(days, on)
        if (safety == SafetyConstraints()) return Resumed(days, week, emptyList(), emptyMap())

        // Doza ponovljene nedelje nosi faktore faze u kojoj je napravljena, a ne one iz sidrene.
        val draft = PlanDraft(days.map { it.toDraft(WeekKind.TRENING) })
        val validated =
            validatePlan(draft, config, draft) { day ->
                val original = originals.getValue(day.date)
                safety.relativeToStoredPhases(original.elbowPhase, original.dipsPhase)
            }
        val roles = mutableMapOf<String, TrainingDayRole>()
        val checkedDays = validated.draft.days.map { it.restIfEmpty(roles).toGenerated() }
        return Resumed(checkedDays, week, validated.modifications, roles)
    }

    private fun DraftDay.restIfEmpty(roles: MutableMap<String, TrainingDayRole>): DraftDay {
        if (blocks.isNotEmpty() || dayType == DayType.ODMOR) return this
        roles[date.toString()] = TrainingDayRole.REST
        return copy(
            dayType = DayType.ODMOR,
            role = TrainingDayRole.REST,
            title = REST_TITLE,
            templateDay = null,
            templateWeek = null,
        )
    }

    /** Sve od sidrene nedelje pomera za ceo broj nedelja; sadržaj se ne menja. */
    fun shifted(
        weeks: List<GeneratedWeek>,
        byWeek: Map<Int, List<GeneratedDay>>,
        addedWeeks: Int,
        shiftDays: Int,
        origins: MutableMap<String, String?>,
    ): Shifted {
        val moved = weeks.filter { it.weekIndex >= anchor.weekIndex }
        val days =
            moved.flatMap { week ->
                byWeek[week.weekIndex].orEmpty().sortedBy { it.date }.map { day ->
                    val date = LocalDate.parse(day.date).plusDays(shiftDays.toLong()).toString()
                    origins[date] = day.date
                    day.copy(date = date, weekIndex = day.weekIndex + addedWeeks)
                }
            }
        val rows =
            moved.map { week ->
                week.copy(
                    weekIndex = week.weekIndex + addedWeeks,
                    startDate = LocalDate.parse(week.startDate).plusDays(shiftDays.toLong()).toString(),
                    endDate = LocalDate.parse(week.endDate).plusDays(shiftDays.toLong()).toString(),
                )
            }
        return Shifted(days, rows)
    }

    /** Ostatak tekuće nedelje (dani od `effective_from` pre sidrene nedelje) ostaje nepromenjen. */
    fun kept(weeks: List<GeneratedWeek>): Kept {
        val keptDays = input.days.filter { it.weekIndex < anchor.weekIndex && LocalDate.parse(it.date) >= input.from }
        val indexes = keptDays.map { it.weekIndex }.toSet()
        return Kept(keptDays, weeks.filter { it.weekIndex in indexes })
    }

    private companion object {
        const val REST_TITLE = "Odmor"
    }
}
