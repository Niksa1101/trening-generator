package dev.trening.engine.templates

import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek

/** Sablon `letnji_v1`. PLACEHOLDER: podatke (nedelje, dani, blokovi) upisuje T012; registar se ne menja. */
object LetnjiTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.LETNJI
    override val version: String = "letnji_v1"
    override val goal: Goal = Goal.IZGLED
    override val trainingWeeks: Int = 6
    override val weeks: List<TemplateWeek> get() = TODO("T012")
}
