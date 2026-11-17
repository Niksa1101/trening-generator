package dev.trening.data.db

import dev.trening.data.db.converter.UnknownEnumCodeException
import dev.trening.data.db.mapper.AdjustmentTarget
import dev.trening.data.db.mapper.Basis
import dev.trening.data.db.mapper.DayModifications
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.mapper.afterDose
import dev.trening.data.db.mapper.beforeDose
import dev.trening.data.db.mapper.fallbackDayRole
import dev.trening.data.db.mapper.toAdjustment
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.mapper.toGeneratedItem
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Dose
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import kotlinx.serialization.SerializationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate

class PlanMappersTest {
    private val day = LocalDate.parse("2026-11-16")

    private fun mod(
        seq: Int,
        target: ItemRef,
        scope: Scope = Scope.SESSION,
        before: Dose? = Dose(sets = 4, pct = 0.7),
        after: Dose? = Dose(sets = 3, pct = 0.65, loadG = 2500, exercise = ExerciseCode.ZGIB),
    ) = Modification(
        seq = seq,
        stage = PipelineStage.READINESS,
        reason = ReasonCode.USER_REDUCE,
        source = RuleRef("rules-2026.11-v1", "readiness.yellowSets"),
        target = target,
        before = before,
        after = after,
        scope = scope,
        requiresConfirmation = false,
        action = AdjustmentAction.REDUCE_SETS,
        args = mapOf("sets" to "1"),
    )

    @Test
    fun `procenat je u basis points i tacno se vraca`() {
        assertEquals(6000, Basis.toBp(0.6))
        assertEquals(4250, Basis.toBp(0.425))
        assertEquals(10500, Basis.toBp(1.05))
        assertEquals(0.6, Basis.toPct(6000))
        for (bp in 0..20_000) assertEquals(bp, Basis.toBp(Basis.toPct(bp)))
        // Svaki procenat sa najviše 4 decimale vraća se isti.
        for (bp in 0..20_000) {
            val decimal = bp.toString().padStart(5, '0')
            val parsed = "${decimal.dropLast(4)}.${decimal.takeLast(4)}".toDouble()
            assertEquals(parsed, Basis.toPct(Basis.toBp(parsed)))
        }
    }

    @Test
    fun `uloga dana bez slot mappera prati tip dana`() {
        assertEquals(TrainingDayRole.TEST, fallbackDayRole(DayType.TEST))
        assertEquals(TrainingDayRole.REST, fallbackDayRole(DayType.ODMOR))
        assertEquals(TrainingDayRole.STRENGTH_CONTROL, fallbackDayRole(DayType.UPPER))
        assertEquals(TrainingDayRole.STRENGTH_CONTROL, fallbackDayRole(DayType.NOGE))
    }

    @Test
    fun `provenance_json vraca Modification bez gubitka`() {
        val mods =
            listOf(
                mod(2, ItemRef(date = day, blockIndex = 0, itemIndex = 1, setIndex = 2)),
                mod(1, ItemRef(date = day), before = null, after = null),
            )
        val json = PlanJson.encodeProvenance(mods)
        assertEquals(mods, PlanJson.decodeProvenance(json))
        // DB 3.5: ključ je `reasonCode`, procenat je u basis points.
        assertEquals(true, json.contains("\"reasonCode\":\"user_reduce\""))
        assertEquals(true, json.contains("\"pctBp\":6500"))
        assertEquals("[]", PlanJson.encodeProvenance(emptyList()))
    }

    @Test
    fun `citanje snimljenog JSON-a je blago, pisanje strogo (D121)`() {
        val withExtra =
            PlanJson
                .encodeProvenance(
                    listOf(mod(1, ItemRef(date = day))),
                ).replace("\"seq\":1", "\"seq\":1,\"futureField\":7")
        assertEquals(1, PlanJson.decodeProvenance(withExtra).single().seq)
        assertThrows(SerializationException::class.java) {
            EngineJson.decodeFromString(
                kotlinx.serialization.builtins.ListSerializer(
                    dev.trening.data.db.mapper.ProvenanceEntry
                        .serializer(),
                ),
                withExtra,
            )
        }
        assertEquals(listOf(3, 2), PlanJson.decodeInts("[3,2]"))
        assertEquals(
            listOf(ReasonCode.USER_REDUCE),
            PlanJson.decodeReasons(PlanJson.encodeReasons(listOf(ReasonCode.USER_REDUCE))),
        )
    }

    @Test
    fun `izmene se razvrstavaju na dan, blok i stavku`() {
        val dayMod = mod(1, ItemRef(date = day))
        val blockMod = mod(2, ItemRef(date = day, blockIndex = 1))
        val itemMod = mod(3, ItemRef(date = day, blockIndex = 1, itemIndex = 0))
        val otherDay = mod(4, ItemRef(date = day.plusDays(1)))
        val weekLevel = mod(5, ItemRef(weekIndex = 0), scope = Scope.WEEK)
        val routed = DayModifications.of(listOf(itemMod, otherDay, weekLevel, blockMod, dayMod), day)
        assertEquals(listOf(dayMod), routed.day)
        assertEquals(listOf(blockMod), routed.forBlock(1))
        assertEquals(listOf(itemMod), routed.forItem(1, 0))
        assertEquals(emptyList<Modification>(), routed.forBlock(0))
        assertEquals(emptyList<Modification>(), DayModifications.EMPTY.day)
    }

    @Test
    fun `Modification u plan_adjustment bira najuzi opseg i cuva dozu u gramima i bp`() {
        val target = AdjustmentTarget(sessionId = 7, planItemId = 11)
        val now = Instant.parse("2026-11-16T07:00:00Z")

        fun scopeOf(ref: ItemRef) = mod(1, ref).toAdjustment(target, now).scope

        assertEquals(AdjustmentScope.SET, scopeOf(ItemRef(date = day, blockIndex = 0, itemIndex = 0, setIndex = 1)))
        assertEquals(AdjustmentScope.ITEM, scopeOf(ItemRef(date = day, blockIndex = 0, itemIndex = 0)))
        assertEquals(AdjustmentScope.BLOCK, scopeOf(ItemRef(date = day, blockIndex = 0)))
        assertEquals(AdjustmentScope.SESSION, scopeOf(ItemRef(date = day)))
        assertEquals(AdjustmentScope.CYCLE, mod(1, ItemRef(), scope = Scope.CYCLE).toAdjustment(target, now).scope)

        val entity =
            mod(
                1,
                ItemRef(date = day, blockIndex = 0, itemIndex = 0, setIndex = 1),
            ).toAdjustment(target, now, "2 serije manje")
        assertEquals(7L, entity.sessionId)
        assertEquals(11L, entity.planItemId)
        assertEquals(1, entity.setIndex)
        assertEquals(AdjustmentAction.REDUCE_SETS, entity.action)
        assertEquals(ChangeSource.ENGINE, entity.source)
        assertEquals("2 serije manje", entity.explanation)
        assertEquals(Dose(sets = 4, pct = 0.7), entity.beforeDose())
        assertEquals(Dose(sets = 3, pct = 0.65, loadG = 2500, exercise = ExerciseCode.ZGIB), entity.afterDose())
        assertEquals(true, entity.afterJson.orEmpty().contains("\"loadG\":2500"))
        // `after_json` null = uklonjeno.
        assertNull(mod(1, ItemRef(date = day), after = null).toAdjustment(target, now).afterJson)
    }

    @Test
    fun `legacy stavka se vraca nepromenjena, v2 atributi se cuvaju`() {
        val legacy =
            GeneratedItem(
                position = 0,
                exerciseCode = ExerciseCode.ZGIB,
                baseCode = TestCode.Z,
                baseValue = 12,
                pct = 0.6,
                plannedPct = 0.65,
                repsScheme = listOf(5, 4, 3),
                perLeg = false,
                note = "n",
            )
        val entity = legacy.toEntity(planBlockId = 1)
        assertEquals("std", entity.variantCode)
        assertEquals(ItemRole.MAIN, entity.role)
        assertEquals(6000, entity.pctBp)
        assertEquals(6500, entity.plannedPctBp)
        assertEquals("[5,4,3]", entity.repsSchemeJson)
        assertEquals(legacy, entity.toGeneratedItem())

        val v2 =
            legacy.copy(
                repsScheme = null,
                reps = 8,
                variantCode = "wide",
                role = ItemRole.ACCESSORY,
                unilateral = true,
                loadG = 2500,
                supportHeightCm = 30,
                tempo = "3-1-1-0",
                targetRir = 2,
                repRangeMin = 8,
                repRangeMax = 12,
                rehabSubstitution = true,
                substitutedFrom = ExerciseCode.PROPADANJE,
            )
        assertEquals(v2, v2.toEntity(planBlockId = 1).toGeneratedItem())
    }

    @Test
    fun `nepoznat kod vezbe u bazi baca izuzetak`() {
        val entity = GeneratedItem(position = 0, exerciseCode = ExerciseCode.ZGIB, reps = 5, perLeg = false).toEntity(1)
        assertThrows(
            UnknownEnumCodeException::class.java,
        ) { entity.copy(exerciseCode = "nepoznata_vezba").toGeneratedItem() }
    }
}
