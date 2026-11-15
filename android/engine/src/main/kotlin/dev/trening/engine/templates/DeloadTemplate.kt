package dev.trening.engine.templates

import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek

/** Deload sabloni po sablonu ciklusa (TS `getDeload`). PLACEHOLDER: popunjava T012. */
object DeloadTemplate : DeloadSource {
    @Suppress("UNUSED_PARAMETER")
    override fun weeks(template: TemplateId): List<TemplateWeek> = TODO("T012")
}
