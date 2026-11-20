package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.testing.Parity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@Parity
class LetnjiTemplateTest {
    private val fixture = ModelFixtureSupport.load("parity/templates/letnji.json").jsonObject

    private fun fixtureWeeks(key: String): List<TemplateWeek> =
        EngineJson.decodeFromJsonElement<List<TemplateWeek>>(fixture.getValue(key))

    @Test
    fun `Letnji je jednak TS sablonu (model i serijalizovan JSON)`() {
        assertEquals(fixtureWeeks("weeks"), LetnjiTemplate.weeks)
        val actual = EngineJson.parseToJsonElement(EngineJson.encodeToString(LetnjiTemplate.weeks))
        assertNull(ModelFixtureSupport.firstDifference(fixture.getValue("weeks"), actual))
    }

    @Test
    fun `varijanta bez apsolutnog zgiba je jednaka TS varijanti`() {
        assertEquals(fixtureWeeks("weeksWithoutAZ"), LetnjiTemplate.weeksWithoutAZ)
        val actual = EngineJson.parseToJsonElement(EngineJson.encodeToString(LetnjiTemplate.weeksWithoutAZ))
        assertNull(ModelFixtureSupport.firstDifference(fixture.getValue("weeksWithoutAZ"), actual))
    }

    @Test
    fun `metapodaci sablona i registar`() {
        assertEquals(fixture.getValue("id").jsonPrimitive.content, LetnjiTemplate.id.code)
        assertEquals(fixture.getValue("version").jsonPrimitive.content, LetnjiTemplate.version)
        assertEquals(Goal.IZGLED, LetnjiTemplate.goal)
        assertEquals(6, LetnjiTemplate.trainingWeeks)
        assertEquals((2..7).toList(), LetnjiTemplate.weeks.map { it.index })
        assertSame(LetnjiTemplate.weeks, Templates.getTemplate(TemplateId.LETNJI))
        assertSame(LetnjiTemplate, Templates.byVersion("letnji_v1"))
    }

    @Test
    fun `weeks se ne gradi iznova pri svakom pozivu`() {
        assertSame(LetnjiTemplate.weeks, LetnjiTemplate.weeks)
        assertSame(LetnjiTemplate.weeksWithoutAZ, LetnjiTemplate.weeksWithoutAZ)
        assertSame(Templates.getTemplate(TemplateId.LETNJI), Templates.getTemplate(TemplateId.LETNJI))
    }

    @Test
    fun `svaka nedelja ima 6 dana sa prioritetima iz PRD F3-4 i tezak dan prvi`() {
        for (w in LetnjiTemplate.weeks) {
            assertEquals((1..6).toList(), w.days.map { it.day }, "ned. ${w.index}")
            assertEquals(listOf(1, 1, 2, 4, 2, 3), w.days.map { it.priority }, "ned. ${w.index}")
            assertEquals("ceil", w.rounding)
            assertTrue(w.days[0].heavyGrip)
            assertTrue(w.days.drop(1).none { it.heavyGrip })
        }
    }

    @Test
    fun `ABS i HIIT placeholderi prate nedelju`() {
        for (w in LetnjiTemplate.weeks) {
            val levels = w.days.flatMap { it.blocks }.filter(::isPlaceholder)
            val abs = levels.filterIsInstance<BlockSpec.Abs>().map { it.level }.toSet()
            val hiit = levels.filterIsInstance<BlockSpec.Hiit>().map { it.level }.toSet()
            assertEquals(setOf(w.index - 1), abs, "ABS ned. ${w.index}")
            assertEquals(setOf(w.index / 2), hiit, "HIIT ned. ${w.index}")
        }
    }

    @Test
    fun `AZ je u teskom danu u svakoj nedelji`() {
        for (w in LetnjiTemplate.weeks) {
            assertTrue(
                w.days[0].blocks.any { b -> blockItems(b).any { it.exercise == ExerciseCode.APSOLUTNI_ZGIB } },
                "ned. ${w.index}",
            )
        }
    }
}
