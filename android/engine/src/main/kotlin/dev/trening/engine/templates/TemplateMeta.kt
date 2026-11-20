package dev.trening.engine.templates

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import kotlinx.serialization.Serializable

/**
 * Metapodaci sablona za periodizaciju (PRD 3, F14.2): cilj i broj razvojnih nedelja (6 / 7 / 6) bez podataka
 * nedelja, pa `buildMacrocycle` (T027) planira i dok sabloni (T012-T014) nisu portovani.
 */
@Serializable
data class TemplateMeta(
    val templateId: TemplateId,
    /** `template_version`, npr. `letnji_v1`. */
    val templateVersion: String,
    val goal: Goal,
    /** Razvojne (trening) nedelje sablona, bez test, prelaznih i lakat deload nedelja. */
    val developmentWeeks: Int,
)

/** Metapodaci svih sablona iz registra (`Templates`); citanje ne dira `weeks` sablona. */
object TemplateMetas {
    /** Redosled kao `Templates.all` (zimski, beast, letnji). */
    val all: List<TemplateMeta> =
        Templates.all.map { TemplateMeta(it.id, it.version, it.goal, it.trainingWeeks) }

    fun forTemplate(id: TemplateId): TemplateMeta = all.first { it.templateId == id }

    fun forGoal(goal: Goal): TemplateMeta = all.first { it.goal == goal }

    /** Po verziji; nepoznata verzija je greska ulaza (`unknown_template`, kao `Templates.byVersion`). */
    fun byVersion(version: String): TemplateMeta =
        all.firstOrNull { it.templateVersion == version }
            ?: throw EngineException("unknown_template", "Nepoznat sablon: $version")
}
