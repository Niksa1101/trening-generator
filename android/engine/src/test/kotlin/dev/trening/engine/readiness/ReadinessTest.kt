package dev.trening.engine.readiness

import dev.trening.engine.Engine
import dev.trening.engine.injury.PhaseCaps
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.decode
import dev.trening.engine.model.metaOf
import dev.trening.engine.rules.RuleConfigs
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReadinessTest {
    private val on = LocalDate.of(2026, 11, 20)
    private val config = RuleConfigs.V1
    private val well = CheckIn(on, sleepHours = 8.0, sleepQuality = 5, energy = 5, fatigue = 1, stress = 1)
    private val pull = move(ExerciseCode.ZGIB)
    private val squat = move(ExerciseCode.CUCANJ)
    private val day = day(block(sets = 10, items = listOf(pull)))
    private val conditions =
        SessionComparisonKey(
            "zimski_maxxing_v2",
            4,
            listOf(MovementConditions(ExerciseCode.ZGIB, "zelena", 60, "31X0")),
        )

    @Test
    fun `AT09 jedna losa noc zadrzava plan i ne nudi rasterecenje`() {
        val input = ReadinessInput(well.copy(sleepHours = 5.5), day)
        val outcome = Engine.evaluateReadiness(input, config, on)
        assertEquals(ReadinessStatus.YELLOW, outcome.status)
        assertEquals(listOf(ReasonCode.READINESS_YELLOW_SINGLE), outcome.reasons)
        assertEquals(day, outcome.adjustedDay)
        assertTrue(outcome.modifications.isEmpty())
        assertFalse(outcome.proposeReactiveDeload)
        assertFalse(outcome.proposeTrainingMaxRevision)
        assertEquals(outcome, evaluateReadiness(input, config, on))
    }

    @Test
    fun `vise signala smanjuje serije i ponavljanja bez skracenja odmora ili otkaza`() {
        val plan =
            day(
                block(sets = 10, items = listOf(pull), position = 0),
                block(sets = 1, items = listOf(squat), position = 1),
                block(kind = BlockKind.HIIT, items = listOf(move(ExerciseCode.HIGH_KNEES)), position = 2),
                block(items = listOf(pull.copy(targetRir = 0)), position = 3),
                block(items = listOf(pull.copy(role = ItemRole.ACCESSORY)), position = 4),
                block(kind = BlockKind.TEKST, items = emptyList(), position = 5),
            )
        val outcome = evaluateReadiness(ReadinessInput(well.copy(sleepHours = 5.0, energy = 2), plan), config, on)
        val adjusted = checkNotNull(outcome.adjustedDay)
        assertEquals(ReadinessStatus.YELLOW, outcome.status)
        assertEquals(listOf(0, 1, 5), adjusted.blocks.map { it.position })
        assertEquals(8, adjusted.blocks[0].sets)
        assertEquals(
            8,
            adjusted.blocks[1]
                .items
                .single()
                .reps,
        )
        assertEquals(90, adjusted.blocks[0].restSec)
        assertEquals((1..5).toList(), outcome.modifications.map { it.seq })
        assertTrue(outcome.modifications.all { it.reason == ReasonCode.READINESS_YELLOW_MULTI })
        assertTrue(outcome.modifications.none { it.requiresConfirmation })
    }

    @Test
    fun `readiness i fazni plafon primenjuju najstrozi faktor bez mnozenja`() {
        val check = well.copy(sleepHours = 5.0, energy = 2)
        val safety = SafetyConstraints(phaseCaps = PhaseCaps(pullVolumeFactor = 0.5))
        val output = evaluateReadiness(ReadinessInput(check, day, safety = safety), config, on)
        assertEquals(5, checkNotNull(output.adjustedDay).blocks.single().sets)
    }

    @Test
    fun `smanjenje jedne serije azurira upotrebljeni procenat i cuva polazni`() {
        val item = pull.copy(baseCode = TestCode.Z, baseValue = 20, pct = 0.5, plannedPct = 0.5)
        val plan = day(block(sets = 1, items = listOf(item)))
        val check = well.copy(sleepHours = 5.0, energy = 2)
        val output = evaluateReadiness(ReadinessInput(check, plan), config, on)
        val dose =
            checkNotNull(output.adjustedDay)
                .blocks
                .single()
                .items
                .single()
        assertEquals(8, dose.reps)
        assertEquals(0.4, dose.pct)
        assertEquals(0.5, dose.plannedPct)
    }

    @Test
    fun `readiness provera blokove validatorom i kad je sve zeleno`() {
        val banned = Restriction(RestrictionKind.FORBID_EXERCISE, exercise = pull.exerciseCode)
        val input = ReadinessInput(well, day, safety = SafetyConstraints(restrictions = listOf(banned)))
        val output = evaluateReadiness(input, config, on)
        assertEquals(ReadinessStatus.GREEN, output.status)
        assertTrue(checkNotNull(output.adjustedDay).blocks.isEmpty())
        assertTrue(output.modifications.isNotEmpty())
    }

    @Test
    fun `dobra energija ne ponistava bol niti u skrivenoj stavci`() {
        val plan =
            day(
                block(items = listOf(pull), position = 0),
                block(items = listOf(squat), position = 1),
                block(
                    kind = BlockKind.HIIT,
                    items =
                        listOf(
                            move(ExerciseCode.TOES_TO_BAR),
                            move(ExerciseCode.HIGH_KNEES).copy(position = 1),
                        ),
                    position = 2,
                ),
            )
        val pain = RegionPain(BodyRegion.ELBOW, Side.DESNI, 5)
        val output = evaluateReadiness(ReadinessInput(well.copy(pain = listOf(pain)), plan), config, on)
        assertEquals(ReadinessStatus.YELLOW, output.status)
        assertTrue(ReasonCode.LOCAL_PAIN in output.reasons)
        assertEquals(listOf(squat), checkNotNull(output.adjustedDay).blocks.single().items)
        assertTrue(output.modifications.isNotEmpty())
    }

    @Test
    fun `porast bola uz isti zglob se uzima u obzir i ispod praga`() {
        val today = well.copy(pain = listOf(RegionPain(BodyRegion.KNEE, Side.LEVI, 3)))
        val yesterday = well.copy(date = on.minusDays(1), pain = listOf(RegionPain(BodyRegion.KNEE, Side.LEVI, 0)))
        val plan = day(block(items = listOf(squat)))
        val output =
            evaluateReadiness(
                ReadinessInput(today, plan, recentCheckIns = listOf(yesterday)),
                config,
                on,
            )
        assertTrue(checkNotNull(output.adjustedDay).blocks.isEmpty())
        val stable = evaluateReadiness(ReadinessInput(today, plan), config, on)
        assertEquals(ReadinessStatus.YELLOW, stable.status)
        assertEquals(plan, stable.adjustedDay)
    }

    @Test
    fun `bez unosa dozvoljava samo bezbedni deo dana u aktivnoj povredi`() {
        val plan = day(block(items = listOf(pull), position = 0), block(items = listOf(squat), position = 1))
        val normal = evaluateReadiness(ReadinessInput(plannedDay = plan), config, on)
        assertEquals(ReadinessStatus.MISSING, normal.status)
        assertEquals(plan, normal.adjustedDay)
        assertFalse(normal.requiresSafetyCheck)

        val injury = plan.copy(elbowPhase = ElbowPhase.L1)
        val noCheck = evaluateReadiness(ReadinessInput(plannedDay = injury), config, on)
        val noPainCheck = evaluateReadiness(ReadinessInput(well, injury), config, on)
        assertEquals(ReadinessStatus.MISSING, noCheck.status)
        assertEquals(ReadinessStatus.MISSING, noPainCheck.status)
        assertTrue(noCheck.requiresSafetyCheck)
        assertEquals(listOf(squat), checkNotNull(noCheck.adjustedDay).blocks.single().items)
        assertEquals(noCheck.adjustedDay, noPainCheck.adjustedDay)

        val stale = evaluateReadiness(ReadinessInput(well.copy(date = on.minusDays(1)), plan), config, on)
        assertEquals(ReadinessStatus.MISSING, stale.status)
    }

    @Test
    fun `neuobicajen umor bolest gubitak funkcije i sigurnosni signal zaustavljaju dan`() {
        val redCases =
            listOf(
                well.copy(unusualFatigue = true),
                well.copy(functionLoss = FunctionLoss.SIGNIFICANT),
                well.copy(newSymptoms = listOf(SafetySymptom.ACUTE_ILLNESS)),
                well.copy(newSymptoms = listOf(SafetySymptom.SHARP_PAIN)),
            )
        for (check in redCases) {
            val output = evaluateReadiness(ReadinessInput(check, day), config, on)
            assertEquals(ReadinessStatus.RED, output.status)
            assertTrue(ReasonCode.READINESS_RED in output.reasons)
            assertTrue(checkNotNull(output.adjustedDay).blocks.isEmpty())
        }
        val activeStop = ReadinessInput(plannedDay = day, safety = SafetyConstraints(hardStop = true))
        val output = evaluateReadiness(activeStop, config, on)
        assertTrue(ReasonCode.SAFETY_STOP in output.reasons)
        assertEquals(ReadinessStatus.RED, output.status)
    }

    @Test
    fun `AT10 dva teska od tri relevantna treninga daju samo predlog`() {
        val sessions =
            listOf(
                session(6, false, conditions.copy(templateDay = 3)),
                session(1, false, conditions.copy(templateDay = 2)),
                session(3, true),
            )
        val input = ReadinessInput(well, day, sessions, comparison = conditions)
        val output = evaluateReadiness(input, config, on)
        assertTrue(output.proposeReactiveDeload)
        assertTrue(ReasonCode.REACTIVE_DELOAD in output.reasons)
        assertEquals(day, output.adjustedDay)
        assertTrue(output.modifications.isEmpty())
        assertFalse(output.proposeTrainingMaxRevision)
    }

    @Test
    fun `prozor tolerancije uzima najnovije datume bez namerno smanjenih sesija`() {
        val sessions =
            listOf(
                session(8, false),
                session(1, false).copy(intentionallyModified = true),
                session(2, false),
                session(2, false),
                session(4, true),
                session(6, true),
                session(0, false),
                session(-1, false),
            )
        val input = ReadinessInput(well, day, sessions, comparison = conditions)
        assertFalse(evaluateReadiness(input, config, on).proposeReactiveDeload)
    }

    @Test
    fun `pad performansi se racuna samo uz isti kljuc i bez namernih promena`() {
        val movement = conditions.movements.single()
        val different =
            listOf(
                session(1, false, conditions.copy(templateDay = 2)),
                session(1, false, conditions.copy(templateVersion = "letnji_v1")),
                session(1, false, conditions.copy(movements = listOf(movement.copy(band = "crna")))),
                session(1, false, conditions.copy(movements = listOf(movement.copy(supportHeightCm = 61)))),
                session(1, false, conditions.copy(movements = listOf(movement.copy(tempo = "20X0")))),
                session(1, false).copy(intentionallyModified = true),
                session(1, false, null),
                session(0, false),
            )
        for (candidate in different) {
            val drop = candidate.copy(performanceRatio = 0.85, worseRir = true)
            val input = ReadinessInput(well, day, listOf(drop), comparison = conditions)
            val output = evaluateReadiness(input, config, on)
            assertEquals(ReadinessStatus.GREEN, output.status)
            assertFalse(output.proposeTrainingMaxRevision)
            assertEquals(day, output.adjustedDay)
        }
        assertNull(evaluateReadiness(ReadinessInput(well), config, on).adjustedDay)
    }

    @Test
    fun `promenu TM predlaze samo pad od najmanje deset procenata sa losijim RIR`() {
        val drop = session(1, false).copy(performanceRatio = 0.90, worseRir = true)
        val input = ReadinessInput(well, day, listOf(drop), comparison = conditions)
        val reduced = evaluateReadiness(input, config, on)
        assertTrue(reduced.proposeTrainingMaxRevision)
        assertTrue(ReasonCode.TM_TREND_DOWN in reduced.reasons)
        assertEquals(8, checkNotNull(reduced.adjustedDay).blocks.single().sets)
        for (candidate in listOf(drop.copy(worseRir = false), drop.copy(performanceRatio = 0.92))) {
            val mild = evaluateReadiness(input.copy(recentSessions = listOf(candidate)), config, on)
            assertFalse(mild.proposeTrainingMaxRevision)
            assertEquals(day, mild.adjustedDay)
        }
    }

    @Test
    fun `tri uzastopna dana teskog umora daju predlog ali stari izolovan unos ne`() {
        val days = (1..2).map { well.copy(date = on.minusDays(it.toLong()), fatigue = 4) }
        val input = ReadinessInput(well.copy(fatigue = 4), day, recentCheckIns = days)
        assertTrue(evaluateReadiness(input, config, on).proposeReactiveDeload)
        assertFalse(evaluateReadiness(input.copy(recentCheckIns = days.take(1)), config, on).proposeReactiveDeload)
        val three = days + well.copy(date = on.minusDays(3), fatigue = 4)
        assertTrue(
            evaluateReadiness(input.copy(checkIn = null, recentCheckIns = three), config, on).proposeReactiveDeload,
        )
    }

    @Test
    fun `jutarnji puls se koristi tek uz dovoljno pouzdanih merenja iz licne baze`() {
        val current = well.copy(restingHeartRate = 68, restingHeartRateReliable = true)
        val history =
            (1..7).map {
                current.copy(date = on.minusDays(it.toLong()), restingHeartRate = 58 + it)
            }
        val input = ReadinessInput(current, day, recentCheckIns = history)
        assertEquals(ReadinessStatus.YELLOW, evaluateReadiness(input, config, on).status)
        assertEquals(
            ReadinessStatus.GREEN,
            evaluateReadiness(input.copy(recentCheckIns = history.take(6)), config, on).status,
        )
        val unreliable = input.copy(checkIn = current.copy(restingHeartRateReliable = false))
        assertEquals(ReadinessStatus.GREEN, evaluateReadiness(unreliable, config, on).status)
        val duplicate = input.copy(recentCheckIns = history.take(6) + history.first())
        assertEquals(ReadinessStatus.GREEN, evaluateReadiness(duplicate, config, on).status)
    }

    @Test
    fun `redukcija cuva grupe i raspored rundi`() {
        val roundOffsets = JsonArray(List(5) { JsonPrimitive(it) })
        val emom =
            block(
                kind = BlockKind.EMOM,
                sets = 5,
                items = listOf(pull.copy(reps = null, repsScheme = listOf(10, 8, 6, 4, 2))),
            ).copy(
                emomIntervalSec = 60,
                label = "EMOM 60s × 5",
                meta = metaOf(MetaKeys.ROUND_OFFSETS to roundOffsets),
            )
        val wave =
            block(kind = BlockKind.TALAS, sets = 5, items = listOf(pull), position = 1)
                .copy(
                    meta =
                        metaOf(
                            MetaKeys.GROUPS to JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(3))),
                            MetaKeys.GROUP_REST_SEC to JsonArray(listOf(JsonPrimitive(100), JsonPrimitive(150))),
                        ),
                )
        val output = evaluateReadiness(ReadinessInput(well.copy(energy = 1, stress = 4), day(emom, wave)), config, on)
        val (afterEmom, afterWave) = checkNotNull(output.adjustedDay).blocks
        assertEquals("EMOM 60s × 4", afterEmom.label)
        assertEquals(60, afterEmom.emomIntervalSec)
        assertEquals(listOf(10, 8, 6, 4), afterEmom.items.single().repsScheme)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), afterEmom.meta.decode<List<Double>>(MetaKeys.ROUND_OFFSETS))
        assertEquals(listOf(2, 2), afterWave.meta.decode<List<Int>>(MetaKeys.GROUPS))
        assertEquals(listOf(100, 150), afterWave.meta.decode<List<Int>>(MetaKeys.GROUP_REST_SEC))
    }

    @Test
    fun `neispravan unos se odbija bez ocene spremnosti`() {
        assertThrows(EngineException::class.java) {
            evaluateReadiness(ReadinessInput(well.copy(energy = 0), day), config, on)
        }
    }

    private fun day(vararg blocks: GeneratedBlock): DraftDay =
        DraftDay(on, weekIndex = 2, weekKind = WeekKind.TRENING, dayType = DayType.UPPER, blocks = blocks.toList())

    private fun move(exercise: ExerciseCode): GeneratedItem =
        GeneratedItem(position = 0, exerciseCode = exercise, reps = 10, perLeg = false)

    private fun block(
        kind: BlockKind = BlockKind.RAVNE,
        sets: Int = 3,
        items: List<GeneratedItem>,
        position: Int = 0,
    ): GeneratedBlock =
        GeneratedBlock(position, kind, sets = sets, restKind = RestKind.FIKSNA, restSec = 90, items = items)

    private fun session(
        daysAgo: Long,
        wellTolerated: Boolean,
        key: SessionComparisonKey? = conditions,
    ): SessionTolerance = SessionTolerance(on.minusDays(daysAgo), toleratedWell = wellTolerated, comparison = key)
}
