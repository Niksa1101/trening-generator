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
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class BeastTemplateTest {
    private val fixture = ModelFixtureSupport.load("parity/templates/beast.json").jsonObject

    private fun encode(weeks: List<TemplateWeek>): JsonElement =
        EngineJson.encodeToJsonElement(ListSerializer(TemplateWeek.serializer()), weeks)

    @Test
    @Tag("parity")
    fun `serijalizovane nedelje jednake su TS fixture-u`() {
        assertNull(ModelFixtureSupport.firstDifference(fixture.getValue("weeks"), encode(BeastTemplate.weeks)))
    }

    @Test
    @Tag("parity")
    fun `varijanta bez apsolutnog zgiba jednaka je TS fixture-u`() {
        val diff =
            ModelFixtureSupport.firstDifference(
                fixture.getValue("weeksWithoutAZ"),
                encode(BeastTemplate.weeksWithoutAZ),
            )
        assertNull(diff)
    }

    @Test
    fun `metapodaci sablona i registar`() {
        assertEquals(fixture.getValue("id").jsonPrimitive.content, BeastTemplate.id.code)
        assertEquals(fixture.getValue("version").jsonPrimitive.content, BeastTemplate.version)
        assertEquals(fixture.getValue("goal").jsonPrimitive.content, BeastTemplate.goal.code)
        assertEquals(fixture.getValue("trainingWeeks").jsonPrimitive.int, BeastTemplate.trainingWeeks)
        assertEquals(Goal.IZDRZLJIVOST, BeastTemplate.goal)
        assertSame(BeastTemplate, Templates.byVersion("beast_v1"))
        assertSame(BeastTemplate, Templates.definition(TemplateId.BEAST))
        assertEquals(BeastTemplate.weeks, Templates.getTemplate(TemplateId.BEAST))
        assertEquals(7, BeastTemplate.weeks.size)
        assertEquals((2..8).toList(), BeastTemplate.weeks.map { it.index })
    }

    @Test
    fun `weeks i weeksWithoutAZ se prave jednom`() {
        assertSame(BeastTemplate.weeks, BeastTemplate.weeks)
        assertSame(BeastTemplate.weeksWithoutAZ, BeastTemplate.weeksWithoutAZ)
    }

    @Test
    fun `struktura dana, prioriteti i najtezi hvat`() {
        for (w in BeastTemplate.weeks) {
            val days = w.days
            assertEquals(if (w.index <= 3) 5 else 6, days.size, "ned. ${w.index}")
            assertEquals(days.sortedBy { it.day }, days)
            val uppers = days.filter { it.role == DayRole.UPPER }
            assertEquals((1..uppers.size).toList(), uppers.map { it.priority }, "ned. ${w.index}")
            // Dan 1 (AZ lestvica / talas) nosi najtezi hvat, nogu dani nikad.
            assertTrue(days.first().heavyGrip)
            assertTrue(days.filter { it.role == DayRole.NOGE }.none { it.heavyGrip })
            for (d in days) assertEquals(hasHeavyGrip(d.blocks), d.heavyGrip)
        }
    }

    @Test
    fun `ABS placeholder ima nivo nedelja - 1 najvise 6`() {
        val levels =
            BeastTemplate.weeks.associate { w ->
                w.index to
                    w.days
                        .flatMap { it.blocks }
                        .filterIsInstance<BlockSpec.Abs>()
                        .map { it.level }
                        .toSet()
            }
        assertEquals(setOf(1), levels.getValue(2))
        assertEquals(setOf(5), levels.getValue(6))
        assertEquals(setOf(6), levels.getValue(7))
        assertEquals(setOf(6), levels.getValue(8))
    }

    @Test
    fun `bez AZ nema apsolutnog zgiba`() {
        val items = BeastTemplate.weeksWithoutAZ.flatMap { w -> w.days.flatMap { d -> d.blocks.flatMap(::blockItems) } }
        assertFalse(items.any { it.exercise == ExerciseCode.APSOLUTNI_ZGIB })
        assertTrue(BeastTemplate.weeksWithoutAZ.all { it.days.isNotEmpty() })
    }
}
