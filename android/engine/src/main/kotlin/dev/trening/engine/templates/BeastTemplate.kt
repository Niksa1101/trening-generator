package dev.trening.engine.templates

import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek

/** Sablon `beast_v1`. PLACEHOLDER: podatke (nedelje, dani, blokovi) upisuje T013; registar se ne menja. */
object BeastTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.BEAST
    override val version: String = "beast_v1"
    override val goal: Goal = Goal.IZDRZLJIVOST
    override val trainingWeeks: Int = 7
    override val weeks: List<TemplateWeek> get() = TODO("T013")
}
