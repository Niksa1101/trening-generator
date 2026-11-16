package dev.trening.engine.templates

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** PRD 3: cilj -> sablon i 6 / 7 / 6 razvojnih nedelja, bez citanja podataka sablona. */
class TemplateMetaTest {
    @Test
    fun `metapodaci sablona`() {
        assertEquals(
            listOf(
                TemplateMeta(TemplateId.ZIMSKI, "zimski_maxxing_v2", Goal.MAX, 6),
                TemplateMeta(TemplateId.BEAST, "beast_v1", Goal.IZDRZLJIVOST, 7),
                TemplateMeta(TemplateId.LETNJI, "letnji_v1", Goal.IZGLED, 6),
            ),
            TemplateMetas.all,
        )
        assertEquals(TemplateId.ZIMSKI, TemplateMetas.forGoal(Goal.MAX).templateId)
        assertEquals(7, TemplateMetas.forTemplate(TemplateId.BEAST).developmentWeeks)
        assertEquals(Goal.IZGLED, TemplateMetas.byVersion("letnji_v1").goal)
        val e = assertThrows<EngineException> { TemplateMetas.byVersion("zimski_design_v1") }
        assertEquals("unknown_template", e.code)
    }
}
