package dev.trening.engine.injury

import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfigs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Revizija sačuvanog plana po fazi i kriterijumi za isključivanje lakat režima (T080). */
class PhaseDecisionsTest {
    private val config = RuleConfigs.current

    private val plan: GeneratedPlan by lazy {
        val text =
            checkNotNull(javaClass.getResource("/parity/cycle-letnji-normal-default-small.json")).readText()
        val root = Json.parseToJsonElement(text).jsonObject
        EngineJson.decodeFromJsonElement(GeneratedPlan.serializer(), root.getValue("output"))
    }

    private val calendar by lazy {
        plan.weeks.map { ProjectionWeek(it.startDate, it.weekKind) }
    }

    private fun maxSets(days: List<GeneratedDay>): Int = days.sumOf { day -> day.blocks.sumOf { it.sets ?: 0 } }

    @Test
    fun regressionTightensFutureDaysAndNeverRaisesDose() {
        val from = LocalDate.parse(plan.days.first { it.dayType == DayType.UPPER && it.weekIndex >= 3 }.date)
        val stored = plan.days.map { it.copy(elbowPhase = ElbowPhase.L2, dipsPhase = DipsPhase.P2) }
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(ElbowPhase.L2, plan.days.first().date),
                PhaseHistoryEntry.Dips(DipsPhase.P2, plan.days.first().date),
                PhaseHistoryEntry.Elbow(ElbowPhase.L1, from.toString()),
            )
        val revised = revisePlanForPhases(PhaseRevisionInput(from, stored, calendar, history), config)

        assertTrue(revised.days.all { !LocalDate.parse(it.date).isBefore(from) })
        val first = revised.days.first()
        assertEquals(ElbowPhase.L1, first.elbowPhase)
        assertEquals(DipsPhase.P2, first.dipsPhase)
        assertTrue(revised.changedDates.contains(first.date))
        val before = stored.filter { !LocalDate.parse(it.date).isBefore(from) }
        assertTrue(maxSets(revised.days) <= maxSets(before))
        // Isti ulaz daje isti izlaz (determinizam, AT26).
        assertEquals(revised, revisePlanForPhases(PhaseRevisionInput(from, stored, calendar, history), config))
    }

    @Test
    fun forwardNeverLoosensStoredDays() {
        val from = LocalDate.parse(plan.days[10].date)
        val stored = plan.days.map { it.copy(elbowPhase = ElbowPhase.L1, dipsPhase = DipsPhase.P1) }
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(ElbowPhase.L1, plan.days.first().date),
                PhaseHistoryEntry.Dips(DipsPhase.P1, plan.days.first().date),
                PhaseHistoryEntry.Elbow(ElbowPhase.L2, from.toString()),
            )
        val revised = revisePlanForPhases(PhaseRevisionInput(from, stored, calendar, history), config)
        assertEquals(stored.filter { it.date >= from.toString() }, revised.days)
        assertTrue(revised.changedDates.isEmpty())
        assertTrue(revised.modifications.isEmpty())
    }

    @Test
    fun plainPlanGetsPhasesAndForbiddenWorkRemoved() {
        val from = LocalDate.parse(plan.days.first().date)
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(ElbowPhase.L0, from.toString()),
                PhaseHistoryEntry.Dips(DipsPhase.P0, from.toString()),
            )
        val revised = revisePlanForPhases(PhaseRevisionInput(from, plan.days, emptyList(), history), config)
        // Projekcija bez kalendara: prve dve nedelje su L0/P0, posle toga faza raste za po jednu (bez skokova).
        val firstWeeks = revised.days.filter { LocalDate.parse(it.date).isBefore(from.plusDays(14)) }
        assertTrue(firstWeeks.all { it.elbowPhase == ElbowPhase.L0 && it.dipsPhase == DipsPhase.P0 })
        assertTrue(revised.days.all { it.elbowPhase != null && it.dipsPhase != null })
        val constraints = SafetyConstraints(elbowPhase = ElbowPhase.L0, dipsPhase = DipsPhase.P0)
        val items = firstWeeks.flatMap { day -> day.blocks.flatMap { block -> block.items.map { block.kind to it } } }
        assertFalse(items.any { (kind, item) -> constraints.forbids(item.exerciseCode, kind) })
        assertTrue(revised.modifications.map { it.seq } == (1..revised.modifications.size).toList())
        revised.restDates.forEach { date ->
            assertEquals(DayType.ODMOR, revised.days.first { it.date == date }.dayType)
        }
    }

    // --- revizija doze koja već nosi faktore svoje faze (D161) ---

    /** Izmišljen dan: vuča, potisak i noge, već dozirani za fazu `elbow`/`dips`. */
    private fun storedDay(
        elbow: ElbowPhase,
        dips: DipsPhase,
        pullSets: Int,
        pushSets: Int,
        restSec: Int,
    ): GeneratedDay {
        fun block(
            position: Int,
            exercise: ExerciseCode,
            sets: Int,
            rest: Int,
        ) = GeneratedBlock(
            position = position,
            kind = BlockKind.RAVNE,
            sets = sets,
            restKind = RestKind.FIKSNA,
            restSec = rest,
            items = listOf(GeneratedItem(position = 0, exerciseCode = exercise, reps = 3, perLeg = false)),
        )
        return GeneratedDay(
            date = "2026-11-17",
            weekIndex = 3,
            weekKind = WeekKind.TRENING,
            dayType = DayType.UPPER,
            title = "Gornji deo",
            elbowPhase = elbow,
            dipsPhase = dips,
            blocks =
                listOf(
                    block(0, ExerciseCode.AUSTRALIJSKI_ZGIB, pullSets, restSec),
                    block(1, ExerciseCode.SKLEK, pushSets, restSec),
                    block(2, ExerciseCode.CUCANJ, 4, 60),
                ),
        )
    }

    private fun reviseStored(
        day: GeneratedDay,
        elbow: ElbowPhase,
        dips: DipsPhase,
    ): PhaseRevisionPlan {
        val from = LocalDate.parse(day.date)
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(checkNotNull(day.elbowPhase), "2026-11-03"),
                PhaseHistoryEntry.Dips(checkNotNull(day.dipsPhase), "2026-11-03"),
                PhaseHistoryEntry.Elbow(elbow, day.date),
                PhaseHistoryEntry.Dips(dips, day.date),
            )
        return revisePlanForPhases(PhaseRevisionInput(from, listOf(day), history = history), config)
    }

    private fun blocks(plan: PhaseRevisionPlan): List<GeneratedBlock> = plan.days.single().blocks

    private fun sets(plan: PhaseRevisionPlan): List<Int?> = blocks(plan).map { it.sets }

    private fun rests(plan: PhaseRevisionPlan): List<Int?> = blocks(plan).map { it.restSec }

    @Test
    fun regressionFromL1ToL0AppliesOnlyTheDifferenceBetweenPhases() {
        val stored = storedDay(ElbowPhase.L1, DipsPhase.P0, pullSets = 6, pushSets = 8, restSec = 180)
        val revised = reviseStored(stored, ElbowPhase.L0, DipsPhase.P0)

        assertEquals(ElbowPhase.L0, revised.days.single().elbowPhase)
        // vuča 6 x (0,5 / 0,6), potisak 8 x (0,7 / 0,8); puni L0 faktori bi dali 3 i 5
        assertEquals(listOf(5, 7, 4), sets(revised))
        // L0 i L1 imaju isti faktor pauze
        assertEquals(listOf(180, 180, 60), rests(revised))
    }

    @Test
    fun regressionExtendsRestOnlyByTheRatioOfPhaseFactors() {
        val stored = storedDay(ElbowPhase.L2, DipsPhase.P2, pullSets = 8, pushSets = 9, restSec = 150)
        val revised = reviseStored(stored, ElbowPhase.L1, DipsPhase.P2)

        // vuča 8 x (0,6 / 0,8), potisak 9 x (0,8 / 0,9)
        assertEquals(listOf(6, 8, 4), sets(revised))
        // pauza x (1,5 / 1,25), noge bez promene
        assertEquals(listOf(180, 180, 60), rests(revised))
    }

    @Test
    fun dipsOnlyRegressionLeavesTheDoseOfTheSameElbowPhase() {
        val stored = storedDay(ElbowPhase.L1, DipsPhase.P1, pullSets = 6, pushSets = 8, restSec = 180)
        val revised = reviseStored(stored, ElbowPhase.L1, DipsPhase.P0)

        assertEquals(listOf(stored.date), revised.changedDates)
        assertEquals(stored.copy(dipsPhase = DipsPhase.P0), revised.days.single())
        assertTrue(revised.modifications.isEmpty())
    }

    // --- isključivanje režima ---

    private val on = LocalDate.of(2026, 11, 30)

    private fun log(
        day: Int,
        moment: PainMoment,
        score: Int,
    ) = PainLogEntry(
        id = "$day-${moment.code}",
        planDayId = "2026-11-${day.toString().padStart(2, '0')}",
        date = "2026-11-${day.toString().padStart(2, '0')}",
        moment = moment,
        arm = Side.LEVI,
        side = PainLocation.SPOLJA,
        score = score,
        exerciseCode = null,
    )

    private fun exitInput(
        elbow: ElbowPhase = ElbowPhase.L4,
        dips: DipsPhase = DipsPhase.P4,
        since: String = "2026-11-10",
        logs: List<PainLogEntry> =
            listOf(12, 17, 22, 27).flatMap { listOf(log(it, PainMoment.TOKOM, 1), log(it, PainMoment.SUTRADAN, 1)) },
        functionLoss: FunctionLoss? = FunctionLoss.NONE,
        rom: RomStatus? = RomStatus.FULL,
        symptoms: List<SafetySymptom> = emptyList(),
        status: InjuryStatus = InjuryStatus.ACTIVE,
    ) = InjuryInput(
        region = BodyRegion.ELBOW,
        status = status,
        elbowPhase = elbow,
        dipsPhase = dips,
        symptoms = symptoms,
        painLogs = logs,
        phaseHistory = listOf(PhaseHistoryEntry.Elbow(elbow, since), PhaseHistoryEntry.Dips(dips, since)),
        functionLoss = functionLoss,
        rom = rom,
    )

    @Test
    fun exitAllowedOnlyWithAllCriteria() {
        assertTrue(elbowExitCheck(exitInput(), config, on).met)
    }

    @Test
    fun exitBlockedBeforeFinalPhasesOrTooEarly() {
        val lower = elbowExitCheck(exitInput(elbow = ElbowPhase.L3, dips = DipsPhase.P3), config, on)
        assertTrue(ElbowExitCriterion.L_NOT_FINAL in lower.unmet)
        assertTrue(ElbowExitCriterion.P_NOT_FINAL in lower.unmet)
        val early = elbowExitCheck(exitInput(since = "2026-11-25"), config, on)
        assertTrue(ElbowExitCriterion.L_TOO_SHORT in early.unmet)
        assertTrue(ElbowExitCriterion.P_TOO_SHORT in early.unmet)
    }

    @Test
    fun exitBlockedWithoutMorningLogsOrWithPain() {
        val noMorning =
            exitInput(logs = listOf(12, 17, 22, 27).map { log(it, PainMoment.TOKOM, 1) })
        val missing = elbowExitCheck(noMorning, config, on)
        assertTrue(ElbowExitCriterion.NOT_ENOUGH_TRAININGS in missing.unmet)
        assertTrue(ElbowExitCriterion.PAIN_NOT_STABLE in missing.unmet)

        val painful =
            exitInput(
                logs =
                    listOf(12, 17, 22, 27).flatMap {
                        listOf(log(it, PainMoment.TOKOM, 4), log(it, PainMoment.SUTRADAN, 5))
                    },
            )
        val result = elbowExitCheck(painful, config, on)
        assertTrue(ElbowExitCriterion.PAIN_NOT_STABLE in result.unmet)
        assertTrue(ElbowExitCriterion.SAFETY in result.unmet)
    }

    @Test
    fun exitBlockedBySafetyFunctionOrStatus() {
        assertTrue(
            ElbowExitCriterion.FUNCTION_UNKNOWN in elbowExitCheck(exitInput(rom = null), config, on).unmet,
        )
        assertTrue(
            ElbowExitCriterion.FUNCTION_UNKNOWN in
                elbowExitCheck(exitInput(functionLoss = FunctionLoss.MILD), config, on).unmet,
        )
        val symptom = elbowExitCheck(exitInput(symptoms = listOf(SafetySymptom.TINGLING)), config, on)
        assertTrue(ElbowExitCriterion.SAFETY in symptom.unmet)
        val paused = elbowExitCheck(exitInput(status = InjuryStatus.PAUSED), config, on)
        assertTrue(ElbowExitCriterion.NOT_ACTIVE in paused.unmet)
    }

    @Test
    fun laterOfTwoDecisionsOnTheSameDayAnchorsTheWindow() {
        val input =
            exitInput(
                elbow = ElbowPhase.L2,
                logs = listOf(log(28, PainMoment.SUTRADAN, 8)),
            ).copy(
                phaseHistory =
                    listOf(
                        PhaseHistoryEntry.Elbow(ElbowPhase.L3, "2026-11-27"),
                        PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-11-27"),
                        PhaseHistoryEntry.Dips(DipsPhase.P4, "2026-11-10"),
                    ),
            )
        val proposal = evaluateInjury(input, config, on).proposals.single { it.kind == PhaseKind.L }
        assertEquals("L1", proposal.to)
        assertEquals("2026-11-27", proposal.windowStart)
        assertEquals(LocalDate.parse("2026-11-27"), phaseAnchor(input, PhaseKind.L, ElbowPhase.L2.code, on))
    }

    @Test
    fun exitIgnoresTrainingsThatAlreadyRegressedThePhase() {
        val stable =
            listOf(12, 17, 22, 27).flatMap { listOf(log(it, PainMoment.TOKOM, 1), log(it, PainMoment.SUTRADAN, 1)) }
        val bad = exitInput(logs = stable + log(11, PainMoment.TOKOM, 8))
        val unspent = elbowExitCheck(bad, config, on).unmet
        assertTrue(ElbowExitCriterion.L_NOT_FINAL in unspent && ElbowExitCriterion.P_NOT_FINAL in unspent)
        val spent = PhaseKind.entries.map { SpentTraining(it, "2026-11-11") }
        assertTrue(elbowExitCheck(bad.copy(spentTrainings = spent), config, on).met)
        val onlyElbow = bad.copy(spentTrainings = spent.filter { it.kind == PhaseKind.L })
        val partly = elbowExitCheck(onlyElbow, config, on).unmet
        assertFalse(ElbowExitCriterion.L_NOT_FINAL in partly)
        assertTrue(ElbowExitCriterion.P_NOT_FINAL in partly)
    }

    @Test
    fun dipsAnchoredLaterKeepsWindowAndUsesWeekKind() {
        // Kalendar bez trening nedelja i dan bez blokova: faza se menja, sadržaj ostaje prazan.
        val rest =
            GeneratedDay(
                date = "2026-12-01",
                weekIndex = 2,
                weekKind = WeekKind.TRENING,
                dayType = DayType.ODMOR,
                title = "Odmor",
                blocks = emptyList(),
            )
        val revised =
            revisePlanForPhases(
                PhaseRevisionInput(
                    from = LocalDate.parse("2026-12-01"),
                    days = listOf(rest),
                    history = listOf(PhaseHistoryEntry.Dips(DipsPhase.P1, "2026-12-01")),
                ),
                config,
            )
        assertEquals(listOf("2026-12-01"), revised.changedDates)
        assertEquals(DipsPhase.P1, revised.days.single().dipsPhase)
        assertEquals(ElbowPhase.L0, revised.days.single().elbowPhase)
    }
}
