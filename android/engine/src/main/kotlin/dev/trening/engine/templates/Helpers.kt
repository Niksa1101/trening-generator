package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.LadderTarget
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure

// Pomocne funkcije za sablone (templates/helpers.ts): "najtezi hvat" (PRD F3.4) i varijanta bez
// apsolutnog zgiba (PRD F2.5). Pauze i ABS/HIIT placeholderi su u `Common.kt`.

/** Pauza popunjena laganom vezbom (Sistem 4G, Zimski). */
val ACTIVE_REST: RestSpec = RestSpec.ActiveRest()

/** Sve stavke bloka (top serija za top + back-off). */
fun blockItems(spec: BlockSpec): List<ItemSpec> =
    when (spec) {
        is BlockSpec.Ravne -> listOf(spec.item)
        is BlockSpec.Tempo -> listOf(spec.item)
        is BlockSpec.Silazne -> listOf(spec.item)
        is BlockSpec.Myo -> listOf(spec.item)
        is BlockSpec.Jr -> listOf(spec.item)
        is BlockSpec.Ladder -> listOf(spec.item)
        is BlockSpec.ThBh -> listOf(spec.item)
        is BlockSpec.Penalty -> listOf(spec.item, spec.penalty)
        is BlockSpec.TopBackoff -> listOf(spec.top)
        is BlockSpec.ActiveRest -> listOfNotNull(spec.exercise?.let { ItemSpec(exercise = it) })
        is BlockSpec.Tekst, is BlockSpec.Test -> emptyList()
        is BlockSpec.Superset -> spec.items
        is BlockSpec.Kompleks -> spec.items
        is BlockSpec.PiramidaSilazna -> spec.items
        is BlockSpec.PiramidaPuna -> spec.items
        is BlockSpec.Lestvica -> spec.items
        is BlockSpec.Emom -> spec.items
        is BlockSpec.Talas -> spec.items
        is BlockSpec.Kruzni -> spec.items
        is BlockSpec.Abs -> spec.items
        is BlockSpec.Hiit -> spec.items
    }

private const val HEAVY_TOP_PCT = 0.8

private fun isHeavyItem(item: ItemSpec): Boolean {
    if (item.exercise == ExerciseCode.APSOLUTNI_ZGIB || item.max == true) return true
    val pct = item.pct
    return (item.base == TestCode.Zs || item.base == TestCode.Ps) && pct != null && pct >= HEAVY_TOP_PCT
}

private fun LadderTarget.isToFailure(): Boolean = this is ToFailure

/**
 * PRD F3.4: dan sa najtezim hvatom = AZ (bilo koji), MAX (i lestvica do otkaza),
 * top serije >= 80% Zs/Ps, myo setovi ili penalty serije (iznad maxa, D69-engine).
 */
fun isHeavyGripBlock(spec: BlockSpec): Boolean {
    if (spec is BlockSpec.Myo || spec is BlockSpec.Penalty) return true
    if (spec is BlockSpec.Lestvica && spec.target.isToFailure()) return true
    return blockItems(spec).any(::isHeavyItem)
}

fun hasHeavyGrip(blocks: List<BlockSpec>): Boolean = blocks.any(::isHeavyGripBlock)

/** Sablonski dan; `heavyGrip` se izvodi iz blokova (PRD F3.4). */
fun templateDay(
    role: DayRole,
    priority: Int,
    day: Int,
    title: String,
    blocks: List<BlockSpec>,
): TemplateDay =
    TemplateDay(
        role = role,
        priority = priority,
        heavyGrip = hasHeavyGrip(blocks),
        day = day,
        title = title,
        blocks = blocks,
    )

// ---------------------------------------------------------------------------
// Varijanta bez apsolutnog zgiba (PRD F2.5: AZ < 5, prazno ili lakat rezim)
// ---------------------------------------------------------------------------

private fun isAz(item: ItemSpec): Boolean = item.exercise == ExerciseCode.APSOLUTNI_ZGIB

/** Stavke bez AZ; `null` ako nijedna ne ostaje. */
private fun withoutAzItems(items: List<ItemSpec>): List<ItemSpec>? = items.filterNot(::isAz).takeIf { it.isNotEmpty() }

/**
 * Uklanja AZ iz bloka: blok samo sa AZ nestaje (`null`), superset/kompleks sa jednom
 * preostalom vezbom postaje ravne serije (isti broj serija i pauza), talas/EMOM/
 * piramide gube AZ stavku. Blokovi bez AZ se vracaju nepromenjeni (isti objekat).
 */
fun withoutAZBlock(spec: BlockSpec): BlockSpec? {
    if (blockItems(spec).none(::isAz)) return spec
    return when (spec) {
        is BlockSpec.Superset -> spec.items.filterNot(::isAz).let { reducedSets(spec.sets, it, spec.rest, spec) }
        is BlockSpec.Kompleks -> spec.items.filterNot(::isAz).let { reducedSets(spec.sets, it, spec.rest, spec) }
        is BlockSpec.Talas -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        is BlockSpec.Emom -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        is BlockSpec.Kruzni -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        is BlockSpec.PiramidaSilazna -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        is BlockSpec.PiramidaPuna -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        is BlockSpec.Lestvica -> withoutAzItems(spec.items)?.let { spec.copy(items = it) }
        // ravne, tempo, top + back-off, myo...: ceo blok sa AZ otpada.
        else -> null
    }
}

/** Superset/kompleks posle uklanjanja AZ: nista -> `null`, jedna vezba -> ravne (meta ostaje, natpis ne). */
private fun reducedSets(
    sets: Int,
    items: List<ItemSpec>,
    rest: RestSpec,
    original: BlockSpec,
): BlockSpec? =
    when (items.size) {
        0 -> null
        1 -> BlockSpec.Ravne(sets = sets, item = items[0], rest = rest, meta = original.meta)
        else ->
            when (original) {
                is BlockSpec.Superset -> original.copy(items = items)
                is BlockSpec.Kompleks -> original.copy(items = items)
                else -> original
            }
    }

fun withoutAZDay(day: TemplateDay): TemplateDay {
    val blocks = day.blocks.mapNotNull(::withoutAZBlock)
    return day.copy(heavyGrip = hasHeavyGrip(blocks), blocks = blocks)
}

fun withoutAZ(weeks: List<TemplateWeek>): List<TemplateWeek> =
    weeks.map { w -> w.copy(days = w.days.map(::withoutAZDay)) }
