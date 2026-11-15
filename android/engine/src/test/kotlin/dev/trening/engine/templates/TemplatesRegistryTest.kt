package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ModelFixtureSupport
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.blockKind
import dev.trening.engine.model.isPlaceholder
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class TemplatesRegistryTest {
    private val registry = ModelFixtureSupport.load("parity/templates/registry.json").jsonObject

    @Test
    fun `registar razresava svaki id do placeholder objekta`() {
        assertSame(ZimskiTemplate, Templates.definition(TemplateId.ZIMSKI))
        assertSame(BeastTemplate, Templates.definition(TemplateId.BEAST))
        assertSame(LetnjiTemplate, Templates.definition(TemplateId.LETNJI))
        assertEquals(TemplateId.entries.toSet(), Templates.all.map { it.id }.toSet())
        assertEquals(listOf(TemplateId.ZIMSKI, TemplateId.BEAST, TemplateId.LETNJI), Templates.all.map { it.id })
        assertSame(DeloadTemplate, Templates.deload)
        assertSame(TestWeekTemplate, Templates.testWeek)
    }

    @Test
    fun `cilj, broj nedelja i verzije kao u TS registru`() {
        val byGoal = registry.getValue("TEMPLATE_BY_GOAL").jsonObject
        for ((goal, tpl) in byGoal) {
            assertEquals(tpl.jsonPrimitive.content, Templates.forGoal(Goal.entries.first { it.code == goal }).code)
        }
        assertEquals(Goal.entries.size, byGoal.size)
        val weeks = registry.getValue("TRAINING_WEEKS").jsonObject
        for ((tpl, n) in weeks) {
            assertEquals(
                n.jsonPrimitive.int,
                Templates.trainingWeeks.getValue(TemplateId.entries.first { it.code == tpl }),
            )
        }
        val versions = registry.getValue("TEMPLATE_VERSION").jsonObject
        for ((tpl, v) in versions) {
            assertEquals(
                v.jsonPrimitive.content,
                Templates.versions.getValue(TemplateId.entries.first { it.code == tpl }),
            )
        }
        assertEquals(TemplateId.ZIMSKI, Templates.forGoal(Goal.MAX))
    }

    @Test
    fun `byVersion razresava verzije, nepoznata je unknown_template`() {
        assertSame(LetnjiTemplate, Templates.byVersion("letnji_v1"))
        assertSame(BeastTemplate, Templates.byVersion("beast_v1"))
        assertSame(ZimskiTemplate, Templates.byVersion("zimski_maxxing_v2"))
        val e = assertThrows(EngineException::class.java) { Templates.byVersion("zimski_design_v1") }
        assertEquals("unknown_template", e.code)
    }

    @Test
    fun `placeholderi bacaju NotImplementedError sa tiketom koji ih popunjava`() {
        val expected =
            mapOf(
                TemplateId.LETNJI to "T012",
                TemplateId.BEAST to "T013",
                TemplateId.ZIMSKI to "T014",
            )
        for ((id, ticket) in expected) {
            val e = assertThrows(NotImplementedError::class.java) { Templates.getTemplate(id) }
            assertTrue(e.message.orEmpty().contains(ticket), e.message)
        }
        for (id in TemplateId.entries) {
            val e = assertThrows(NotImplementedError::class.java) { Templates.getDeload(id) }
            assertTrue(e.message.orEmpty().contains("T012"))
        }
        val e =
            assertThrows(NotImplementedError::class.java) {
                Templates.getTestWeek(TestWeekOptions(TestWeekKind.TEST, goal = Goal.MAX))
            }
        assertTrue(e.message.orEmpty().contains("T021"))
    }

    @Test
    fun `parity registra - podrazumevana podesavanja i lakat deload`() {
        val d = registry.getValue("DEFAULT_FIXED_ITEMS").jsonObject
        assertEquals(
            dev.trening.engine.model.DEFAULT_FIXED_ITEMS,
            EngineJson.decodeFromJsonElement<dev.trening.engine.model.FixedItemSettings>(d),
        )
    }

    @Test
    @Tag("parity")
    fun `withoutAZ i heavyGrip se poklapaju sa TS sablonima`() {
        for (name in listOf("letnji", "beast", "zimski")) {
            val t = ModelFixtureSupport.load("parity/templates/$name.json").jsonObject
            val weeks = EngineJson.decodeFromJsonElement<List<TemplateWeek>>(t.getValue("weeks"))
            val noAz = EngineJson.decodeFromJsonElement<List<TemplateWeek>>(t.getValue("weeksWithoutAZ"))
            assertEquals(noAz, withoutAZ(weeks), name)
            // Letnji ima heavyGrip upisan rucno (ne preko templateDay), pa se izvedena vrednost poredi samo za ostale.
            for (w in if (name == "letnji") noAz else weeks + noAz) {
                for (day in w.days) {
                    assertEquals(
                        day.heavyGrip,
                        hasHeavyGrip(day.blocks),
                        "$name ned.${w.index} dan ${day.day}",
                    )
                }
            }
            assertEquals(t.getValue("trainingWeeks").jsonPrimitive.int, weeks.size)
        }
    }

    @Test
    @Tag("parity")
    fun `ABS i HIIT placeholderi iz sablona se prepoznaju`() {
        var placeholders = 0
        for (name in listOf("letnji", "beast", "zimski")) {
            val t = ModelFixtureSupport.load("parity/templates/$name.json").jsonObject
            val weeks = EngineJson.decodeFromJsonElement<List<TemplateWeek>>(t.getValue("weeks"))
            for (b in weeks.flatMap { w -> w.days.flatMap { it.blocks } }) {
                val isAbsHiit = b is BlockSpec.Abs || b is BlockSpec.Hiit
                if (isAbsHiit && b.meta?.isPlaceholder == true) {
                    assertTrue(isPlaceholder(b), b.blockKind.code)
                    placeholders++
                } else {
                    assertFalse(isPlaceholder(b))
                }
            }
        }
        assertTrue(placeholders > 0)
        assertNotNull(Templates.all)
    }
}
