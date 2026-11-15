package dev.trening.engine.templates

import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Pct
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.isPlaceholder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Zajednicke pomocne za sablone (templates/common.ts): kratke oznake pauza i ABS/HIIT placeholderi (D17-engine).

/** Fiksna pauza ili opseg ("120-150s"). */
fun sec(
    s: Int,
    maxSec: Int? = null,
): RestSpec = RestSpec.Fiksna(s, maxSec)

/** "Do Xs". */
fun upTo(s: Int): RestSpec = RestSpec.Do(s)

/** Minimalna pauza. */
val MIN_REST: RestSpec = RestSpec.Minimalna

/** Stavka sa procentom (opciono druga baza). */
fun at(
    exercise: ExerciseCode,
    pct: Pct,
    base: TestCode? = null,
): ItemSpec = ItemSpec(exercise = exercise, pct = pct, base = base)

/** Deload ABS/HIIT intenzitet: "lagano" (ABS nivo 1), "pola" (1/2 HIIT-a). */
enum class PlaceholderIntensity(
    val code: String,
) {
    LAGANO("lagano"),
    POLA("pola"),
}

/** Dodatni podaci ABS/HIIT placeholdera (D17-engine), prepisuju se u `meta`. */
data class PlaceholderMeta(
    /** Kod sablona (`TemplateId.code`) ili "deload". */
    val template: String? = null,
    val templateWeek: Int? = null,
    val intensity: PlaceholderIntensity? = null,
    /** Zimski "ABS-HIIT n" (jedan `hiit` video sa oba dela). */
    val combo: Boolean? = null,
    /** Broj krugova videa/bloka (Zimski od ned. 4: 2). */
    val circuits: Int? = null,
    /** Pauza izmedju krugova (Zimski: 2-3 min). */
    val circuitRestSec: Int? = null,
    val circuitRestMaxSec: Int? = null,
) {
    internal fun toJsonEntries(): List<Pair<String, JsonElement>> =
        listOfNotNull(
            template?.let { "template" to JsonPrimitive(it) },
            templateWeek?.let { "templateWeek" to JsonPrimitive(it) },
            intensity?.let { "intensity" to JsonPrimitive(it.code) },
            combo?.let { "combo" to JsonPrimitive(it) },
            circuits?.let { "circuits" to JsonPrimitive(it) },
            circuitRestSec?.let { "circuitRestSec" to JsonPrimitive(it) },
            circuitRestMaxSec?.let { "circuitRestMaxSec" to JsonPrimitive(it) },
        )
}

private fun placeholderMeta(
    level: Int,
    extra: PlaceholderMeta,
): BlockMeta {
    val entries = linkedMapOf<String, JsonElement>(MetaKeys.PLACEHOLDER to JsonPrimitive(true))
    if (level > 0) entries[MetaKeys.SOURCE_LEVEL] = JsonPrimitive(level)
    extra.toJsonEntries().forEach { (k, v) -> entries[k] = v }
    return JsonObject(entries)
}

/**
 * ABS placeholder (PRD F8, Sistem 4I). `level` = nivo iz podataka (npr. Letnji "Video ABS 3"),
 * 0 = bira `abs-hiit` (F8.3); biblioteka sme da ga prepise.
 */
fun absPlaceholder(
    level: Int,
    extra: PlaceholderMeta = PlaceholderMeta(),
): BlockSpec = BlockSpec.Abs(level = level, rounds = 0, items = emptyList(), meta = placeholderMeta(level, extra))

/** HIIT placeholder (PRD F8, Sistem 4I); `level` kao kod `absPlaceholder`. */
fun hiitPlaceholder(
    level: Int,
    extra: PlaceholderMeta = PlaceholderMeta(),
): BlockSpec = BlockSpec.Hiit(level = level, rounds = 0, items = emptyList(), meta = placeholderMeta(level, extra))

/** Da li je blok ABS/HIIT placeholder (D17-engine). */
fun isPlaceholder(spec: BlockSpec): Boolean =
    when (spec) {
        is BlockSpec.Abs -> spec.items.isEmpty() && spec.meta?.isPlaceholder == true
        is BlockSpec.Hiit -> spec.items.isEmpty() && spec.meta?.isPlaceholder == true
        else -> false
    }
