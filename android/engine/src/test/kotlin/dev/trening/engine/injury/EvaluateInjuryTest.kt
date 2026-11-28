package dev.trening.engine.injury

import dev.trening.engine.elbow.PainLogEntry
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.rules.RuleConfigs
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class EvaluateInjuryTest {
    private val on = LocalDate.of(2026, 11, 17)
    private val config = RuleConfigs.current

    private fun pain(
        day: Int,
        moment: PainMoment,
        score: Int,
        exercise: ExerciseCode = ExerciseCode.ZGIB,
    ) = PainLogEntry(
        id = "$day-${moment.code}-${exercise.code}",
        planDayId = "d$day-${exercise.code}",
        date = "2026-11-${day.toString().padStart(2, '0')}",
        moment = moment,
        arm = Side.LEVI,
        side = PainLocation.SPOLJA,
        score = score,
        exerciseCode = exercise,
    )

    private fun stableLogs(exercise: ExerciseCode = ExerciseCode.ZGIB) =
        listOf(3, 8, 13).flatMap { day ->
            listOf(pain(day, PainMoment.TOKOM, 2, exercise), pain(day, PainMoment.SUTRADAN, 1, exercise))
        }

    private fun checks(
        kind: PhaseKind,
        exercise: ExerciseCode = ExerciseCode.ZGIB,
    ) = listOf(3, 8, 13).map { day ->
        PhaseCheck(
            kind = kind,
            planDayId = "d$day-${exercise.code}",
            plannedDoseCompleted = true,
            goodTechnique = true,
            functionLoss = FunctionLoss.NONE,
            rom = RomStatus.FULL,
            adverseTrend = false,
        )
    }

    private fun input(
        logs: List<PainLogEntry> = emptyList(),
        phaseChecks: List<PhaseCheck> = emptyList(),
        elbow: ElbowPhase? = ElbowPhase.L0,
        dips: DipsPhase? = DipsPhase.P0,
    ) = InjuryInput(
        region = BodyRegion.ELBOW,
        status = InjuryStatus.ACTIVE,
        elbowPhase = elbow,
        dipsPhase = dips,
        painLogs = logs,
        phaseChecks = phaseChecks,
        cycleStart = LocalDate.of(2026, 11, 1),
    )

    @Test
    fun `AT11 tingling zaustavlja pogodjeni rad bez override i uz dobar check in`() {
        val out = evaluateInjury(input().copy(symptoms = listOf(SafetySymptom.TINGLING)), config, on)
        assertTrue(out.constraints.hardStop)
        assertEquals(listOf(SafetyAction.STOP_AFFECTED, SafetyAction.SEEK_ASSESSMENT), out.constraints.actions)
        assertTrue(out.constraints.forbids(ExerciseCode.ZGIB))
        assertTrue(out.constraints.forbids(ExerciseCode.SKLEK))
        assertFalse(out.constraints.forbids(ExerciseCode.CUCANJ))
        assertEquals(AdjustmentAction.STOP_REMAINING, out.modifications.single().action)
        assertFalse(out.modifications.single().requiresConfirmation)
        assertTrue(out.assessmentRequired)
        assertTrue(ReasonCode.SAFETY_STOP in out.reasons)
    }

    @Test
    fun `grudni simptom zaustavlja celu sesiju i trazi hitnu pomoc`() {
        val out =
            evaluateInjury(
                input().copy(symptoms = listOf(SafetySymptom.CHEST_PAIN, SafetySymptom.TINGLING)),
                config,
                on,
            )
        assertTrue(SafetyAction.URGENT_CARE in out.constraints.actions)
        assertTrue(out.constraints.forbids(ExerciseCode.CUCANJ))
        assertEquals(AdjustmentAction.SKIP_SESSION, out.modifications.single().action)
    }

    @Test
    fun `hard stop ne moze da se ukloni praznom konfiguracijom`() {
        val altered = config.copy(hardStop = emptyList())
        val out = evaluateInjury(input().copy(symptoms = listOf(SafetySymptom.SHARP_PAIN)), altered, on)
        assertTrue(out.constraints.hardStop)
        assertTrue(SafetyAction.STOP_AFFECTED in out.constraints.actions)
        assertFalse(out.modifications.single().requiresConfirmation)
    }

    @Test
    fun `AT12 bez oba loga nema predloga napred a nedostajuci unos je naveden`() {
        val moments =
            listOf(
                PainMoment.TOKOM to MissingEvidenceField.DURING_LOG,
                PainMoment.SUTRADAN to MissingEvidenceField.MORNING_LOG,
            )
        for ((moment, field) in moments) {
            val logs = stableLogs().filterNot { it.planDayId == "d13-zgib" && it.moment == moment }
            val out = evaluateInjury(input(logs, checks(PhaseKind.L)), config, on)
            assertFalse(out.proposals.any { it.kind == PhaseKind.L && it.decision == PhaseDecisionKind.NAPRED })
            assertEquals(listOf(MissingEvidence(PhaseKind.L, "d13-zgib", field)), out.missingEvidence)
            assertTrue(out.assessmentRequired)
        }
    }

    @Test
    fun `jedan bol ispod tri ne pomera fazu a puni kriterijumi daju samo L predlog`() {
        val single =
            evaluateInjury(input(listOf(pain(3, PainMoment.TOKOM, 2), pain(3, PainMoment.SUTRADAN, 1))), config, on)
        assertTrue(single.proposals.isEmpty())
        val full = evaluateInjury(input(stableLogs(), checks(PhaseKind.L)), config, on)
        assertEquals(PhaseKind.L, full.proposals.single().kind)
        assertEquals(PhaseDecisionKind.NAPRED, full.proposals.single().decision)
        assertEquals("L1", full.proposals.single().to)
        assertEquals(ElbowPhase.L0, full.constraints.elbowPhase)
        assertTrue(full.missingEvidence.isEmpty())
    }

    @Test
    fun `svaki uslov za napred je neophodan i poznat los podatak nije prijavljen kao nedostajuci`() {
        val good = checks(PhaseKind.L)
        val changes =
            listOf(
                good[0].copy(plannedDoseCompleted = false),
                good[0].copy(goodTechnique = false),
                good[0].copy(functionLoss = FunctionLoss.MILD),
                good[0].copy(rom = RomStatus.LIMITED),
                good[0].copy(adverseTrend = true),
            )
        for (bad in changes) {
            val out = evaluateInjury(input(stableLogs(), listOf(bad) + good.drop(1)), config, on)
            assertTrue(out.proposals.isEmpty(), bad.toString())
            assertTrue(out.missingEvidence.isEmpty(), bad.toString())
        }
        val absent = evaluateInjury(input(stableLogs(), good.drop(1)), config, on)
        assertTrue(
            absent.missingEvidence.contains(MissingEvidence(PhaseKind.L, "d3-zgib", MissingEvidenceField.PHASE_CHECK)),
        )
        val noTechnique =
            evaluateInjury(input(stableLogs(), listOf(good[0].copy(goodTechnique = null)) + good.drop(1)), config, on)
        assertTrue(noTechnique.missingEvidence.any { it.field == MissingEvidenceField.TECHNIQUE })
    }

    @Test
    fun `P2 pogorsanje odmah ide samo na P1 a ne na P0`() {
        val out =
            evaluateInjury(
                input(
                    listOf(pain(16, PainMoment.TOKOM, 7, ExerciseCode.PROPADANJE)),
                    elbow = ElbowPhase.L2,
                    dips = DipsPhase.P2,
                ),
                config,
                on,
            )
        assertEquals(DipsPhase.P1, out.constraints.dipsPhase)
        assertEquals(ElbowPhase.L2, out.constraints.elbowPhase)
        assertEquals("P1", out.proposals.single().to)
        assertTrue(ReasonCode.PHASE_IMMEDIATE_REGRESSION in out.reasons)
        assertTrue(out.constraints.forbids(ExerciseCode.PROPADANJE))
    }

    @Test
    fun `potrosen trening ne vraca istu vrstu faze ni uz naknadni unos`() {
        val logs =
            listOf(
                pain(16, PainMoment.TOKOM, 7).copy(planDayId = "d16", exerciseCode = null),
                pain(16, PainMoment.SUTRADAN, 8).copy(planDayId = "d16", exerciseCode = null),
            )
        val base = input(logs, elbow = ElbowPhase.L2, dips = DipsPhase.P2)
        val both = evaluateInjury(base, config, on)
        assertEquals(listOf(PhaseKind.L, PhaseKind.P), both.proposals.map { it.kind })
        val spentL = evaluateInjury(base.copy(spentTrainings = listOf(SpentTraining(PhaseKind.L, "d16"))), config, on)
        assertEquals(PhaseKind.P, spentL.proposals.single().kind)
        assertEquals(ElbowPhase.L2, spentL.constraints.elbowPhase)
        assertEquals(DipsPhase.P1, spentL.constraints.dipsPhase)
    }

    @Test
    fun `potrosen trening ne ulazi ni u akutni put a novi i dalje vraca`() {
        val old = pain(15, PainMoment.POSLE, 8).copy(planDayId = "d15")
        val spent = listOf(SpentTraining(PhaseKind.L, "d15"))
        val base = input(listOf(old), elbow = ElbowPhase.L3).copy(spentTrainings = spent)
        assertTrue(evaluateInjury(base, config, on).proposals.isEmpty())
        val fresh = pain(16, PainMoment.POSLE, 6).copy(planDayId = "d16")
        val out = evaluateInjury(base.copy(painLogs = listOf(old, fresh)), config, on)
        assertEquals("L2", out.proposals.single().to)
        assertEquals(listOf(fresh.id), out.proposals.single().evidence)
    }

    @Test
    fun `v2 bol posle treninga i znacajan gubitak funkcije odmah poostravaju`() {
        val after =
            evaluateInjury(
                input(listOf(pain(16, PainMoment.POSLE, 7)), elbow = ElbowPhase.L3),
                config,
                on,
            )
        assertEquals(ElbowPhase.L2, after.constraints.elbowPhase)
        assertTrue(ReasonCode.PHASE_IMMEDIATE_REGRESSION in after.reasons)
        val loss = evaluateInjury(input().copy(functionLoss = FunctionLoss.SIGNIFICANT), config, on)
        assertTrue(loss.constraints.hardStop)
        assertTrue(loss.constraints.forbids(ExerciseCode.SKLEK))
        assertTrue(loss.assessmentRequired)
    }

    @Test
    fun `bezbedan prenos potvrdenih faza zahteva svez jutarnji log i punu funkciju`() {
        val history =
            listOf(
                PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-10-20"),
                PhaseHistoryEntry.Dips(DipsPhase.P3, "2026-10-20"),
            )
        val fresh =
            listOf(
                pain(15, PainMoment.TOKOM, 2),
                pain(15, PainMoment.SUTRADAN, 1),
                pain(15, PainMoment.TOKOM, 2, ExerciseCode.PROPADANJE),
                pain(15, PainMoment.SUTRADAN, 1, ExerciseCode.PROPADANJE),
            )
        val base =
            input(fresh, elbow = null, dips = null).copy(
                phaseHistory = history,
                functionLoss = FunctionLoss.NONE,
                rom = RomStatus.FULL,
            )
        val safe = evaluateInjury(base, config, on)
        assertEquals(ElbowPhase.L2, safe.constraints.elbowPhase)
        assertEquals(DipsPhase.P3, safe.constraints.dipsPhase)
        val noMorning =
            evaluateInjury(base.copy(painLogs = fresh.filterNot { it.moment == PainMoment.SUTRADAN }), config, on)
        assertEquals(ElbowPhase.L0, noMorning.constraints.elbowPhase)
        assertEquals(DipsPhase.P0, noMorning.constraints.dipsPhase)
        val limited = evaluateInjury(base.copy(rom = RomStatus.LIMITED), config, on)
        assertEquals(ElbowPhase.L0, limited.constraints.elbowPhase)
    }

    @Test
    fun `L0 fazni plafon pobedjuje tolerisanu referencu i zabrane rade u skrivenim blokovima`() {
        val out =
            evaluateInjury(
                input().copy(tolerated = listOf(ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 50))),
                config,
                on,
            )
        assertEquals(0.6, out.constraints.phaseCaps.pullPct)
        assertEquals(60, out.constraints.phaseCaps.minEmomIntervalSec)
        assertEquals(
            50,
            out.constraints.tolerated
                .single()
                .repsPerSet,
        )
        assertTrue(out.constraints.forbids(ExerciseCode.PROPADANJE, BlockKind.SUPERSET))
        assertTrue(out.constraints.forbids(ExerciseCode.PROPADANJE, BlockKind.HIIT))
        assertTrue(out.constraints.forbids(ExerciseCode.PROPADANJE, BlockKind.ACTIVE_REST))
        assertTrue(out.constraints.forbids(ExerciseCode.ZGIB, BlockKind.PENALTY))
        assertFalse(out.constraints.forbids(ExerciseCode.ZGIB, BlockKind.EMOM))
    }

    @Test
    fun `penalty je zabranjen i u L4 a P4 pocinje konzervativnim plafonom`() {
        val out = evaluateInjury(input(elbow = ElbowPhase.L4, dips = DipsPhase.P4).copy(cycleStart = on), config, on)
        assertTrue(out.constraints.forbids(ExerciseCode.ZGIB, BlockKind.PENALTY))
        assertEquals(0.85, out.constraints.phaseCaps.pullPct)
        assertEquals(0.6, out.constraints.phaseCaps.dipsPct)
        assertTrue(out.constraints.forbids(ExerciseCode.BENCH_DIPS))
    }

    @Test
    fun `L4 P3 zadrzava strozi faktor pauze za P3 propadanja`() {
        val p3 = evaluateInjury(input(elbow = ElbowPhase.L4, dips = DipsPhase.P3), config, on)
        assertEquals(1.25, p3.constraints.phaseCaps.restFactor)
        val stricterL = evaluateInjury(input(elbow = ElbowPhase.L0, dips = DipsPhase.P3), config, on)
        assertEquals(1.5, stricterL.constraints.phaseCaps.restFactor)
    }

    @Test
    fun `korisnicka zabrana se primenjuje a razreseno stanje ne aktivira L P plafone`() {
        val out =
            evaluateInjury(
                input().copy(
                    status = InjuryStatus.RESOLVED,
                    userRestrictions =
                        listOf(
                            Restriction(RestrictionKind.FORBID_EXERCISE, exercise = ExerciseCode.SKLEK),
                        ),
                ),
                config,
                on,
            )
        assertEquals(null, out.constraints.elbowPhase)
        assertTrue(out.constraints.forbids(ExerciseCode.SKLEK))
        assertFalse(out.constraints.forbids(ExerciseCode.ZGIB))
    }

    @Test
    fun `isti ulaz daje identican izlaz i pecat a datum menja pecat`() {
        val data = input(stableLogs(), checks(PhaseKind.L))
        val a = evaluateInjury(data, config, on)
        assertEquals(a, evaluateInjury(data, config, on))
        assertNotEquals(a.stamp, evaluateInjury(data, config, on.plusDays(1)).stamp)
    }

    @Test
    fun `neispravan skor i negativno ogranicenje se odbijaju`() {
        val badScore = input(listOf(pain(16, PainMoment.POSLE, 11))).copy(region = BodyRegion.KNEE)
        assertEquals(
            "invalid_input",
            assertThrows(EngineException::class.java) {
                evaluateInjury(badScore, config, on)
            }.code,
        )
        val badLimit =
            input().copy(
                userRestrictions =
                    listOf(
                        Restriction(RestrictionKind.LIMIT_REPS_PER_SET, exercise = ExerciseCode.ZGIB, limit = -1),
                    ),
            )
        assertEquals(
            "invalid_input",
            assertThrows(EngineException::class.java) {
                evaluateInjury(badLimit, config, on)
            }.code,
        )
    }
}
