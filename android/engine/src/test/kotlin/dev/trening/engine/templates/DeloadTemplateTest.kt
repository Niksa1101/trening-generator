package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.testing.Parity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

@Parity
class DeloadTemplateTest {
    private val byTemplate =
        ModelFixtureSupport
            .load(
                "parity/templates/deload.json",
            ).jsonObject
            .getValue("byTemplate")
            .jsonObject

    private fun fixture(
        id: TemplateId,
        key: String,
    ): JsonElement = byTemplate.getValue(id.code).jsonObject.getValue(key)

    @Test
    fun `deload je jednak TS fixture-u za svaki sablon (model i serijalizovan JSON)`() {
        for (id in TemplateId.entries) {
            val expected = EngineJson.decodeFromJsonElement<List<TemplateWeek>>(fixture(id, "weeks"))
            assertEquals(expected, DeloadTemplate.weeks(id), id.code)
            val actual = EngineJson.parseToJsonElement(EngineJson.encodeToString(DeloadTemplate.weeks(id)))
            assertNull(ModelFixtureSupport.firstDifference(fixture(id, "weeks"), actual), id.code)
        }
    }

    @Test
    fun `varijanta bez apsolutnog zgiba je jednaka TS varijanti`() {
        for (id in TemplateId.entries) {
            val expected = EngineJson.decodeFromJsonElement<List<TemplateWeek>>(fixture(id, "weeksWithoutAZ"))
            assertEquals(expected, withoutAZ(DeloadTemplate.weeks(id)), id.code)
        }
    }

    @Test
    fun `registar vraca deload i ne gradi ga iznova`() {
        for (id in TemplateId.entries) {
            assertSame(DeloadTemplate.weeks(id), Templates.getDeload(id))
            assertSame(Templates.getDeload(id), Templates.getDeload(id))
        }
    }

    @Test
    fun `dve nedelje sa 4 dana treninga (Sistem 9-2 do 9-3)`() {
        for (id in TemplateId.entries) {
            val weeks = Templates.getDeload(id)
            assertEquals(listOf(1, 2), weeks.map { it.index })
            assertEquals(listOf(listOf(1, 2, 4, 6), listOf(1, 2, 4, 5)), weeks.map { w -> w.days.map { it.day } })
            assertTrue(weeks.all { it.days[0].heavyGrip })
        }
    }

    @Test
    fun `prilagodjavanja po sablonu (Sistem 9-4)`() {
        fun setsOf(
            id: TemplateId,
            week: Int,
            day: Int,
            block: Int,
        ): Int = (Templates.getDeload(id)[week - 1].days[day].blocks[block] as BlockSpec.Ravne).sets

        // D1 deload 1: po 3 serije (Beast 2); D8: 3 serije (Zimski 4).
        assertEquals(3, setsOf(TemplateId.LETNJI, 1, 0, 1))
        assertEquals(2, setsOf(TemplateId.BEAST, 1, 0, 1))
        assertEquals(3, setsOf(TemplateId.LETNJI, 2, 0, 1))
        assertEquals(4, setsOf(TemplateId.ZIMSKI, 2, 0, 1))
        val beastLegs = Templates.getDeload(TemplateId.BEAST)[1].days[1].blocks
        val letnjiLegs = Templates.getDeload(TemplateId.LETNJI)[1].days[1].blocks
        assertEquals(letnjiLegs.size + 1, beastLegs.size)
        assertTrue(beastLegs.any { it is BlockSpec.Emom })
    }
}
