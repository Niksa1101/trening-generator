package dev.trening.engine.templates

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestDaySpec

/**
 * Registar sablona (PRD 3, TECH 4.2; templates/index.ts). Sablon je podatak u svom fajlu (`LetnjiTemplate`,
 * `BeastTemplate`, `ZimskiTemplate`), a deload i test nedelja u `DeloadTemplate` / `TestWeekTemplate`;
 * registar samo nabraja te objekte, pa tiketi sablona (T012-T014, T021) ne menjaju ovaj fajl (D105).
 * `zimski_design_v1` se ne portuje (D83).
 */
object Templates {
    /** Svi sabloni, redosledom TS `TEMPLATE_IDS` (zimski, beast, letnji). */
    val all: List<TemplateDefinition> = listOf(ZimskiTemplate, BeastTemplate, LetnjiTemplate)

    val deload: DeloadSource = DeloadTemplate

    val testWeek: TestWeekSource = TestWeekTemplate

    /** PRD 3: cilj -> sablon (D1: max -> Zimski). */
    val byGoal: Map<Goal, TemplateId> = all.associate { it.goal to it.id }

    /** PRD 3 / D3: broj trening nedelja (Letnji 6, Beast 7, Zimski 6). */
    val trainingWeeks: Map<TemplateId, Int> = all.associate { it.id to it.trainingWeeks }

    /** Verzije sablona po id-u (`template_version`). */
    val versions: Map<TemplateId, String> = all.associate { it.id to it.version }

    /** Sablon za `id`. */
    fun definition(id: TemplateId): TemplateDefinition =
        when (id) {
            TemplateId.ZIMSKI -> ZimskiTemplate
            TemplateId.BEAST -> BeastTemplate
            TemplateId.LETNJI -> LetnjiTemplate
        }

    /** Sablon po verziji (`letnji_v1`, `beast_v1`, `zimski_maxxing_v2`); nepoznata verzija je greska ulaza. */
    fun byVersion(version: String): TemplateDefinition =
        all.firstOrNull { it.version == version }
            ?: throw EngineException("unknown_template", "Nepoznat sablon: $version")

    /** Sablon za cilj (`TEMPLATE_BY_GOAL`). */
    fun forGoal(goal: Goal): TemplateId = byGoal.getValue(goal)

    /** Trening nedelje sablona, redom (TS `getTemplate`). */
    fun getTemplate(id: TemplateId): List<TemplateWeek> = definition(id).weeks

    /** Deload posle sablona (TS `getDeload`). */
    fun getDeload(id: TemplateId): List<TemplateWeek> = deload.weeks(id)

    /** Test nedelja ili retest (TS `getTestWeek`). */
    fun getTestWeek(options: TestWeekOptions): List<TestDaySpec> = testWeek.days(options)
}
