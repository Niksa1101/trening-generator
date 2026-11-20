package dev.trening.engine

import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.calendar.parseIsoDate
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.Dose
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.WeekKind
import dev.trening.engine.periodization.CycleCandidate
import dev.trening.engine.periodization.CycleRecommendation
import dev.trening.engine.periodization.HorizonWarning
import dev.trening.engine.periodization.MacrocyclePlan
import dev.trening.engine.periodization.PlannedCycle
import dev.trening.engine.readiness.ReadinessOutcome
import dev.trening.engine.readiness.RetestOutcome
import dev.trening.engine.specialization.SpecializationOutcome
import dev.trening.engine.state.Effect
import dev.trening.engine.state.State
import dev.trening.engine.state.TransitionResult
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.trainingmax.RequiredTest
import dev.trening.engine.trainingmax.TestResolution
import dev.trening.engine.trainingmax.TrainingMaxProposal
import dev.trening.engine.validation.ItemVerdict
import dev.trening.engine.validation.ValidationOutcome
import dev.trening.engine.validation.ValidatorVerdict
import dev.trening.engine.week.WeekPlan
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

/** Svi v2 ugovori se pisu i citaju strogim `EngineJson` bez gubitka (snapshot u bazi, `inputs_json`). */
class ContractsJsonTest {
    private val s = V2Samples
    private val on = s.on

    private fun <T> case(
        name: String,
        serializer: KSerializer<T>,
        value: T,
    ): DynamicTest =
        DynamicTest.dynamicTest(name) {
            val json = EngineJson.encodeToString(serializer, value)
            assertEquals(value, EngineJson.decodeFromString(serializer, json), json)
        }

    private inline fun <reified T> case(value: T): DynamicTest =
        case(T::class.simpleName.orEmpty(), serializer<T>(), value)

    @TestFactory
    fun `round-trip svih ugovora`(): List<DynamicTest> {
        val cycle =
            PlannedCycle(1, Goal.MAX, "zimski_maxxing_v2", on, on.plusWeeks(10), 6, 2, 0, false)
        val candidate = CycleCandidate(Goal.IZGLED, "letnji_v1", 2.5, true)
        return listOf(
            case(s.modification),
            case(s.stamp),
            case(s.weekDraft),
            case(s.planDraft),
            case(s.macrocycleInput),
            case(
                MacrocyclePlan(
                    cycles = listOf(cycle),
                    totalWeeks = 28,
                    horizonWarning = HorizonWarning(28, 26, ReasonCode.MACROCYCLE_EXTEND),
                    reasons = listOf(ReasonCode.NEXT_CYCLE_RECOMMENDATION),
                    stamp = s.stamp,
                ),
            ),
            case(s.nextCycleInput),
            case(CycleRecommendation(recommended = candidate, alternatives = listOf(candidate), stamp = s.stamp)),
            case(s.testResolutionInput),
            case(
                TestResolution(
                    tests = listOf(RequiredTest(TestCode.Z, TestProtocol.SUBMAKS_RIR)),
                    trainingMaxes =
                        listOf(
                            TrainingMaxProposal(
                                baseCode = TestCode.Z,
                                observed = 10,
                                estimated = 12,
                                trainingMax = 10,
                                reason = TmReason.INJURY_CONSERVATIVE,
                                reasonCode = ReasonCode.TM_INITIAL,
                                comparability = TestComparability.NEW_REFERENCE,
                            ),
                        ),
                    stamp = s.stamp,
                ),
            ),
            case(s.weekInput),
            case(WeekPlan(weekIndex = 2, weekKind = WeekKind.TRENING, days = listOf(s.day), stamp = s.stamp)),
            case(s.readinessInput),
            case(
                ReadinessOutcome(
                    status = ReadinessStatus.YELLOW,
                    adjustedDay = s.day,
                    reasons = listOf(ReasonCode.READINESS_YELLOW_MULTI),
                    modifications = listOf(s.modification),
                    stamp = s.stamp,
                ),
            ),
            case(s.retestInput),
            case(RetestOutcome(RetestReadiness.DEFER, listOf(ReasonCode.RETEST_DEFERRED), listOf(TestCode.Z), s.stamp)),
            case(s.injuryInput),
            case(s.injuryOutcome),
            case(s.specializationInput),
            case(SpecializationOutcome(s.weekDraft)),
            case(
                ValidationOutcome(
                    draft = s.planDraft,
                    verdicts =
                        listOf(
                            ItemVerdict(
                                s.modification.target,
                                ValidatorVerdict.ASSESSMENT_REQUIRED,
                                ReasonCode.VALIDATOR_NO_SAFE_SOLUTION,
                            ),
                        ),
                ),
            ),
            case(s.painLog),
            case(s.proposeOptions),
            case(s.phaseProposal),
            case(s.guards),
            case(
                "TransitionResult.Allowed",
                TransitionResult.serializer(),
                TransitionResult.Allowed(State("training"), listOf(Effect("create_revision"))),
            ),
            case(
                "TransitionResult.Rejected",
                TransitionResult.serializer(),
                TransitionResult.Rejected(ReasonCode.BUDGET_CAP),
            ),
            case(s.todaySnapshot),
            case(
                NextAction(
                    NextActionKind.START_SESSION,
                    mapOf("date" to on.toString()),
                    listOf(BannerKind.BACKUP_OVERDUE),
                ),
            ),
        )
    }

    @Test
    fun `datum je ISO string, neispravan datum je greska ulaza`() {
        assertEquals("\"2026-11-16\"", EngineJson.encodeToString(LocalDateIso, on))
        assertEquals(LocalDate.of(2026, 2, 28), EngineJson.decodeFromString(LocalDateIso, "\"2026-02-28\""))
        val e = assertThrows<EngineException> { EngineJson.decodeFromString(LocalDateIso, "\"2026-02-30\"") }
        assertEquals("invalid_date", e.code)
        val json = EngineJson.encodeToJsonElement(s.modification).jsonObject
        assertEquals(
            "\"2026-11-16\"",
            json
                .getValue("target")
                .jsonObject
                .getValue("date")
                .toString(),
        )
    }

    @Test
    fun `legacy stavka se serijalizuje bez v2 atributa`() {
        val legacy = GeneratedItem(position = 0, exerciseCode = ExerciseCode.ZGIB, reps = 8, perLeg = false)
        val json = EngineJson.encodeToJsonElement(legacy).jsonObject
        val v2Keys =
            setOf(
                "variantCode",
                "role",
                "unilateral",
                "loadG",
                "supportHeightCm",
                "tempo",
                "targetRir",
                "repRangeMin",
                "repRangeMax",
                "rehabSubstitution",
            )
        assertTrue(json.keys.none { it in v2Keys }, json.keys.toString())
        assertEquals(legacy, EngineJson.decodeFromJsonElement<GeneratedItem>(json))
    }

    @Test
    fun `stavka sa v2 atributima ide kroz round-trip`() {
        val item =
            GeneratedItem(
                position = 1,
                exerciseCode = ExerciseCode.DECLINE_SKLEK,
                reps = 12,
                perLeg = false,
                variantCode = "decline_30",
                role = ItemRole.ACCESSORY,
                unilateral = false,
                loadG = 7500,
                supportHeightCm = 30,
                tempo = "2-0-1",
                targetRir = 3,
                repRangeMin = 8,
                repRangeMax = 15,
                rehabSubstitution = true,
            )
        val json = EngineJson.encodeToJsonElement(item).jsonObject
        assertEquals("accessory", json.getValue("role").jsonPrimitive.content)
        assertEquals(30, json.getValue("supportHeightCm").jsonPrimitive.int)
        assertEquals(item, EngineJson.decodeFromJsonElement<GeneratedItem>(json))
    }

    @Test
    fun `Modification nosi akciju i izvor, doza grame i visinu oslonca`() {
        val modification =
            s.modification.copy(
                action = AdjustmentAction.CHANGE_LOAD,
                changeSource = ChangeSource.SAFETY,
                target = s.modification.target.copy(setIndex = 2),
                before = Dose(loadG = 7500, supportHeightCm = 30, exercise = ExerciseCode.DECLINE_SKLEK),
                after = Dose(loadG = 8000, supportHeightCm = 25, exercise = ExerciseCode.DECLINE_SKLEK),
            )
        val json = EngineJson.encodeToJsonElement(modification).jsonObject
        assertEquals("change_load", json.getValue("action").jsonPrimitive.content)
        assertEquals("safety", json.getValue("changeSource").jsonPrimitive.content)
        assertEquals(
            2,
            json
                .getValue("target")
                .jsonObject
                .getValue("setIndex")
                .jsonPrimitive.int,
        )
        assertEquals(
            7500,
            json
                .getValue("before")
                .jsonObject
                .getValue("loadG")
                .jsonPrimitive.int,
        )
        assertEquals(modification, EngineJson.decodeFromJsonElement<Modification>(json))
        // Izvor je po podrazumevanoj vrednosti engine, a `action` je obavezan.
        assertEquals(ChangeSource.ENGINE, s.modification.changeSource)
        val noAction = JsonObject(json - "action")
        assertThrows<SerializationException> { EngineJson.decodeFromJsonElement<Modification>(noAction) }
    }

    @Test
    fun `kodek datuma je strog, godina ima 4 cifre i nule se dopunjavaju`() {
        assertEquals("\"0999-01-01\"", EngineJson.encodeToString(LocalDateIso, LocalDate.of(999, 1, 1)))
        assertEquals(LocalDate.of(999, 1, 1), EngineJson.decodeFromString(LocalDateIso, "\"0999-01-01\""))
        for (bad in listOf("+10000-01-01", "-0001-01-01", "2026-1-1", "26-01-01", "abc")) {
            val e = assertThrows<EngineException> { EngineJson.decodeFromString(LocalDateIso, "\"$bad\"") }
            assertEquals("invalid_date", e.code, bad)
        }
        assertEquals("0999-01-01", formatIsoDate(LocalDate.of(999, 1, 1)))
        assertEquals(LocalDate.of(999, 1, 1), parseIsoDate("0999-01-01"))
        assertEquals(
            "Datum mora biti YYYY-MM-DD: +10000-01-01",
            assertThrows<EngineException> {
                parseIsoDate("+10000-01-01")
            }.message,
        )
        assertEquals(
            "Nepostojeći datum: 2026-02-30",
            assertThrows<EngineException> { parseIsoDate("2026-02-30") }.message,
        )
    }

    @Test
    fun `kodovi pipeline koraka i opsega`() {
        assertEquals((1..11).toList(), PipelineStage.entries.map { it.step }.distinct())
        assertTrue(PipelineStage.entries.zipWithNext().all { (a, b) -> a.step <= b.step })
        assertEquals(listOf("session", "week", "cycle", "macrocycle"), Scope.entries.map { it.code })
        assertEquals(listOf("skip", "rest", "assessment_required"), ValidatorVerdict.entries.map { it.code })
        assertEquals(12, NextActionKind.entries.size)
        val rejected = TransitionResult.Rejected(ReasonCode.BUDGET_CAP)
        val rejectedJson = EngineJson.encodeToJsonElement(TransitionResult.serializer(), rejected).jsonObject
        assertEquals("\"rejected\"", rejectedJson["kind"].toString())
    }
}
