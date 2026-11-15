package dev.trening.engine.templates

import dev.trening.engine.model.Goal
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek

/** Sablon `zimski_maxxing_v2`. PLACEHOLDER: podatke (nedelje, dani, blokovi) upisuje T014; registar se ne menja. */
object ZimskiTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.ZIMSKI
    override val version: String = "zimski_maxxing_v2"
    override val goal: Goal = Goal.MAX
    override val trainingWeeks: Int = 6
    override val weeks: List<TemplateWeek> get() = TODO("T014")
}
