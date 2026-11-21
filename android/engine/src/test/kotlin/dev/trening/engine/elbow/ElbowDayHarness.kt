package dev.trening.engine.elbow

import dev.trening.engine.abshiit.AbsHiitContext
import dev.trening.engine.abshiit.expandAbsHiit
import dev.trening.engine.bases.ResolveOptions
import dev.trening.engine.bases.resolveMaxes
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.weekdayOf
import dev.trening.engine.legacy.CalendarWeek
import dev.trening.engine.legacy.buildCalendar
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.DEFAULT_START_PHASES
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.metaOf
import dev.trening.engine.schedule.MapWeekOptions
import dev.trening.engine.schedule.MappedDay
import dev.trening.engine.schedule.composeModifiers
import dev.trening.engine.schedule.enforceMinEmom
import dev.trening.engine.schedule.mapWeek
import dev.trening.engine.schedule.slotModifiers
import dev.trening.engine.schedule.validateSchedule
import dev.trening.engine.templates.PlaceholderMeta
import dev.trening.engine.templates.Templates
import dev.trening.engine.templates.absPlaceholder
import dev.trening.engine.templates.isPlaceholder
import dev.trening.engine.templates.withoutAZ
import kotlinx.serialization.json.JsonPrimitive

/**
 * Test-only skelet legacy generatora (TS `generate.ts`, `trainingWeekDays`) za trening, lakat deload i deload nedelje.
 * Sluzi da se lakat politika (`ElbowPolicy`) proveri na pravim sablonima i uporedi sa TS golden ciklusima dok
 * `generateCycle` (T068) ne postoji. Ne radi test/retest nedelje ni validaciju ulaza vise od rasporeda.
 */
internal object ElbowDayHarness {
    fun trainingDays(
        input: CycleInput,
        policyFactory: ElbowPolicyFactory = ::elbowPolicyFactory,
    ): List<GeneratedDay> {
        val template = input.template ?: Templates.forGoal(input.goal)
        validateSchedule(input.schedule, input.elbowMode)
        val resolved =
            resolveMaxes(input.tests, ResolveOptions(template, input.elbowMode, input.previousMaxes))
        check(resolved.missing.isEmpty()) { "Nedostaju maxevi: ${resolved.missing}" }
        val weeks = Templates.getTemplate(template).let { if (resolved.bezAZ) withoutAZ(it) else it }
        val deload = Templates.getDeload(template).let { if (resolved.bezAZ) withoutAZ(it) else it }
        val calendar = buildCalendar(input.startDate, weeks, deload, input.elbowMode)
        val policy =
            policyFactory(
                ElbowPolicyInput(
                    elbowMode = input.elbowMode,
                    startPhases = input.startPhases,
                    tolerated = input.tolerated,
                    maxes = resolved.values,
                    trainingStart = addDays(input.startDate, 7),
                    calendar = calendar.map { ProjectionWeek(it.startDate, it.weekKind) },
                ),
                emptyList(),
            )
        val core =
            Core(
                template = template,
                maxes = resolved.values,
                input = input,
                settings = input.settings ?: DEFAULT_FIXED_ITEMS,
                policy = policy,
            )
        return calendar
            .filter { it.weekKind != WeekKind.TEST && it.weekKind != WeekKind.RETEST }
            .flatMap { core.week(it) }
    }

    private class Core(
        val template: TemplateId,
        val maxes: MaxTable,
        val input: CycleInput,
        val settings: FixedItemSettings,
        val policy: ElbowPolicy,
    ) {
        private fun weekContext(cw: CalendarWeek) =
            ElbowWeekContext(
                template = template,
                weekIndex = cw.weekIndex,
                weekKind = cw.weekKind,
                templateWeek = cw.templateWeek?.index,
                trainingOrdinal = cw.trainingOrdinal,
                weekStart = cw.startDate,
            )

        private fun phasesOf(
            wctx: ElbowWeekContext,
            date: String,
        ): ElbowPhases? = if (!input.elbowMode) null else policy.phasesFor(wctx, date) ?: DEFAULT_START_PHASES

        fun week(cw: CalendarWeek): List<GeneratedDay> {
            val tw: TemplateWeek = checkNotNull(cw.templateWeek)
            val wctx = weekContext(cw)
            val weekPhases = phasesOf(wctx, cw.startDate)
            val scheduleOptions = policy.scheduleOptions(wctx, weekPhases)
            val mapped =
                mapWeek(
                    tw,
                    input.schedule,
                    cw.weekIndex,
                    MapWeekOptions(
                        weekStart = weekdayOf(cw.startDate),
                        elbowSlot3EmomOnly = scheduleOptions.elbowSlot3EmomOnly == true,
                    ),
                )
            return (0 until 7).map { i ->
                val date = addDays(cw.startDate, i)
                val weekday = weekdayOf(date)
                val md = mapped.days.first { it.weekday == weekday }
                val phases = phasesOf(wctx, date)
                val tday = md.templateDay
                val role = md.role
                val slot = md.slot
                if (tday == null || role == null || slot == null) {
                    return@map GeneratedDay(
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
                }
                day(cw, tw, wctx, date, md, tday, role, slot, phases)
            }
        }

        @Suppress("LongParameterList")
        private fun day(
            cw: CalendarWeek,
            tw: TemplateWeek,
            wctx: ElbowWeekContext,
            date: String,
            md: MappedDay,
            mappedDay: TemplateDay,
            role: DayRole,
            slot: Int,
            phases: ElbowPhases?,
        ): GeneratedDay {
            var tday = mappedDay
            if (template == TemplateId.BEAST && cw.weekKind != WeekKind.DELOAD && role == DayRole.UPPER) {
                tday = beastAbsBySlot(tday, slot, tw)
            }
            val dctx =
                phases?.let {
                    ElbowDayContext(
                        template = wctx.template,
                        weekIndex = wctx.weekIndex,
                        weekKind = wctx.weekKind,
                        templateWeek = wctx.templateWeek,
                        trainingOrdinal = wctx.trainingOrdinal,
                        weekStart = wctx.weekStart,
                        date = date,
                        weekday = weekdayOf(date),
                        role = role,
                        slot = slot,
                        templateDay = tday.day,
                        phases = it,
                    )
                }
            if (dctx != null) tday = policy.transformDay(tday, dctx)
            val slotMods = slotModifiers(md.caps)
            val minEmom = maxOf(md.minEmomIntervalSec ?: 0, dctx?.let { policy.minEmomIntervalSec(it) } ?: 0)
            val specs = tday.blocks + fixedItems(md)
            val expand: DayExpander = { modsFor ->
                specs.mapIndexed { position, spec ->
                    val ectx =
                        ExpandContext(
                            template = template,
                            position = position,
                            modifiers = composeModifiers(slotMods, modsFor(position, spec)),
                        )
                    val block =
                        if (isPlaceholder(spec)) {
                            expandAbsHiit(
                                spec,
                                maxes,
                                AbsHiitContext(cw.trainingOrdinal ?: 0, input.cycleOrdinal, phases?.elbow),
                                ectx,
                            )
                        } else {
                            expandBlock(spec, maxes, ectx)
                        }
                    if (minEmom > 0) enforceMinEmom(block, minEmom) else block
                }
            }
            val blocks: List<GeneratedBlock> =
                (dctx?.let { policy.expandDay(it, specs, expand) })
                    ?: run {
                        val dayMods = dctx?.let { policy.modifiers(it) }
                        expand { _, _ -> dayMods ?: dev.trening.engine.model.PartialModifiers.NONE }
                    }
            return GeneratedDay(
                date = date,
                weekIndex = cw.weekIndex,
                weekKind = cw.weekKind,
                templateWeek = tw.index,
                templateDay = tday.day,
                dayType = if (role == DayRole.UPPER) DayType.UPPER else DayType.NOGE,
                title = tday.title,
                elbowPhase = phases?.elbow,
                dipsPhase = phases?.dips,
                notes = md.notes,
                blocks = blocks,
            )
        }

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
            return if (has) {
                day.copy(
                    blocks = day.blocks.filterNot { it is BlockSpec.Abs && isPlaceholder(it) },
                )
            } else {
                day
            }
        }

        private fun fixedItems(md: MappedDay): List<BlockSpec> {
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
    }
}
