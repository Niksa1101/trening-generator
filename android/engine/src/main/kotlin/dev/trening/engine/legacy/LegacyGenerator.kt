package dev.trening.engine.legacy

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.abshiit.AbsHiitContext
import dev.trening.engine.abshiit.expandAbsHiit
import dev.trening.engine.bases.ResolveOptions
import dev.trening.engine.bases.resolveMaxes
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.calendar.toDayNumber
import dev.trening.engine.calendar.weekdayOf
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.elbow.DayExpander
import dev.trening.engine.elbow.ElbowDayContext
import dev.trening.engine.elbow.ElbowModifierEnv
import dev.trening.engine.elbow.ElbowPolicy
import dev.trening.engine.elbow.ElbowPolicyFactory
import dev.trening.engine.elbow.ElbowPolicyInput
import dev.trening.engine.elbow.ElbowWeekContext
import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.elbow.defaultElbowPolicyFactory
import dev.trening.engine.elbow.projectedEnvironment
import dev.trening.engine.elbow.substituteUnmeasuredDips
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.DEFAULT_START_PHASES
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestInput
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.metaOf
import dev.trening.engine.schedule.MapWeekOptions
import dev.trening.engine.schedule.MappedDay
import dev.trening.engine.schedule.MappedWeek
import dev.trening.engine.schedule.composeModifiers
import dev.trening.engine.schedule.enforceMinEmom
import dev.trening.engine.schedule.mapWeek
import dev.trening.engine.schedule.slotModifiers
import dev.trening.engine.schedule.validateSchedule
import dev.trening.engine.templates.PlaceholderMeta
import dev.trening.engine.templates.Templates
import dev.trening.engine.templates.TestWeekKind
import dev.trening.engine.templates.absPlaceholder
import dev.trening.engine.templates.isPlaceholder
import dev.trening.engine.templates.withoutAZ
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

// Legacy generator ciklusa (TS 1.1.0 `generate.ts`, TECH 4.2-4.3, 4.5; PRD F3): korak po korak kao TS, pa je izlaz
// jednak golden/parity fixture-ima (`LegacyParityTest`). Cist: bez sata, slucajnosti i I/O-a; datum procene je ulaz.

private const val DAYS_IN_WEEK = 7

/** Jedna nedelja kalendara bez racunanja dana (TS `cycleCalendar`; za prikaz carobnjaka i `cycle.end_date`). */
@Serializable
data class CycleCalendarWeek(
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val startDate: String,
    val endDate: String,
)

/** Kalendar ciklusa bez racunanja dana: zavisi samo od cilja (ili sablona), pocetka i lakat rezima. */
fun cycleCalendar(
    goal: Goal,
    startDate: String,
    elbowMode: Boolean,
    template: TemplateId? = null,
): List<CycleCalendarWeek> {
    val id = template ?: Templates.forGoal(goal)
    return buildCalendar(startDate, Templates.getTemplate(id), Templates.getDeload(id), elbowMode).map {
        CycleCalendarWeek(
            weekIndex = it.weekIndex,
            weekKind = it.weekKind,
            templateWeek = it.templateWeek?.index,
            startDate = it.startDate,
            endDate = addDays(it.startDate, DAYS_IN_WEEK - 1),
        )
    }
}

/**
 * Ceo ciklus iz ulaza (TS `generateCycle`, Sistem 14; PRD F3): od prvog dana posle test nedelje do kraja retesta.
 * Deterministican: isti ulaz -> isti `inputsHash` i identicni dani. `policyFactory` nije deo ulaza za hes.
 */
fun generateCycle(
    input: CycleInput,
    policyFactory: ElbowPolicyFactory = defaultElbowPolicyFactory,
): GeneratedPlan {
    val template = resolveTemplate(input)
    val r = generateCore(input, emptyList(), policyFactory)
    return GeneratedPlan(
        engineVersion = ENGINE_VERSION,
        inputsHash = Canonical.legacyInputsHash("cycle", hashedInput(input, template)),
        days = r.days,
        endDate = r.endDate,
        trainingWeeks = r.trainingWeeks,
        weeks = r.weeks,
    )
}

/**
 * Preracun od `fromDate` (ukljucivo) uz potvrdjene promene faza (TS `recomputeFrom`, TECH 4.5, DB 5.2): isti ulaz +
 * istorija potvrdjenih faza, vraca samo dane `>= fromDate`. Kalendar i indeks nedelje sablona se nastavljaju
 * (ne resetuju), pa se ceo ciklus racuna, a izlaz se samo odseca.
 */
fun recomputeFrom(
    input: CycleInput,
    fromDate: LocalDate,
    history: List<PhaseHistoryEntry>,
    policyFactory: ElbowPolicyFactory = defaultElbowPolicyFactory,
): GeneratedPlan {
    val from = formatIsoDate(fromDate)
    for (h in history) toDayNumber(h.effectiveFrom)
    val template = resolveTemplate(input)
    val r = generateCore(input, history, policyFactory)
    val extra =
        mapOf(
            "fromDate" to JsonPrimitive(from),
            "history" to EngineJson.encodeToJsonElement(ListSerializer(PhaseHistoryEntry.serializer()), history),
        )
    return GeneratedPlan(
        engineVersion = ENGINE_VERSION,
        inputsHash = Canonical.legacyInputsHash("recompute", hashedInput(input, template), extra),
        days = r.days.filter { it.date >= from },
        endDate = r.endDate,
        trainingWeeks = r.trainingWeeks,
        weeks = r.weeks.filter { it.endDate >= from },
    )
}

// ---------------------------------------------------------------------------
// Pomocne
// ---------------------------------------------------------------------------

private fun resolveTemplate(input: CycleInput): TemplateId = input.template ?: Templates.forGoal(input.goal)

/** Ulaz za `inputsHash`: ulaz sa razresenim sablonom (`{ ...input, template }`). */
private fun hashedInput(
    input: CycleInput,
    template: TemplateId,
): JsonElement = EngineJson.encodeToJsonElement(CycleInput.serializer(), input.copy(template = template))

private fun assertCycleOrdinal(n: Int) {
    if (n < 1) throw EngineException("invalid_input", "cycleOrdinal mora biti ceo broj >= 1, dobijeno $n")
}

private class CoreResult(
    val days: List<GeneratedDay>,
    val weeks: List<GeneratedWeek>,
    val endDate: String,
    val trainingWeeks: Int,
)

private class CoreContext(
    val template: TemplateId,
    val maxes: MaxTable,
    val observedMaxes: MaxTable,
    val input: CycleInput,
    val settings: FixedItemSettings,
    val policy: ElbowPolicy,
    val substituteUnmeasuredDips: Boolean,
)

private fun generateCore(
    input: CycleInput,
    history: List<PhaseHistoryEntry>,
    policyFactory: ElbowPolicyFactory,
): CoreResult {
    val (core, calendar) = prepareCore(input, history, policyFactory)
    val days = mutableListOf<GeneratedDay>()
    val out = mutableListOf<GeneratedWeek>()
    for (cw in calendar) {
        if (cw.weekKind == WeekKind.TEST) continue // dani test nedelje: `generateTestWeek`
        val r = calendarWeekDays(core, cw)
        days += r.first
        out += r.second
    }
    return CoreResult(
        days = days,
        weeks = out,
        endDate = addDays(calendar.last().startDate, DAYS_IN_WEEK - 1),
        trainingWeeks = Templates.trainingWeeks.getValue(core.template),
    )
}

private fun prepareCore(
    input: CycleInput,
    history: List<PhaseHistoryEntry>,
    policyFactory: ElbowPolicyFactory,
    selection: LegacyWeekRequest? = null,
): Pair<CoreContext, List<CalendarWeek>> {
    assertCycleOrdinal(input.cycleOrdinal)
    val template = resolveTemplate(input)
    validateSchedule(input.schedule, input.elbowMode)
    // Korak 1: efektivni maxevi; nedostajuce obavezne baze su greska ulaza.
    val trainingMaxes = selection?.trainingMaxes.orEmpty()
    val tests =
        input.tests.map { test ->
            if (test.value == null &&
                test.code in trainingMaxes
            ) {
                test.copy(value = trainingMaxes.getValue(test.code))
            } else {
                test
            }
        }
    val knownCodes = tests.map { it.code }.toSet()
    val supplied = trainingMaxes.filterKeys { it !in knownCodes }.map { (code, value) -> TestInput(code, value) }
    val allowMissingDipsMax = selection?.allowMissingDipsMax == true
    val resolved =
        resolveMaxes(
            tests + supplied,
            ResolveOptions(template, input.elbowMode, input.previousMaxes, allowMissingDipsMax),
        )
    if (resolved.missing.isNotEmpty()) {
        throw EngineException("missing_max", "Nedostaju maxevi: ${resolved.missing.joinToString(", ") { it.code }}")
    }
    val trainingTemplate = Templates.getTemplate(template)
    val weeks = if (resolved.bezAZ) withoutAZ(trainingTemplate) else trainingTemplate
    val deloadWeeks = Templates.getDeload(template)
    val deload = if (resolved.bezAZ) withoutAZ(deloadWeeks) else deloadWeeks
    val originalCalendar = buildCalendar(input.startDate, weeks, deload, input.elbowMode)
    val calendar = if (selection == null) originalCalendar else alignCalendar(originalCalendar, selection)
    val maxes =
        resolved.values.mapValues { (code, max) ->
            trainingMaxes[code]?.let { max.copy(value = it) } ?: max
        }
    // Politika ima stanje (rast <= 15%): nova za svako generisanje, dani se racunaju hronoloski.
    val policy =
        policyFactory(
            ElbowPolicyInput(
                elbowMode = input.elbowMode,
                startPhases = input.startPhases,
                tolerated = input.tolerated,
                maxes = maxes,
                trainingStart = calendar[1].startDate,
                calendar = calendar.map { ProjectionWeek(it.startDate, it.weekKind) },
            ),
            history,
        )
    return CoreContext(
        template,
        maxes,
        resolved.values,
        input,
        input.settings ?: DEFAULT_FIXED_ITEMS,
        policy,
        substituteUnmeasuredDips = allowMissingDipsMax && resolved.noDipsMax,
    ) to
        calendar
}

internal data class LegacyWeekRequest(
    val index: Int,
    val start: String,
    val trainingMaxes: Map<TestCode, Int>,
    val phaseHistory: List<PhaseHistoryEntry>,
    val captureReference: Boolean,
    val elbowDeload: Boolean,
    val allowMissingDipsMax: Boolean,
)

internal data class LegacyWeekSlice(
    val days: List<GeneratedDay>,
    val week: GeneratedWeek,
    val referenceBlocks: Map<String, List<GeneratedBlock>>,
    val elbowEnvironments: Map<String, ElbowModifierEnv>,
)

/** Ista ekspanzija kao u legacy ciklusu; prethodni dani se rade samo zbog stanja lakat politike. */
internal fun generateLegacyWeek(
    input: CycleInput,
    request: LegacyWeekRequest,
    mapper: (TemplateWeek, MapWeekOptions) -> MappedWeek,
): LegacyWeekSlice {
    for (phase in request.phaseHistory) toDayNumber(phase.effectiveFrom)
    val (core, calendar) = prepareCore(input, request.phaseHistory, defaultElbowPolicyFactory, request)
    val target = calendar[request.index]
    if (input.elbowMode) {
        for (prior in calendar.subList(1, request.index)) trainingWeekDays(core, prior)
    }
    val reference = mutableMapOf<String, List<GeneratedBlock>>()
    val record =
        if (request.captureReference) {
            {
                date: String,
                blocks: List<GeneratedBlock>,
                ->
                reference[date] = blocks
            }
        } else {
            null
        }
    val (days, week) = calendarWeekDays(core, target, mapper, record, request.elbowDeload)
    val phases =
        buildMap {
            for (day in days) {
                val elbow = day.elbowPhase ?: continue
                val dips = day.dipsPhase ?: continue
                core.policy.projectedEnvironment(day.date, ElbowPhases(elbow, dips))?.let { put(day.date, it) }
            }
        }
    return LegacyWeekSlice(days, week, reference, phases)
}

private fun alignCalendar(
    original: List<CalendarWeek>,
    request: LegacyWeekRequest,
): List<CalendarWeek> {
    val target =
        original.getOrNull(request.index)
            ?: throw EngineException("invalid_input", "Nedelja je izvan kalendara ciklusa")
    val delay = toDayNumber(request.start) - toDayNumber(target.startDate)
    if (delay < 0) throw EngineException("invalid_input", "Pocetak nedelje je pre njenog mesta u kalendaru")
    if (delay == 0) return original
    return original.map { week ->
        if (week.weekIndex < target.weekIndex) week else week.copy(startDate = addDays(week.startDate, delay))
    }
}

private fun calendarWeekDays(
    core: CoreContext,
    week: CalendarWeek,
    mapper: ((TemplateWeek, MapWeekOptions) -> MappedWeek)? = null,
    recordReference: ((String, List<GeneratedBlock>) -> Unit)? = null,
    elbowDeload: Boolean = false,
): Pair<List<GeneratedDay>, GeneratedWeek> {
    if (week.weekKind != WeekKind.RETEST) return trainingWeekDays(core, week, mapper, recordReference, elbowDeload)
    val context = weekContext(core, week)
    val input = core.input
    val result =
        testWeekDays(
            TestWeekDaysOptions(
                kind = TestWeekKind.RETEST,
                weekIndex = week.weekIndex,
                startDate = week.startDate,
                goal = input.nextGoal ?: input.goal,
                elbowMode = input.elbowMode,
                schedule = input.schedule,
                maxes = core.observedMaxes,
                phasesFor = { phasesOf(core, context, it) },
            ),
        )
    return result.days to result.week
}

private fun weekContext(
    core: CoreContext,
    cw: CalendarWeek,
) = ElbowWeekContext(
    template = core.template,
    weekIndex = cw.weekIndex,
    weekKind = cw.weekKind,
    templateWeek = cw.templateWeek?.index,
    trainingOrdinal = cw.trainingOrdinal,
    weekStart = cw.startDate,
)

/** Faze dana: politika; u lakat rezimu bez odgovora politike -> pocetne (D32-engine). */
private fun phasesOf(
    core: CoreContext,
    wctx: ElbowWeekContext,
    date: String,
): ElbowPhases? = if (!core.input.elbowMode) null else core.policy.phasesFor(wctx, date) ?: DEFAULT_START_PHASES

/** Trening, lakat deload ili deload nedelja -> 7 dana (koraci 4-12). */
private fun trainingWeekDays(
    core: CoreContext,
    cw: CalendarWeek,
    mapper: ((TemplateWeek, MapWeekOptions) -> MappedWeek)? = null,
    recordReference: ((String, List<GeneratedBlock>) -> Unit)? = null,
    elbowDeload: Boolean = false,
): Pair<List<GeneratedDay>, GeneratedWeek> {
    val tw = checkNotNull(cw.templateWeek) { "Nedelja bez sablona" }
    val policyWeek = if (elbowDeload) cw.copy(weekKind = WeekKind.LAKAT_DELOAD) else cw
    val wctx = weekContext(core, policyWeek)
    val weekPhases = phasesOf(core, wctx, cw.startDate)
    val scheduleOptions = core.policy.scheduleOptions(wctx, weekPhases)
    val options =
        MapWeekOptions(
            weekStart = weekdayOf(cw.startDate),
            elbowSlot3EmomOnly = scheduleOptions.elbowSlot3EmomOnly == true,
        )
    val mapped = mapper?.invoke(tw, options) ?: mapWeek(tw, core.input.schedule, cw.weekIndex, options)
    val days =
        (0 until DAYS_IN_WEEK).map { i ->
            val date = addDays(cw.startDate, i)
            val weekday = weekdayOf(date)
            val md =
                mapped.days.firstOrNull { it.weekday == weekday }
                    ?: throw EngineException("invalid_schedule", "Nema dana ${weekday.code}")
            val phases = phasesOf(core, wctx, date)
            val tday = md.templateDay
            val role = md.role
            val slot = md.slot
            if (tday == null || role == null || slot == null) {
                GeneratedDay(
                    date = date,
                    weekIndex = cw.weekIndex,
                    weekKind = cw.weekKind,
                    templateWeek = tw.index,
                    templateDay = null,
                    dayType = DayType.ODMOR,
                    title = "Odmor",
                    elbowPhase = phases?.elbow,
                    dipsPhase = phases?.dips,
                    notes = md.notes,
                    blocks = emptyList(),
                )
            } else {
                trainingDay(DayInput(core, cw, tw, wctx, date, md, tday, role, slot, phases), recordReference)
            }
        }
    val week =
        GeneratedWeek(
            weekIndex = cw.weekIndex,
            weekKind = cw.weekKind,
            templateWeek = tw.index,
            startDate = cw.startDate,
            endDate = addDays(cw.startDate, DAYS_IN_WEEK - 1),
            omitted = mapped.omitted,
        )
    return days to week
}

private class DayInput(
    val core: CoreContext,
    val cw: CalendarWeek,
    val tw: TemplateWeek,
    val wctx: ElbowWeekContext,
    val date: String,
    val md: MappedDay,
    val mappedDay: TemplateDay,
    val role: DayRole,
    val slot: Int,
    val phases: ElbowPhases?,
)

private fun trainingDay(
    d: DayInput,
    recordReference: ((String, List<GeneratedBlock>) -> Unit)?,
): GeneratedDay {
    val core = d.core
    var tday = d.mappedDay
    if (core.template == TemplateId.BEAST && d.cw.weekKind != WeekKind.DELOAD && d.role == DayRole.UPPER) {
        tday = beastAbsBySlot(tday, d.slot, d.tw)
    }
    val dctx =
        d.phases?.let {
            ElbowDayContext(
                template = d.wctx.template,
                weekIndex = d.wctx.weekIndex,
                weekKind = d.wctx.weekKind,
                templateWeek = d.wctx.templateWeek,
                trainingOrdinal = d.wctx.trainingOrdinal,
                weekStart = d.wctx.weekStart,
                date = d.date,
                weekday = weekdayOf(d.date),
                role = d.role,
                slot = d.slot,
                templateDay = tday.day,
                phases = it,
            )
        }
    if (dctx != null) {
        tday = core.policy.transformDay(tday, dctx)
    } else if (core.substituteUnmeasuredDips) {
        tday = substituteUnmeasuredDips(tday, core.maxes)
    }
    val slotMods = slotModifiers(d.md.caps)
    val minEmom = maxOf(d.md.minEmomIntervalSec ?: 0, dctx?.let { core.policy.minEmomIntervalSec(it) } ?: 0)
    val specs = tday.blocks + fixedItems(d.md, core.settings)

    // Koraci 5-12 sa modifikatorima po bloku (plafon slota + lakat politika).
    fun expandSpecs(
        minInterval: Int,
        modsFor: (Int, BlockSpec) -> PartialModifiers,
    ): List<GeneratedBlock> =
        specs.mapIndexed { position, spec ->
            val ectx =
                ExpandContext(
                    template = core.template,
                    position = position,
                    modifiers = composeModifiers(slotMods, modsFor(position, spec)),
                )
            val block =
                if (isPlaceholder(spec)) {
                    expandAbsHiit(
                        spec,
                        core.maxes,
                        AbsHiitContext(d.cw.trainingOrdinal ?: 0, core.input.cycleOrdinal, d.phases?.elbow),
                        ectx,
                    )
                } else {
                    expandBlock(spec, core.maxes, ectx)
                }
            if (minInterval > 0) enforceMinEmom(block, minInterval) else block
        }
    if (recordReference != null) {
        recordReference(d.date, expandSpecs(d.md.minEmomIntervalSec ?: 0) { _, _ -> PartialModifiers.NONE })
    }
    val expand: DayExpander = { mods -> expandSpecs(minEmom, mods) }
    val blocks: List<GeneratedBlock> =
        dctx?.let { core.policy.expandDay(it, specs, expand) }
            ?: run {
                val dayMods = dctx?.let { core.policy.modifiers(it) } ?: PartialModifiers.NONE
                expand { _, _ -> dayMods }
            }
    return GeneratedDay(
        date = d.date,
        weekIndex = d.cw.weekIndex,
        weekKind = d.cw.weekKind,
        templateWeek = d.tw.index,
        templateDay = tday.day,
        dayType = if (d.role == DayRole.UPPER) DayType.UPPER else DayType.NOGE,
        title = tday.title,
        elbowPhase = d.phases?.elbow,
        dipsPhase = d.phases?.dips,
        notes = d.md.notes,
        blocks = blocks,
    )
}

/** Beast (PRD F8.2): ABS posle upper slota 1 i 2, bez obzira koji je dan mapiran. */
private fun beastAbsBySlot(
    day: TemplateDay,
    slot: Int,
    tw: TemplateWeek,
): TemplateDay {
    val has = day.blocks.any { it is BlockSpec.Abs && isPlaceholder(it) }
    if (slot <= 2) {
        if (has) return day
        val abs = absPlaceholder(0, PlaceholderMeta(template = "beast", templateWeek = tw.index))
        return day.copy(blocks = day.blocks + abs)
    }
    return if (has) day.copy(blocks = day.blocks.filterNot { it is BlockSpec.Abs && isPlaceholder(it) }) else day
}

/** PRD F3.5: rehab posle upper slota 1 i 2 (uvece), prehab uz dane nogu. */
private fun fixedItems(
    md: MappedDay,
    settings: FixedItemSettings,
): List<BlockSpec> {
    val slot = md.slot
    if (md.role == DayRole.UPPER && slot != null && slot <= 2 && settings.rehabEnabled) {
        return listOf(
            BlockSpec.Tekst(
                text = settings.rehabText,
                exercise = ExerciseCode.REHAB_PODLAKTICE,
                label = "Uveče",
                meta = metaOf("fixed" to JsonPrimitive("rehab"), "when" to JsonPrimitive("uvece")),
            ),
        )
    }
    if (md.role == DayRole.NOGE && settings.prehabEnabled) {
        return listOf(
            BlockSpec.Tekst(
                text = settings.prehabText,
                exercise = ExerciseCode.PREHAB_RAMENA,
                meta = metaOf("fixed" to JsonPrimitive("prehab")),
            ),
        )
    }
    return emptyList()
}
