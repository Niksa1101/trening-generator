package dev.trening.engine.elbow

import dev.trening.engine.calendar.addDays
import dev.trening.engine.calendar.weekdayIndex
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.catalog.isDipsFamily
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.VolumeQuery
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.setFormulas
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Golden
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Lakat politika (`elbowPolicyFactory`): parity vektori, ugovor i F7 PK provere na generisanim L0 danima. */
@Golden
class ElbowPolicyTest {
    // --- parity: policy.phasesFor / scheduleOptions / transformDay + minEmom

    private fun policyOf(i: JsonObject): ElbowPolicy {
        val input = EngineJson.decodeFromJsonElement(ElbowPolicyInput.serializer(), i.getValue("policyInput"))
        return elbowPolicyFactory(input, emptyList())
    }

    private fun policyVectors(prefix: String): List<JsonObject> =
        ElbowVectors.cases("policy").filter {
            it
                .getValue("name")
                .jsonPrimitive.content
                .startsWith(prefix)
        }

    private fun run(
        prefix: String,
        block: (JsonObject) -> kotlinx.serialization.json.JsonElement,
    ) = policyVectors(prefix).map { case ->
        org.junit.jupiter.api.DynamicTest.dynamicTest(case.getValue("name").jsonPrimitive.content) {
            val diffs = JsonComparator.differences(case.getValue("output"), block(case.getValue("input").jsonObject))
            assertTrue(diffs.isEmpty(), diffs.joinToString("; "))
        }
    }

    @TestFactory
    @Parity
    fun phasesForVectors() =
        run("policy.phasesFor") { i ->
            val week = EngineJson.decodeFromJsonElement(ElbowWeekContext.serializer(), i.getValue("week"))
            val out = policyOf(i).phasesFor(week, i.getValue("date").jsonPrimitive.content)
            if (out == null) JsonNull else EngineJson.encodeToJsonElement(ElbowPhases.serializer(), out)
        }

    @TestFactory
    @Parity
    fun scheduleOptionsVectors() =
        run("policy.scheduleOptions") { i ->
            val week = EngineJson.decodeFromJsonElement(ElbowWeekContext.serializer(), i.getValue("week"))
            val phases =
                i["phases"]
                    ?.takeIf {
                        it !is JsonNull
                    }?.let { EngineJson.decodeFromJsonElement(ElbowPhases.serializer(), it) }
            EngineJson.encodeToJsonElement(ElbowScheduleOptions.serializer(), policyOf(i).scheduleOptions(week, phases))
        }

    @TestFactory
    @Parity
    fun transformDayVectors() =
        run("policy.transformDay+minEmom") { i ->
            val ctx = EngineJson.decodeFromJsonElement(ElbowDayContext.serializer(), i.getValue("ctx"))
            val day = EngineJson.decodeFromJsonElement(TemplateDay.serializer(), i.getValue("day"))
            val policy = policyOf(i)
            JsonObject(
                mapOf(
                    "day" to EngineJson.encodeToJsonElement(TemplateDay.serializer(), policy.transformDay(day, ctx)),
                    "minEmomIntervalSec" to (policy.minEmomIntervalSec(ctx)?.let { JsonPrimitive(it) } ?: JsonNull),
                ),
            )
        }

    @Test
    fun `svi policy vektori su pokriveni`() {
        val covered = listOf("policy.phasesFor", "policy.scheduleOptions", "policy.transformDay+minEmom")
        val all = ElbowVectors.cases("policy")
        assertEquals(all.size, covered.sumOf { policyVectors(it).size })
    }

    // --- ugovor

    private val start = "2026-11-16"

    private fun week(
        kind: WeekKind = WeekKind.TRENING,
        weekStart: String = start,
    ) = ElbowWeekContext(TemplateId.LETNJI, 1, kind, 2, 0, weekStart)

    private fun dayCtx(phases: ElbowPhases) =
        ElbowDayContext(
            TemplateId.LETNJI,
            1,
            WeekKind.TRENING,
            2,
            0,
            start,
            start,
            ScheduleDay.PON,
            DayRole.UPPER,
            1,
            1,
            phases,
        )

    @Test
    fun `van lakat rezima je NO_ELBOW_POLICY`() {
        assertSame(NO_ELBOW_POLICY, elbowPolicyFactory(ElbowPolicyInput(elbowMode = false), emptyList()))
        assertSame(NO_ELBOW_POLICY, basicElbowPolicy(ElbowPolicyInput(elbowMode = false), emptyList()))
        assertFalse(NO_ELBOW_POLICY.enabled)
        val ctx = dayCtx(ElbowPhases(ElbowPhase.L0, DipsPhase.P0))
        assertNull(NO_ELBOW_POLICY.phasesFor(week(), start))
        assertEquals(ElbowScheduleOptions(), NO_ELBOW_POLICY.scheduleOptions(week(), null))
        assertNull(NO_ELBOW_POLICY.minEmomIntervalSec(ctx))
        assertSame(PartialModifiers.NONE, NO_ELBOW_POLICY.modifiers(ctx))
        val day = TemplateDay(DayRole.UPPER, 1, true, 1, "t", emptyList())
        assertSame(day, NO_ELBOW_POLICY.transformDay(day, ctx))
        assertNull(NO_ELBOW_POLICY.expandDay(ctx, emptyList()) { emptyList() })
    }

    @Test
    fun `bez kalendara i pocetka faze su iz istorije, a opcije rasporeda i minimalni EMOM prate fazu`() {
        val p =
            elbowPolicyFactory(
                ElbowPolicyInput(elbowMode = true),
                listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L3, start)),
            )
        assertTrue(p.enabled)
        assertEquals(ElbowPhases(ElbowPhase.L3, DipsPhase.P0), p.phasesFor(week(), start))
        assertEquals(ElbowPhases(ElbowPhase.L1, DipsPhase.P0), p.phasesFor(week(WeekKind.LAKAT_DELOAD), start))
        assertEquals(ElbowScheduleOptions(true), p.scheduleOptions(week(), ElbowPhases(ElbowPhase.L2, DipsPhase.P0)))
        assertEquals(ElbowScheduleOptions(), p.scheduleOptions(week(), ElbowPhases(ElbowPhase.L3, DipsPhase.P0)))
        assertEquals(ElbowScheduleOptions(), p.scheduleOptions(week(), null))
        assertEquals(60, p.minEmomIntervalSec(dayCtx(ElbowPhases(ElbowPhase.L1, DipsPhase.P0))))
        assertNull(p.minEmomIntervalSec(dayCtx(ElbowPhases(ElbowPhase.L2, DipsPhase.P0))))
        val sets = checkNotNull(p.modifiers(dayCtx(ElbowPhases(ElbowPhase.L3, DipsPhase.P0))).sets)
        assertEquals(9, sets(10, VolumeQuery(BlockKind.RAVNE, listOf(Pattern.VUCA), listOf(ExerciseCode.ZGIB))))
        // Samo kalendar (bez pocetka): sidro je prva ne-test nedelja ili 7 dana posle prve.
        val calOnly =
            elbowPolicyFactory(
                ElbowPolicyInput(elbowMode = true, calendar = listOf(ProjectionWeek(start, WeekKind.TEST))),
                emptyList(),
            )
        assertEquals(ElbowPhases(ElbowPhase.L0, DipsPhase.P0), calOnly.phasesFor(week(), start))
        val later =
            elbowPolicyFactory(
                ElbowPolicyInput(
                    elbowMode = true,
                    calendar =
                        listOf(
                            ProjectionWeek(start, WeekKind.TEST),
                            ProjectionWeek(addDays(start, 7), WeekKind.TRENING),
                        ),
                ),
                emptyList(),
            )
        assertEquals(ElbowPhases(ElbowPhase.L0, DipsPhase.P0), later.phasesFor(week(), addDays(start, 7)))
    }

    @Test
    fun `osnovna politika ne menja plan, lakat deload je najvise L1`() {
        val p =
            basicElbowPolicy(
                ElbowPolicyInput(elbowMode = true),
                listOf(PhaseHistoryEntry.Dips(DipsPhase.P2, start), PhaseHistoryEntry.Elbow(ElbowPhase.L3, start)),
            )
        assertEquals(ElbowPhases(ElbowPhase.L3, DipsPhase.P2), p.phasesFor(week(), start))
        assertEquals(ElbowPhases(ElbowPhase.L1, DipsPhase.P2), p.phasesFor(week(WeekKind.LAKAT_DELOAD), start))
        val ctx = dayCtx(ElbowPhases(ElbowPhase.L0, DipsPhase.P0))
        assertEquals(ElbowScheduleOptions(), p.scheduleOptions(week(), null))
        assertNull(p.minEmomIntervalSec(ctx))
        assertSame(PartialModifiers.NONE, p.modifiers(ctx))
        val day = TemplateDay(DayRole.UPPER, 1, true, 1, "t", listOf(BlockSpec.Tekst(text = "x")))
        assertSame(day, p.transformDay(day, ctx))
        assertNull(p.expandDay(ctx, day.blocks) { emptyList() })
    }

    @Test
    fun `zamene i zabrane u transformDay - heavyGrip se skida, blokovi bez AZ i MAX ostaju`() {
        val p = elbowPolicyFactory(ElbowPolicyInput(elbowMode = true, trainingStart = start), emptyList())
        val ctx = dayCtx(ElbowPhases(ElbowPhase.L0, DipsPhase.P0))
        val day =
            TemplateDay(
                DayRole.UPPER,
                1,
                true,
                1,
                "t",
                listOf(
                    BlockSpec.Ravne(2, ItemSpec(ExerciseCode.APSOLUTNI_ZGIB, max = true), RestSpec.Fiksna(150)),
                    BlockSpec.Ravne(5, ItemSpec(ExerciseCode.PROPADANJE, pct = 0.6), RestSpec.Fiksna(300)),
                    BlockSpec.Ravne(5, ItemSpec(ExerciseCode.ZGIB, pct = 0.6), RestSpec.Minimalna),
                ),
            )
        val out = p.transformDay(day, ctx)
        assertFalse(out.heavyGrip)
        assertEquals(2, out.blocks.size)
        assertEquals(ExerciseCode.ZADRZAJ_GORE_PROPADANJE, (out.blocks[0] as BlockSpec.Ravne).item.exercise)
        assertEquals(RestSpec.Do(60), (out.blocks[1] as BlockSpec.Ravne).rest)
    }

    // --- F7 PK na generisanim danima (skelet generatora + prava politika)

    private fun cycleInput(
        template: String,
        phases: String = "L0P0",
    ): CycleInput =
        EngineJson.decodeFromJsonElement(
            CycleInput.serializer(),
            Fixtures.jsonObject("parity/cycle-$template-elbow-$phases-default-golden.json").getValue("input"),
        )

    private fun GeneratedDay.items(): List<GeneratedItem> = blocks.flatMap { it.items }

    private fun isPull(e: ExerciseCode): Boolean = getExercise(e).pattern == Pattern.VUCA

    private val templates = listOf("zimski", "beast", "letnji")

    private fun planFor(template: String): List<GeneratedDay> = ElbowDayHarness.trainingDays(cycleInput(template))

    private val forbiddenInL0 =
        setOf(
            ExerciseCode.APSOLUTNI_ZGIB,
            ExerciseCode.CHIN_UP,
            ExerciseCode.AUSTRALIJSKI_CHIN_UP,
            ExerciseCode.SKULLCRUSHER,
            ExerciseCode.BURPI,
            ExerciseCode.BURPI_SA_SKLEKOM,
        )

    @Test
    fun `F7 PK L0 dani - vuca do 60 posto, nema AZ, MAX, top, myo, chin-up, skullcrusher, EMOM najmanje 60 s`() {
        for (t in templates) {
            val l0 = planFor(t).filter { it.elbowPhase == ElbowPhase.L0 && it.dayType != DayType.ODMOR }
            assertTrue(l0.size > 3, "$t: malo L0 dana")
            for (d in l0) {
                for (b in d.blocks) {
                    assertTrue(b.kind != BlockKind.MYO, "$t ${d.date}: myo")
                    if (b.kind ==
                        BlockKind.EMOM
                    ) {
                        assertTrue((b.emomIntervalSec ?: 0) >= 60, "$t ${d.date}: EMOM ${b.emomIntervalSec}")
                    }
                    if (b.kind == BlockKind.TOP_BACKOFF) {
                        assertTrue(
                            b.meta["elbowNoTop"] != null || b.meta["deHeavy"] != null,
                            "$t ${d.date}: top serija",
                        )
                    }
                    b.meta.setFormulas.orEmpty().values.flatten().forEach { f ->
                        if (f.base in
                            setOf(TestCode.Z, TestCode.Zs, TestCode.N, TestCode.A)
                        ) {
                            assertTrue(f.pct <= 0.6, "$t ${d.date}: ${f.base} ${f.pct}")
                        }
                    }
                    for (i in b.items) {
                        assertFalse(i.exerciseCode in forbiddenInL0, "$t ${d.date}: ${i.exerciseCode}")
                        assertTrue(i.note != "MAX" && i.note?.contains("do otkaza") != true, "$t ${d.date}: ${i.note}")
                        val pct = i.pct
                        if (isPull(i.exerciseCode) &&
                            pct != null
                        ) {
                            assertTrue(pct <= 0.6, "$t ${d.date}: ${i.exerciseCode} $pct")
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `F7 PK nema dva dana vuce zaredom, najvise 3 dana vuce nedeljno`() {
        for (t in templates) {
            val plan = planFor(t)
            val pullDays = plan.filter { d -> d.items().any { isPull(it.exerciseCode) } }
            pullDays.zipWithNext().forEach { (a, b) ->
                assertTrue(addDays(a.date, 1) != b.date, "$t: vuca ${a.date}, ${b.date}")
            }
            pullDays.groupBy { it.weekIndex }.forEach { (w, days) ->
                assertTrue(days.size <= 3, "$t: nedelja $w ima ${days.size} dana vuce")
            }
        }
    }

    @Test
    fun `F7 PK P0 nema propadanja, ali su zamene vidljive`() {
        for (t in templates) {
            val p0 = planFor(t).filter { it.dipsPhase == DipsPhase.P0 && it.dayType != DayType.ODMOR }
            assertTrue(p0.size > 3, "$t: malo P0 dana")
            val items = p0.flatMap { it.items() }
            assertTrue(items.none { isDipsFamily(it.exerciseCode) }, "$t: propadanje u P0")
            assertTrue(
                items.any { i ->
                    i.substitutedFrom?.let(::isDipsFamily) == true
                },
                "$t: nema zamena za propadanje",
            )
        }
    }

    @Test
    fun `MAXXING u L0 i P0 nema penalty serija, BH ni propadanja`() {
        val plan = planFor("zimski")
        val l0 = plan.filter { it.elbowPhase == ElbowPhase.L0 && it.dipsPhase == DipsPhase.P0 }
        assertTrue(l0.any { it.dayType != DayType.ODMOR })
        for (b in l0.flatMap { it.blocks }) {
            assertTrue(b.kind != BlockKind.PENALTY && b.kind != BlockKind.MYO)
            assertTrue(
                b.meta["holds"]
                    ?.jsonObject
                    ?.get("code")
                    ?.jsonPrimitive
                    ?.content != HoldCode.BH.code,
            )
        }
        assertTrue(l0.flatMap { it.items() }.none { isDipsFamily(it.exerciseCode) })
    }

    @Test
    fun `slot 3 je u L0-L2 samo EMOM`() {
        for (t in templates) {
            val third =
                planFor(t).filter { d ->
                    d.elbowPhase != null && d.elbowPhase <= ElbowPhase.L2 && d.dayType == DayType.UPPER &&
                        weekdayIndex(d.date) == 5 && d.weekKind == WeekKind.TRENING
                }
            assertTrue(third.isNotEmpty(), "$t: nema slota 3")
            for (d in third) {
                val kinds =
                    d.blocks.map { it.kind }.filter {
                        it != BlockKind.ABS && it != BlockKind.HIIT &&
                            it != BlockKind.TEKST
                    }
                assertTrue(kinds.isNotEmpty() && kinds.all { it == BlockKind.EMOM }, "$t ${d.date}: $kinds")
            }
        }
    }

    @Test
    fun `lakat deload se ubacuje posle svake 3 trening nedelje, L1 je najvise, sablon pauzira`() {
        for (t in templates) {
            val plan = planFor(t)
            val weeks = plan.groupBy { it.weekIndex }.toSortedMap()
            val lakat = weeks.filterValues { d -> d.first().weekKind == WeekKind.LAKAT_DELOAD }
            assertTrue(lakat.isNotEmpty(), "$t: nema lakat deload nedelje")
            for ((w, days) in lakat) {
                val next = checkNotNull(weeks[w + 1]).first()
                assertEquals(WeekKind.TRENING, next.weekKind)
                assertEquals(days.first().templateWeek, next.templateWeek)
                val before = weeks.filter { (k, v) -> k < w && v.first().weekKind == WeekKind.TRENING }
                assertEquals(0, before.size % 3)
                days.forEach { assertTrue(it.elbowPhase == ElbowPhase.L0 || it.elbowPhase == ElbowPhase.L1) }
            }
        }
    }

    @Test
    fun `faze napreduju po projekciji, a posle L4 plafon vuce je 100 posto`() {
        val plan = ElbowDayHarness.trainingDays(cycleInput("zimski", "L4P4"))
        val l4 = plan.filter { it.elbowPhase == ElbowPhase.L4 && it.weekKind == WeekKind.TRENING }
        assertTrue(l4.isNotEmpty())
        // L4 od pocetka: AZ je zabranjen (nema AZ u planu do kraja L4 min. trajanja), plafon vuce raste 85 -> 100.
        val pulls = l4.flatMap { it.items() }.filter { isPull(it.exerciseCode) && it.pct != null }
        assertTrue(pulls.all { checkNotNull(it.pct) <= 1.0 })
        // Bez lakat deload nedelja (L1 pauza): faze samo rastu.
        val progression =
            ElbowDayHarness
                .trainingDays(cycleInput("letnji", "L2P1"))
                .filter { it.weekKind == WeekKind.TRENING }
                .mapNotNull { it.elbowPhase }
                .distinct()
        assertEquals(progression.sorted(), progression)
        assertTrue(progression.size >= 2, "faze: $progression")
    }

    @Test
    fun `tolerisana doza - ukupno po treningu ne pada ispod granice do punog plana`() {
        val input =
            EngineJson.decodeFromJsonElement(
                CycleInput.serializer(),
                Fixtures.jsonObject("parity/cycle-extra-zimski-elbow-l4p4-tolerated.json").getValue("input"),
            )
        val tolerated = checkNotNull(input.tolerated)
        assertEquals(listOf(ToleratedVolume(ExerciseCode.PROPADANJE, 8, 40)), tolerated)
        val without = ElbowDayHarness.trainingDays(input.copy(tolerated = null))
        val withTol = ElbowDayHarness.trainingDays(input)

        fun total(days: List<GeneratedDay>) =
            days.filter { it.dayType != DayType.ODMOR }.sumOf { dayVolumes(it.blocks)[ExerciseCode.PROPADANJE] ?: 0 }
        assertTrue(total(withTol) >= total(without))
    }

    @Test
    fun `determinizam - isti ulaz daje isti plan`() {
        val input = cycleInput("letnji", "L2P1")
        assertEquals(ElbowDayHarness.trainingDays(input), ElbowDayHarness.trainingDays(input))
    }

    @Test
    fun `maxevi bez P ne sprecavaju plan (P0 od S)`() {
        val input =
            EngineJson.decodeFromJsonElement(
                CycleInput.serializer(),
                Fixtures.jsonObject("parity/cycle-extra-zimski-elbow-no-p.json").getValue("input"),
            )
        val plan = ElbowDayHarness.trainingDays(input)
        assertTrue(plan.size > 30)
        assertTrue(plan.flatMap { it.items() }.none { it.baseCode == TestCode.P || it.baseCode == TestCode.Ps })
    }
}
