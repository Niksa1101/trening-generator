package dev.trening.engine.legacy

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.toDayNumber
import dev.trening.engine.calendar.weekdayOf
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.model.DEFAULT_START_PHASES
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedWeek
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.TestWeekInput
import dev.trening.engine.model.TestWeekPlan
import dev.trening.engine.model.WeekKind
import dev.trening.engine.schedule.validateSchedule
import dev.trening.engine.templates.Templates
import dev.trening.engine.templates.TestWeekKind
import dev.trening.engine.templates.TestWeekOptions

private const val DAYS_IN_WEEK = 7

/** Ulaz za [testWeekDays]: test nedelja (`weekIndex` 0) ili retest (poslednja nedelja ciklusa). */
internal data class TestWeekDaysOptions(
    val kind: TestWeekKind,
    val weekIndex: Int,
    val startDate: String,
    /** Test: cilj ciklusa; retest: sledeci planirani cilj (burpi samo za izdrzljivost, F3.3). */
    val goal: Goal,
    val elbowMode: Boolean,
    val schedule: Schedule,
    /** Retest: efektivni maxevi tekuceg ciklusa (prethodni max i guma u `meta`). */
    val maxes: MaxTable,
    /** Faze lakta i propadanja za dati datum; `null` van lakat rezima. */
    val phasesFor: (date: String) -> ElbowPhases?,
)

/** Dani jedne test/retest nedelje i njen pregled (TS `testWeekDays`). */
internal data class TestWeekDays(
    val days: List<GeneratedDay>,
    val week: GeneratedWeek,
)

/**
 * Test ili retest nedelja (Sistem 2.2, 9.5; PRD F2.1, F2.6): 7 kalendarskih dana od `startDate`.
 * Deli je `generateTestWeek` i generator ciklusa (retest, T068).
 */
internal fun testWeekDays(opts: TestWeekDaysOptions): TestWeekDays {
    val retest = opts.kind == TestWeekKind.RETEST
    val specs =
        Templates.getTestWeek(
            TestWeekOptions(
                kind = opts.kind,
                goal = if (retest) null else opts.goal,
                nextGoal = if (retest) opts.goal else null,
                elbowMode = opts.elbowMode,
                schedule = opts.schedule,
            ),
        )
    val weekKind = if (retest) WeekKind.RETEST else WeekKind.TEST
    val days =
        (0 until DAYS_IN_WEEK).map { i ->
            val date = addDays(opts.startDate, i)
            val weekday = weekdayOf(date)
            // Normalna varijanta: dan testa je i-ti dan nedelje; lakat varijanta je vezana za dan rasporeda.
            val spec =
                specs.firstOrNull { s -> if (s.weekday != null) s.weekday == weekday else s.day == i + 1 }
                    ?: throw EngineException("invalid_spec", "Nema test dana za $date")
            val phases = opts.phasesFor(date)
            GeneratedDay(
                date = date,
                weekIndex = opts.weekIndex,
                weekKind = weekKind,
                templateWeek = null,
                templateDay = spec.day,
                dayType = spec.dayType,
                title = spec.title,
                elbowPhase = phases?.elbow,
                dipsPhase = phases?.dips,
                notes = null,
                blocks = expandTestWeekBlocks(spec.blocks, opts.maxes),
            )
        }
    val week =
        GeneratedWeek(
            weekIndex = opts.weekIndex,
            weekKind = weekKind,
            templateWeek = null,
            startDate = opts.startDate,
            endDate = addDays(opts.startDate, DAYS_IN_WEEK - 1),
            omitted = emptyList(),
        )
    return TestWeekDays(days, week)
}

/**
 * Dani test nedelje (TS `generateTestWeek`, Sistem 2.2; pri kreiranju ciklusa, DB 5.3): normalna ili lakat varijanta.
 * `inputsHash` je legacy (ovojnica sa verzijom 1.1.0, TECH 4.3); `engineVersion` je verzija ovog engine-a.
 */
fun generateTestWeek(input: TestWeekInput): TestWeekPlan {
    toDayNumber(input.startDate)
    validateSchedule(input.schedule, input.elbowMode)
    val phases = if (input.elbowMode) input.startPhases ?: DEFAULT_START_PHASES else null
    val r =
        testWeekDays(
            TestWeekDaysOptions(
                kind = TestWeekKind.TEST,
                weekIndex = 0,
                startDate = input.startDate,
                goal = input.goal,
                elbowMode = input.elbowMode,
                schedule = input.schedule,
                maxes = emptyMap(),
                phasesFor = { phases },
            ),
        )
    return TestWeekPlan(
        engineVersion = ENGINE_VERSION,
        inputsHash =
            Canonical.legacyInputsHash(
                "test_week",
                EngineJson.encodeToJsonElement(TestWeekInput.serializer(), input),
            ),
        days = r.days,
        endDate = r.week.endDate,
    )
}
