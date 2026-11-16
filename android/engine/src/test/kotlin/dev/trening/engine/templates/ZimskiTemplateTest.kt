package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class ZimskiTemplateTest {
    private val fixture = ModelFixtureSupport.load("parity/templates/zimski.json").jsonObject

    private fun encode(weeks: List<TemplateWeek>): JsonElement =
        EngineJson.encodeToJsonElement(ListSerializer(TemplateWeek.serializer()), weeks)

    @Test
    @Tag("parity")
    fun `serijalizovane nedelje jednake su TS fixture-u`() {
        assertNull(ModelFixtureSupport.firstDifference(fixture.getValue("weeks"), encode(ZimskiTemplate.weeks)))
    }

    @Test
    @Tag("parity")
    fun `varijanta bez apsolutnog zgiba jednaka je TS fixture-u`() {
        val diff =
            ModelFixtureSupport.firstDifference(
                fixture.getValue("weeksWithoutAZ"),
                encode(ZimskiTemplate.weeksWithoutAZ),
            )
        assertNull(diff)
    }

    @Test
    fun `metapodaci sablona i registar`() {
        assertEquals(fixture.getValue("id").jsonPrimitive.content, ZimskiTemplate.id.code)
        assertEquals(fixture.getValue("version").jsonPrimitive.content, ZimskiTemplate.version)
        assertEquals(fixture.getValue("goal").jsonPrimitive.content, ZimskiTemplate.goal.code)
        assertEquals(fixture.getValue("trainingWeeks").jsonPrimitive.int, ZimskiTemplate.trainingWeeks)
        assertEquals(Goal.MAX, ZimskiTemplate.goal)
        assertSame(ZimskiTemplate, Templates.byVersion("zimski_maxxing_v2"))
        assertSame(ZimskiTemplate, Templates.definition(TemplateId.ZIMSKI))
        assertEquals(ZimskiTemplate.weeks, Templates.getTemplate(TemplateId.ZIMSKI))
        assertEquals((2..7).toList(), ZimskiTemplate.weeks.map { it.index })
        assertEquals(
            listOf("adaptation", "adaptation", "endurance", "endurance", "maxxing", "maxxing"),
            ZimskiTemplate.weeks.map { it.phase },
        )
    }

    @Test
    fun `zimski_design_v1 se ne razresava`() {
        assertThrows(dev.trening.engine.model.EngineException::class.java) { Templates.byVersion("zimski_design_v1") }
    }

    @Test
    fun `weeks i weeksWithoutAZ se prave jednom`() {
        assertSame(ZimskiTemplate.weeks, ZimskiTemplate.weeks)
        assertSame(ZimskiTemplate.weeksWithoutAZ, ZimskiTemplate.weeksWithoutAZ)
    }

    @Test
    fun `struktura dana, prioriteti i najtezi hvat`() {
        for (w in ZimskiTemplate.weeks) {
            assertEquals(6, w.days.size, "ned. ${w.index}")
            assertEquals(listOf(1, 2, 3, 4, 5, 6), w.days.map { it.day })
            assertEquals(
                listOf(DayRole.UPPER, DayRole.NOGE, DayRole.UPPER, DayRole.UPPER, DayRole.NOGE, DayRole.UPPER),
                w.days.map { it.role },
            )
            assertEquals(listOf(1, 1, 4, 2, 2, 3), w.days.map { it.priority })
            for (d in w.days) assertEquals(hasHeavyGrip(d.blocks), d.heavyGrip)
        }
    }

    @Test
    fun `MAXXING sadrzi top serije, TH i BH, penalty i kruzni EMOM sa opadajucim krugovima`() {
        val maxxing = ZimskiTemplate.weeks.filter { it.phase == "maxxing" }
        for (w in maxxing) {
            val blocks = w.days.flatMap { it.blocks }
            assertEquals(2, blocks.filterIsInstance<BlockSpec.ThBh>().size)
            assertEquals(1, blocks.filterIsInstance<BlockSpec.Penalty>().size)
            val circuit = blocks.filterIsInstance<BlockSpec.Emom>().single { it.roundOffsets != null }
            assertEquals(circuit.rounds, circuit.roundOffsets?.size)
        }
    }

    @Test
    fun `Zimski nema apsolutni zgib i ABS HIIT je placeholder`() {
        val items = ZimskiTemplate.weeks.flatMap { w -> w.days.flatMap { d -> d.blocks.flatMap(::blockItems) } }
        assertFalse(items.any { it.exercise == ExerciseCode.APSOLUTNI_ZGIB })
        val hiit = ZimskiTemplate.weeks.flatMap { w -> w.days.flatMap { it.blocks } }.filterIsInstance<BlockSpec.Hiit>()
        assertEquals(12, hiit.size)
        assertTrue(hiit.all(::isPlaceholder))
    }
}
