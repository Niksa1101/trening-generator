package dev.trening.engine.validation

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlock
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.injury.InjuryInput
import dev.trening.engine.injury.PhaseCaps
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.injury.evaluateInjury
import dev.trening.engine.injury.relativeToStoredPhases
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.PeakMeta
import dev.trening.engine.model.PeakSource
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SetFormula
import dev.trening.engine.model.TalasRest
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.metaOf
import dev.trening.engine.model.peak
import dev.trening.engine.model.repetitions
import dev.trening.engine.model.schemeUsesSets
import dev.trening.engine.model.setFormulas
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.testing.Property
import dev.trening.engine.testing.Slow
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.ShrinkingMode
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.roundToInt

@OptIn(ExperimentalKotest::class)
class ValidatePlanTest {
    private val date = LocalDate.of(2026, 11, 17)
    private val config = RuleConfigs.current

    private fun draft(vararg blocks: GeneratedBlock) =
        PlanDraft(
            listOf(
                DraftDay(
                    date = date,
                    weekIndex = 1,
                    weekKind = WeekKind.TRENING,
                    dayType = DayType.UPPER,
                    blocks = blocks.toList(),
                ),
            ),
        )

    private fun block(
        kind: BlockKind,
        item: GeneratedItem,
        sets: Int = 4,
        position: Int = 0,
    ) = GeneratedBlock(
        position = position,
        kind = kind,
        sets = sets,
        restKind = if (kind == BlockKind.EMOM) RestKind.EMOM else RestKind.FIKSNA,
        restSec = if (kind == BlockKind.EMOM) null else 30,
        emomIntervalSec = if (kind == BlockKind.EMOM) 45 else null,
        items = listOf(item),
    )

    private fun pull(
        base: Int,
        reps: Int = base,
        position: Int = 0,
    ) = GeneratedItem(
        position = position,
        exerciseCode = ExerciseCode.AUSTRALIJSKI_ZGIB,
        baseCode = TestCode.A,
        baseValue = base,
        pct = 0.9,
        plannedPct = 0.9,
        reps = reps,
        perLeg = false,
    )

    @Test
    fun `regional stop removes hanging abs in wrist and shoulder cases`() {
        val hanging = listOf(ExerciseCode.TOES_TO_BAR, ExerciseCode.PODIZANJE_NOGU_VIS)
        val safe = ExerciseCode.CUCANJ
        val items = (hanging + safe).mapIndexed { i, exercise -> pull(20, 4, i).copy(exerciseCode = exercise) }
        val input = draft(block(BlockKind.ABS, items.first()).copy(items = items))
        for (region in listOf(BodyRegion.WRIST, BodyRegion.SHOULDER)) {
            val constraints =
                evaluateInjury(
                    InjuryInput(
                        region = region,
                        status = InjuryStatus.ACTIVE,
                        symptoms = listOf(SafetySymptom.TINGLING),
                    ),
                    config,
                    date,
                ).constraints
            hanging.forEach { assertTrue(constraints.forbids(it, BlockKind.ABS), "$region / $it") }
            assertFalse(constraints.forbids(safe, BlockKind.ABS))
            val result =
                validatePlan(input, constraints, config)
                    .draft.days
                    .single()
                    .blocks
                    .single()
            assertEquals(listOf(safe), result.items.map { it.exerciseCode })
        }
    }

    @Test
    fun `session stop removes every item including unaffected work`() {
        val constraints =
            evaluateInjury(
                InjuryInput(
                    region = BodyRegion.WRIST,
                    status = InjuryStatus.ACTIVE,
                    symptoms = listOf(SafetySymptom.CHEST_PAIN),
                ),
                config,
                date,
            ).constraints
        val hang = block(BlockKind.ABS, pull(20, 4).copy(exerciseCode = ExerciseCode.TOES_TO_BAR))
        val safe = block(BlockKind.RAVNE, pull(20, 4).copy(exerciseCode = ExerciseCode.CUCANJ), position = 1)
        assertTrue(
            validatePlan(draft(hang, safe), constraints, config)
                .draft.days
                .single()
                .blocks
                .isEmpty(),
        )
    }

    @Test
    fun `generated wave and EMOM keep independent set percentages`() {
        val exercise = ExerciseCode.ZGIB
        val maxes = maxTable(mapOf(TestCode.Z to 20))
        val specs =
            listOf(
                BlockSpec.Talas(listOf(1, 1), listOf(0.4, 0.5), listOf(ItemSpec(exercise)), TalasRest(5)),
                BlockSpec.Emom(90, 2, listOf(ItemSpec(exercise, pct = 0.4)), roundOffsets = listOf(0.0, 0.1)),
            )
        for (spec in specs) {
            val source = expandBlock(spec, maxes)
            val formulas = source.meta.setFormulas?.getValue("0")
            assertEquals(listOf(8, 10), source.items.single().repsScheme)
            val unrestricted = validatePlan(draft(source), SafetyConstraints(), config)
            val unchanged =
                unrestricted.draft.days
                    .single()
                    .blocks
                    .single()
            assertEquals(listOf(8, 10), unchanged.items.single().repsScheme)
            assertEquals(formulas, unchanged.meta.setFormulas?.getValue("0"))

            val limits = SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.45))
            val restricted = validatePlan(draft(source), limits, config)
            val corrected =
                restricted.draft.days
                    .single()
                    .blocks
                    .single()
            assertEquals(listOf(8, 9), corrected.items.single().repsScheme)
            assertEquals(
                listOf(0.4, 0.45),
                corrected.meta.setFormulas
                    ?.getValue("0")
                    ?.map { it.pct },
            )
            assertEquals(
                formulas?.map { it.plannedPct },
                corrected.meta.setFormulas
                    ?.getValue("0")
                    ?.map { it.plannedPct },
            )
            assertTrue(
                restricted.modifications.any {
                    it.before?.repsScheme == listOf(8, 10) &&
                        it.after?.repsScheme == listOf(8, 9)
                },
            )
            assertEquals(restricted.draft, validatePlan(restricted.draft, limits, config).draft)
        }
    }

    @Test
    fun `AT05 L0 strictest cap beats tolerated volume and zero is omitted`() {
        val constraints =
            SafetyConstraints(
                elbowPhase = ElbowPhase.L0,
                dipsPhase = DipsPhase.P0,
                tolerated =
                    listOf(
                        ToleratedVolume(
                            ExerciseCode.AUSTRALIJSKI_ZGIB,
                            repsPerSet = 100,
                            totalPerSession = 1000,
                        ),
                    ),
                phaseCaps = PhaseCaps(pullPct = 0.25, pullVolumeFactor = 0.5),
            )
        val out = validatePlan(draft(block(BlockKind.RAVNE, pull(20))), constraints, config)
        val result =
            out.draft.days
                .single()
                .blocks
                .single()
        assertEquals(2, result.sets)
        assertEquals(5, result.items.single().reps)
        assertEquals(0.25, result.items.single().pct)
        assertEquals(3, out.modifications.size)
        val zero = validatePlan(draft(block(BlockKind.RAVNE, pull(1))), constraints, config)
        assertTrue(
            zero.draft.days
                .single()
                .blocks
                .isEmpty(),
        )
        assertTrue(zero.modifications.any { it.reason == ReasonCode.DOSE_ZERO_OMITTED })
    }

    @Test
    fun `relative volume factor does not lose a set to float error`() {
        // Faktori faza u desetinama, pa je ocekivani broj serija tacan celobrojni racun.
        val mismatches = mutableListOf<String>()
        for (stored in ElbowPhase.entries) {
            for (current in ElbowPhase.entries.filter { it < stored }) {
                val from = elbowParams(stored).volume
                val to = elbowParams(current).volume
                val limits =
                    SafetyConstraints(
                        phaseCaps = PhaseCaps(pullVolumeFactor = to.vuca, pushVolumeFactor = to.potisak),
                    ).relativeToStoredPhases(stored, null)
                val cases =
                    listOf(
                        Triple(ExerciseCode.AUSTRALIJSKI_ZGIB, to.vuca, from.vuca),
                        Triple(ExerciseCode.USKI_SKLEK, to.potisak, from.potisak),
                    )
                for ((exercise, after, before) in cases) {
                    for (sets in 2..60) {
                        val source = block(BlockKind.RAVNE, pull(20, 5).copy(exerciseCode = exercise), sets)
                        val result =
                            validatePlan(draft(source), limits, config)
                                .draft.days
                                .single()
                                .blocks
                                .single()
                        val expected = sets * (after * 10).roundToInt() / (before * 10).roundToInt()
                        if (result.sets != expected) {
                            mismatches += "$stored->$current $exercise $sets: ${result.sets} != $expected"
                        }
                    }
                }
            }
        }
        assertEquals(emptyList<String>(), mismatches)
    }

    @Test
    fun `AT19 floors fractional cap and removes zero`() {
        val c = SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.3))
        assertEquals(
            1,
            validatePlan(draft(block(BlockKind.RAVNE, pull(5))), c, config)
                .draft.days
                .single()
                .blocks
                .single()
                .items
                .single()
                .reps,
        )
        assertTrue(
            validatePlan(draft(block(BlockKind.RAVNE, pull(2))), c, config)
                .draft.days
                .single()
                .blocks
                .isEmpty(),
        )
    }

    @Test
    fun `P cap beats push cap and rest factor is not applied twice`() {
        val dips =
            GeneratedItem(
                position = 0,
                exerciseCode = ExerciseCode.PROPADANJE,
                baseCode = TestCode.Ps,
                baseValue = 20,
                pct = 0.9,
                reps = 18,
                perLeg = false,
            )
        val c =
            SafetyConstraints(
                dipsPhase = DipsPhase.P4,
                phaseCaps =
                    PhaseCaps(
                        pushPct = 0.5,
                        dipsPct = 0.3,
                        pushVolumeFactor = 0.75,
                        restFactor = 1.5,
                    ),
            )
        val out = validatePlan(draft(block(BlockKind.RAVNE, dips)), c, config)
        val result =
            out.draft.days
                .single()
                .blocks
                .single()
        assertEquals(3, result.sets)
        assertEquals(45, result.restSec)
        assertEquals(0.3, result.items.single().pct)
        assertEquals(6, result.items.single().reps)
    }

    @Test
    fun `rest factor extends pull push and standalone P blocks but not legs or core`() {
        fun rested(
            position: Int,
            item: GeneratedItem,
        ) = block(BlockKind.RAVNE, item, position = position).copy(restSec = 60)

        val hold =
            GeneratedItem(
                position = 0,
                exerciseCode = ExerciseCode.ZADRZAJ_GORE_PROPADANJE,
                durationSec = 20,
                perLeg = false,
            )
        val input =
            draft(
                rested(0, pull(20, 5).copy(exerciseCode = ExerciseCode.CUCANJ)),
                rested(1, pull(20, 5)),
                rested(2, pull(20, 5).copy(exerciseCode = ExerciseCode.USKI_SKLEK)),
                rested(3, hold),
                rested(4, pull(20, 5).copy(exerciseCode = ExerciseCode.TOES_TO_BAR)),
            )
        val out = validatePlan(input, SafetyConstraints(phaseCaps = PhaseCaps(restFactor = 1.5)), config)
        assertEquals(
            listOf(60, 90, 90, 90, 60),
            out.draft.days
                .single()
                .blocks
                .map { it.restSec },
        )
        assertEquals(listOf(1, 2, 3), out.modifications.map { it.target.blockIndex })
    }

    @Test
    fun `AT28 catches forbidden movement in HIIT ABS active rest and superset`() {
        val c =
            SafetyConstraints(
                restrictions =
                    listOf(
                        Restriction(
                            RestrictionKind.FORBID_EXERCISE,
                            exercise = ExerciseCode.AUSTRALIJSKI_ZGIB,
                        ),
                    ),
            )
        for (kind in listOf(BlockKind.HIIT, BlockKind.ABS, BlockKind.ACTIVE_REST, BlockKind.SUPERSET)) {
            val out = validatePlan(draft(block(kind, pull(12))), c, config)
            assertTrue(
                out.draft.days
                    .single()
                    .blocks
                    .isEmpty(),
                kind.code,
            )
            assertTrue(out.modifications.any { it.reason == ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK }, kind.code)
        }
    }

    @Test
    fun `T038 constraints extend rest and forbid a hidden catalog movement`() {
        val c =
            evaluateInjury(
                InjuryInput(
                    region = BodyRegion.ELBOW,
                    status = InjuryStatus.ACTIVE,
                    elbowPhase = ElbowPhase.L0,
                    dipsPhase = DipsPhase.P0,
                    cycleStart = date.minusDays(16),
                ),
                config,
                date,
            ).constraints
        assertTrue(c.forbids(ExerciseCode.CHIN_UP, BlockKind.HIIT))
        val safe = block(BlockKind.EMOM, pull(20)).copy(emomIntervalSec = 30)
        val forbidden = block(BlockKind.HIIT, pull(10).copy(exerciseCode = ExerciseCode.CHIN_UP), position = 1)
        val out = validatePlan(draft(safe, forbidden), c, config)
        assertEquals(
            1,
            out.draft.days
                .single()
                .blocks.size,
        )
        assertTrue(
            out.draft.days
                .single()
                .blocks
                .single()
                .emomIntervalSec
                ?.let { it >= 60 } == true,
        )
    }

    @Test
    fun `complex is dropped as a whole and total cap spans blocks`() {
        val allowed = pull(50, 10)
        val forbidden = allowed.copy(position = 1, exerciseCode = ExerciseCode.CHIN_UP)
        val c =
            SafetyConstraints(
                restrictions =
                    listOf(
                        Restriction(RestrictionKind.FORBID_EXERCISE, exercise = ExerciseCode.CHIN_UP),
                        Restriction(
                            RestrictionKind.LIMIT_TOTAL_PER_SESSION,
                            exercise = ExerciseCode.AUSTRALIJSKI_ZGIB,
                            limit = 50,
                        ),
                    ),
            )
        val complex = block(BlockKind.KOMPLEKS, allowed).copy(items = listOf(allowed, forbidden))
        val out =
            validatePlan(
                draft(
                    complex,
                    block(BlockKind.RAVNE, allowed, position = 1),
                    block(BlockKind.RAVNE, allowed, position = 2),
                ),
                c,
                config,
            )
        assertEquals(
            listOf(1, 2),
            out.draft.days
                .single()
                .blocks
                .map { it.position },
        )
        assertTrue(
            out.draft.days
                .single()
                .blocks
                .sumOf { b -> b.items.sumOf { b.repetitions(it) } } <= 50,
        )
    }

    @Test
    fun `third changing pass is assessment required and omitted`() {
        val input = draft(block(BlockKind.RAVNE, pull(20)))
        val out =
            validateToFixedPoint(input, config) { current ->
                val day = current.days.single()
                val b = day.blocks.single()
                val nextBlock = b.copy(restSec = checkNotNull(b.restSec) + 1)
                ValidationPass(
                    current.copy(
                        days = listOf(day.copy(blocks = listOf(nextBlock))),
                    ),
                )
            }
        assertTrue(
            out.draft.days
                .single()
                .blocks
                .isEmpty(),
        )
        assertEquals(ValidatorVerdict.ASSESSMENT_REQUIRED, out.verdicts.single().verdict)
        assertEquals(ReasonCode.VALIDATOR_NO_SAFE_SOLUTION, out.modifications.single().reason)
    }

    @Test
    fun `pyramid rebuilt and descending stays nonincreasing`() {
        val scheme = listOf(1, 2, 3, 4, 3, 2, 1)
        val item = pull(20).copy(reps = null, repsScheme = scheme)
        val c = SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.15))
        val pyramid =
            validatePlan(draft(block(BlockKind.PIRAMIDA_PUNA, item, sets = scheme.size)), c, config)
                .draft.days
                .single()
                .blocks
                .single()
        assertEquals(listOf(1, 2, 3, 2, 1), pyramid.items.single().repsScheme)
        assertEquals(5, pyramid.sets)
        val descendingItem =
            validatePlan(draft(block(BlockKind.SILAZNE, item.copy(repsScheme = listOf(5, 4, 3, 2)))), c, config)
                .draft.days
                .single()
                .blocks
                .single()
                .items
                .single()
        val descending = checkNotNull(descendingItem.repsScheme)
        assertEquals(descending.sortedDescending(), descending)
        assertTrue(descending.all { it <= 3 })
    }

    @Test
    fun `scheme metadata and EMOM offsets follow reduced sets`() {
        val source = pull(20).copy(reps = null, repsScheme = listOf(1, 2, 3, 2, 1))
        val peak = PeakMeta(value = 3, source = PeakSource.FIXED)
        val formulas = mapOf("0" to List(5) { SetFormula(TestCode.A, 20, 0.9, 0.9) })
        val serializer = MapSerializer(String.serializer(), ListSerializer(SetFormula.serializer()))
        val meta =
            metaOf(
                MetaKeys.PEAK to EngineJson.encodeToJsonElement(PeakMeta.serializer(), peak),
                MetaKeys.SET_FORMULAS to EngineJson.encodeToJsonElement(serializer, formulas),
            )
        val c = SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.1, pullVolumeFactor = 0.8))
        val pyramid =
            validatePlan(draft(block(BlockKind.PIRAMIDA_PUNA, source, sets = 5).copy(meta = meta)), c, config)
                .draft.days
                .single()
                .blocks
                .single()
        assertEquals(listOf(1, 2, 1), pyramid.items.single().repsScheme)
        assertEquals(2, pyramid.meta.peak?.value)
        assertEquals(
            3,
            pyramid.meta.setFormulas
                ?.get("0")
                ?.size,
        )
        assertTrue(
            pyramid.meta.setFormulas
                ?.get("0")
                ?.first()
                ?.pct
                ?.let { it <= 0.05 } == true,
        )

        val offsets = metaOf(MetaKeys.ROUND_OFFSETS to JsonArray(List(5) { JsonPrimitive(it) }))
        val emom =
            validatePlan(draft(block(BlockKind.EMOM, source, sets = 5).copy(meta = offsets)), c, config)
                .draft.days
                .single()
                .blocks
                .single()
        assertEquals(4, emom.sets)
        assertEquals(4, (emom.meta[MetaKeys.ROUND_OFFSETS] as JsonArray).size)
    }

    @Test
    fun `weekly pull-day cap and unknown base cannot leak a dose`() {
        val b = block(BlockKind.RAVNE, pull(20))
        val first = draft(b).days.single()
        val week = PlanDraft(listOf(first, first.copy(date = date.plusDays(1))))
        val capped = validatePlan(week, SafetyConstraints(phaseCaps = PhaseCaps(maxPullDays = 1)), config)
        assertEquals(
            1,
            capped.draft.days
                .first()
                .blocks.size,
        )
        assertTrue(
            capped.draft.days
                .last()
                .blocks
                .isEmpty(),
        )

        val unknown = pull(20).copy(baseValue = null)
        val out =
            validatePlan(
                draft(block(BlockKind.KOMPLEKS, unknown)),
                SafetyConstraints(phaseCaps = PhaseCaps(pullPct = 0.4)),
                config,
            )
        assertTrue(
            out.draft.days
                .single()
                .blocks
                .isEmpty(),
        )
        assertEquals(ValidatorVerdict.ASSESSMENT_REQUIRED, out.verdicts.first().verdict)
    }

    @Property
    @Test
    fun `fixed seed 1000 cases over all phase combinations bases and block kinds`() = generatedCases(1_000)

    @Property
    @Slow
    @Test
    fun `fixed seed slow 10000 cases`() = generatedCases(10_000)

    private fun generatedCases(count: Int) {
        val kinds = BlockKind.entries
        val phases = ElbowPhase.entries.flatMap { l -> DipsPhase.entries.map { p -> l to p } }
        val constraints =
            phases.associateWith { (l, p) ->
                evaluateInjury(
                    InjuryInput(
                        region = BodyRegion.ELBOW,
                        status = InjuryStatus.ACTIVE,
                        elbowPhase = l,
                        dipsPhase = p,
                        cycleStart = date.minusDays(16),
                    ),
                    config,
                    date,
                ).constraints
            }
        var iteration = 0
        runBlocking {
            // Stable case indices cover every phase pair and block kind; shrinking would shift those indices.
            checkAll(
                PropTestConfig(seed = 39_2026L, iterations = count, shrinkingMode = ShrinkingMode.Off),
                Arb.int(0..5),
                Arb.int(0..500),
                Arb.int(0..10),
                Arb.int(0..200),
            ) { lowBase, highBase, repsPerSet, totalPerSession ->
                val i = iteration++
                val pair = phases[i % phases.size]
                val kind = kinds[(i / phases.size) % kinds.size]
                val base = if (i % 2 == 0) lowBase else highBase
                val reps = maxOf(1, base)
                val sourceItem = pull(base, reps)
                val sourceScheme =
                    when (kind) {
                        BlockKind.PIRAMIDA_PUNA, BlockKind.EMOM -> listOf(1, 2, 3, 2, 1)
                        BlockKind.PIRAMIDA_SILAZNA -> listOf(3, 2, 1)
                        BlockKind.LESTVICA, BlockKind.JR, BlockKind.LADDER -> listOf(1, 2, 3)
                        BlockKind.SILAZNE, BlockKind.TH_BH -> listOf(5, 4, 3, 2, 1)
                        BlockKind.TOP_BACKOFF -> listOf(5, 4, 4, 3, 3)
                        else -> null
                    }
                val source =
                    if (sourceScheme ==
                        null
                    ) {
                        sourceItem
                    } else {
                        sourceItem.copy(reps = null, repsScheme = sourceScheme)
                    }
                val sets = if (kind.schemeUsesSets) sourceScheme?.size ?: 5 else 3
                val b = block(kind, source, sets)
                val input =
                    draft(
                        if (kind == BlockKind.TEKST ||
                            kind == BlockKind.TEST
                        ) {
                            b.copy(items = emptyList())
                        } else {
                            b
                        },
                    )
                val c =
                    constraints.getValue(pair).copy(
                        tolerated =
                            listOf(
                                ToleratedVolume(
                                    ExerciseCode.AUSTRALIJSKI_ZGIB,
                                    repsPerSet = repsPerSet,
                                    totalPerSession = totalPerSession,
                                ),
                            ),
                    )
                val out = validatePlan(input, c, this@ValidatePlanTest.config)
                assertEquals(out, validatePlan(input, c, this@ValidatePlanTest.config), "determinism case $i")
                assertEquals(
                    (1..out.modifications.size).toList(),
                    out.modifications.map { it.seq },
                    "sequence case $i",
                )
                for (result in out.draft.days
                    .single()
                    .blocks) {
                    assertTrue((result.sets ?: 1) > 0, "sets case $i")
                    assertTrue((result.restSec ?: 0) >= 0, "rest case $i")
                    assertTrue((result.emomIntervalSec ?: 0) >= 0, "EMOM case $i")
                    if (result.kind ==
                        BlockKind.EMOM
                    ) {
                        assertTrue((result.emomIntervalSec ?: 0) >= 60 || pair.first > ElbowPhase.L2)
                    }
                    for (item in result.items) {
                        assertFalse(c.forbids(item.exerciseCode, result.kind), "forbidden case $i")
                        assertTrue(dosePositive(item), "dose case $i")
                        val limits = itemLimits(item, c)
                        val cap = limits.pct?.let { floor(it * base).toInt() }
                        if (cap != null) {
                            assertTrue((item.reps ?: item.repsScheme?.maxOrNull() ?: 0) <= cap, "cap case $i")
                        }
                        limits.repsPerSet?.let { ceiling ->
                            assertTrue((item.reps ?: item.repsScheme?.maxOrNull() ?: 0) <= ceiling, "per-set case $i")
                        }
                        limits.totalPerSession?.let { ceiling ->
                            assertTrue(result.repetitions(item) <= ceiling, "total case $i")
                        }
                        if (result.kind.schemeUsesSets && item.repsScheme != null) {
                            assertEquals(result.sets, item.repsScheme?.size, "scheme structure case $i")
                        }
                        if (result.kind in DESCENDING_KINDS && item.repsScheme != null) {
                            assertEquals(item.repsScheme.sortedDescending(), item.repsScheme, "descending case $i")
                        }
                        assertTrue((item.pct ?: 0.0) <= (source.pct ?: 0.0), "pct increase case $i")
                        item.reps?.let { assertTrue(it <= (source.reps ?: it), "rep increase case $i") }
                        item.repsScheme?.zip(source.repsScheme.orEmpty())?.forEach { (after, before) ->
                            assertTrue(after <= before, "scheme increase case $i")
                        }
                    }
                }
                if (i < phases.size * kinds.size) {
                    assertEquals(pair, phases[i % phases.size])
                    assertEquals(kind, kinds[(i / phases.size) % kinds.size])
                }
            }
        }
        assertEquals(count, iteration)
    }
}
