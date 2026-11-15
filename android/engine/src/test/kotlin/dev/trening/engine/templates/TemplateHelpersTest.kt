package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedPeak
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.metaOf
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port `web/tests/engine/template-helpers.test.ts`: najtezi hvat (PRD F3.4) i varijanta bez AZ (PRD F2.5). */
class TemplateHelpersTest {
    private val rest: RestSpec = RestSpec.Fiksna(180)
    private val az = ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, pct = 0.4)
    private val p = ItemSpec(exercise = ExerciseCode.PROPADANJE, pct = 0.4)
    private val s = ItemSpec(exercise = ExerciseCode.SKLEK, pct = 0.3)

    @Test
    fun `blockItems vraca stavke po vrsti bloka`() {
        assertEquals(emptyList<ItemSpec>(), blockItems(BlockSpec.Tekst("x")))
        assertEquals(emptyList<ItemSpec>(), blockItems(BlockSpec.ActiveRest("dovoljno")))
        assertEquals(
            listOf(ItemSpec(exercise = ExerciseCode.CUCANJ)),
            blockItems(BlockSpec.ActiveRest("x", exercise = ExerciseCode.CUCANJ, scheme = listOf(3, 2, 1))),
        )
        val top = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs, pct = 0.9)
        assertEquals(1, blockItems(BlockSpec.TopBackoff(top = top, backoff = listOf(0.8), rest = rest)).size)
        assertEquals(listOf(p, s), blockItems(BlockSpec.Penalty(0.5, 0.3, item = p, penalty = s, rest = rest)))
        assertEquals(listOf(p), blockItems(BlockSpec.Ravne(3, p, rest)))
        assertEquals(listOf(p, s), blockItems(BlockSpec.Kruzni(2, listOf(p, s))))
        assertEquals(emptyList<ItemSpec>(), blockItems(BlockSpec.Abs(0, 0, emptyList())))
        assertEquals(listOf(p), blockItems(BlockSpec.Hiit(1, 2, listOf(p))))
    }

    private fun ravne(
        base: TestCode,
        pct: Double,
    ): BlockSpec = BlockSpec.Ravne(3, ItemSpec(exercise = ExerciseCode.ZGIB, base = base, pct = pct), rest)

    @Test
    fun `isHeavyGripBlock - top 80 posto Zs i Ps da, Z ili ispod 80 ne`() {
        assertTrue(isHeavyGripBlock(ravne(TestCode.Zs, 0.8)))
        assertTrue(isHeavyGripBlock(ravne(TestCode.Ps, 0.95)))
        assertFalse(isHeavyGripBlock(ravne(TestCode.Zs, 0.75)))
        assertFalse(isHeavyGripBlock(ravne(TestCode.Z, 0.9)))
    }

    @Test
    fun `isHeavyGripBlock - myo, MAX, lestvica do otkaza, penalty i AZ`() {
        val zgibZs = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs)
        assertTrue(isHeavyGripBlock(BlockSpec.Myo(pcts = listOf(0.7), tail = listOf(3), item = zgibZs)))
        assertTrue(isHeavyGripBlock(BlockSpec.Penalty(0.5, 0.3, item = p, penalty = s, rest = rest)))
        assertTrue(isHeavyGripBlock(BlockSpec.Ravne(2, ItemSpec(exercise = ExerciseCode.ZGIB, max = true), rest)))
        val zgib = listOf(ItemSpec(exercise = ExerciseCode.ZGIB))
        assertTrue(isHeavyGripBlock(BlockSpec.Lestvica(ToFailure(true), items = zgib, rest = rest)))
        assertFalse(isHeavyGripBlock(BlockSpec.Lestvica(FixedPeak(6), items = zgib, rest = rest)))
        assertFalse(isHeavyGripBlock(BlockSpec.Lestvica(PctPeak(0.5), items = zgib, rest = rest)))
        assertTrue(hasHeavyGrip(listOf(BlockSpec.Superset(6, listOf(az, p), rest))))
        assertFalse(hasHeavyGrip(listOf(BlockSpec.Tekst("x"))))
    }

    @Test
    fun `templateDay izvodi heavyGrip iz blokova`() {
        val d = templateDay(DayRole.UPPER, 1, 1, "x", listOf(BlockSpec.Ravne(1, s, ACTIVE_REST)))
        assertEquals(DayRole.UPPER, d.role)
        assertEquals(1, d.priority)
        assertEquals(1, d.day)
        assertFalse(d.heavyGrip)
        assertEquals(ACTIVE_REST, RestSpec.ActiveRest())
    }

    @Test
    fun `withoutAZBlock - blok bez AZ ostaje isti objekat`() {
        val b: BlockSpec = BlockSpec.Superset(6, listOf(p, s), rest)
        assertSame(b, withoutAZBlock(b))
    }

    @Test
    fun `withoutAZBlock - superset samo sa AZ nestaje, sa jednom vezbom postaje ravne (meta ostaje)`() {
        assertNull(withoutAZBlock(BlockSpec.Superset(3, listOf(az), rest)))
        val meta = metaOf("x" to JsonPrimitive(1))
        val reduced = withoutAZBlock(BlockSpec.Superset(6, listOf(az, p), rest, label = "l", meta = meta))
        assertEquals(BlockSpec.Ravne(6, p, rest, meta = meta), reduced)
    }

    @Test
    fun `withoutAZBlock - kompleks sa 2+ preostale vezbe ostaje kompleks`() {
        assertEquals(
            BlockSpec.Kompleks(6, listOf(p, s), rest),
            withoutAZBlock(BlockSpec.Kompleks(6, listOf(az, p, s), rest)),
        )
        assertEquals(
            BlockSpec.Superset(6, listOf(p, s), rest, label = "l"),
            withoutAZBlock(BlockSpec.Superset(6, listOf(az, p, s), rest, label = "l")),
        )
        assertNull(withoutAZBlock(BlockSpec.Kompleks(6, listOf(az), rest)))
        assertEquals(
            BlockSpec.Ravne(6, s, rest),
            withoutAZBlock(BlockSpec.Kompleks(6, listOf(az, s), rest)),
        )
    }

    @Test
    fun `withoutAZBlock - EMOM, ravne i ostali blokovi`() {
        assertNull(withoutAZBlock(BlockSpec.Emom(120, 5, listOf(az))))
        assertEquals(BlockSpec.Emom(120, 5, listOf(p)), withoutAZBlock(BlockSpec.Emom(120, 5, listOf(az, p))))
        assertNull(withoutAZBlock(BlockSpec.Ravne(2, az, rest)))
        assertNull(withoutAZBlock(BlockSpec.TopBackoff(top = az, backoff = listOf(0.8), rest = rest)))
        assertEquals(BlockSpec.Kruzni(2, listOf(p)), withoutAZBlock(BlockSpec.Kruzni(2, listOf(az, p))))
        assertNull(withoutAZBlock(BlockSpec.Kruzni(2, listOf(az))))
        val talas =
            BlockSpec.Talas(
                listOf(1),
                listOf(0.2),
                listOf(az, p),
                dev.trening.engine.model
                    .TalasRest(5),
            )
        assertEquals(talas.copy(items = listOf(p)), withoutAZBlock(talas))
        val peak = PctPeak(0.4)
        assertEquals(
            BlockSpec.PiramidaSilazna(peak, listOf(p), rest),
            withoutAZBlock(BlockSpec.PiramidaSilazna(peak, listOf(az, p), rest)),
        )
        assertEquals(
            BlockSpec.PiramidaPuna(peak, listOf(p), rest),
            withoutAZBlock(BlockSpec.PiramidaPuna(peak, listOf(az, p), rest)),
        )
        assertEquals(
            BlockSpec.Lestvica(peak, items = listOf(p), rest = rest),
            withoutAZBlock(BlockSpec.Lestvica(peak, items = listOf(az, p), rest = rest)),
        )
        assertNull(withoutAZBlock(BlockSpec.Lestvica(peak, items = listOf(az), rest = rest)))
    }

    @Test
    fun `withoutAZDay i withoutAZ preracunavaju heavyGrip`() {
        val day =
            TemplateDay(
                role = DayRole.UPPER,
                priority = 1,
                heavyGrip = true,
                day = 1,
                title = "d",
                blocks = listOf(BlockSpec.Ravne(2, az, rest), BlockSpec.Ravne(3, s, rest)),
            )
        val out = withoutAZDay(day)
        assertEquals(listOf(BlockSpec.Ravne(3, s, rest)), out.blocks)
        assertFalse(out.heavyGrip)
        val weeks = withoutAZ(listOf(TemplateWeek(index = 2, phase = "x", days = listOf(day))))
        assertEquals(listOf(out), weeks.single().days)
    }
}
