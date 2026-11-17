package dev.trening.engine.session

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

// Broj "serija" za cekiranje po stavci plana (PRD F5.1-F5.3, D44) i ciljni broj po seriji. Port `set-count.ts`.
// Ciste funkcije nad snapshot modelom sesije (nezavisno od Rooma; mapiranje je u `:data`).
//
// `set_log` je po (plan_item, set_index), pa se serije broje po stavci:
//  - stavka sa semom (`repsScheme`: piramide, lestvice, silazne, top + back-off, myo, talas, active rest):
//    jedan stepenik = jedna serija, `set_index` = indeks u semi;
//  - JR / ladder i TH/BH (sema = delovi jedne serije): blok ima `sets` serija, svaka sa semom:
//    `sets x duzina seme` (`set_index` = serija x duzina + deo);
//  - HIIT (`meta.rotate`): `sets` su intervali koji se smenjuju po vezbama, x `meta.circuits`;
//    stavka i dobija intervale i, i + n, i + 2n...;
//  - sve ostalo (ravne, tempo, superset, kompleks, kruzni, EMOM, ABS, fiksna stavka talasa): `plan_block.sets`
//    po stavci (EMOM: runde x stavke ukupno u bloku, F5.3);
//  - `tekst` i `test` blokovi se ne cekiraju (rezultat testa je u `test_result`);
//  - penalty stavka (`meta.penalty.position`) je opciona: ima `sets` mesta, ali se ne broji u status dana (D70-ui).

/** Stavka snapshot-a sesije (`plan_item` session sloja) sa poljima bitnim za brojanje serija. */
data class SessionItem(
    val position: Int,
    val reps: Int? = null,
    val repsScheme: List<Int>? = null,
    val durationSec: Int? = null,
    /** Bezbednosno zaustavljanje: serije >= ovog indeksa su prekinute (DB 3.5 `cancelled_from_set`). */
    val cancelledFromSet: Int? = null,
)

/** Blok snapshot-a sesije (`plan_block` session sloja). */
data class SessionBlock(
    val position: Int,
    val kind: BlockKind,
    val sets: Int? = null,
    val meta: BlockMeta = JsonObject(emptyMap()),
    val items: List<SessionItem> = emptyList(),
)

/** Dan snapshot-a sesije (`plan_day` session sloja). */
data class SessionDay(
    val blocks: List<SessionBlock>,
)

/** Cilj serije: tacno jedno od polja nije `null` (osim stavke bez doze). */
data class SetTarget(
    /** Ciljni broj ponavljanja (`null` za vremensku stavku). */
    val reps: Int?,
    /** Ciljno trajanje u sekundama (`null` za stavku sa ponavljanjima). */
    val durationSec: Int?,
)

private val LADDER_KINDS = setOf(BlockKind.JR, BlockKind.LADDER, BlockKind.TH_BH)

/** Broj iz meta-ja samo ako je JSON broj (string "2" ne vazi, kao `typeof === "number"` u TS). */
private fun BlockMeta.number(key: String): Int? = (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.intOrNull

private fun circuits(block: SessionBlock): Int = block.meta.number("circuits")?.takeIf { it > 1 } ?: 1

private fun isRotating(block: SessionBlock): Boolean =
    block.kind == BlockKind.HIIT &&
        (block.meta["rotate"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

/** Broj serija koje se cekiraju za stavku (0 = stavka se ne cekira); `itemCount` = broj stavki bloka. */
fun itemSetCount(
    block: SessionBlock,
    item: SessionItem,
    itemCount: Int = block.items.size,
): Int {
    if (block.kind == BlockKind.TEKST || block.kind == BlockKind.TEST) return 0
    val sets = block.sets ?: 1
    if (isRotating(block) && itemCount > 0) {
        val total = sets * circuits(block)
        val i = item.position
        return if (i in 0 until total) (total - 1 - i) / itemCount + 1 else 0
    }
    val scheme = item.repsScheme
    if (scheme != null) {
        return if (block.kind in LADDER_KINDS) sets * scheme.size else scheme.size
    }
    return sets
}

/** Penalty serija (Zimski MAXXING): opciona stavka bloka, broj zavisi od secenja glavne serije. */
fun isOptionalItem(
    block: SessionBlock,
    item: SessionItem,
): Boolean {
    val position =
        ((block.meta["penalty"] as? JsonObject)?.get("position") as? JsonPrimitive)
            ?.takeIf { !it.isString }
            ?.intOrNull
    return position != null && position == item.position
}

/** Broj serija stavke koje ulaze u status dana i napredak (opciona penalty stavka = 0). */
fun statusSetCount(
    block: SessionBlock,
    item: SessionItem,
    itemCount: Int = block.items.size,
): Int = if (isOptionalItem(block, item)) 0 else itemSetCount(block, item, itemCount)

/** Cilj za seriju `setIndex` (iz plana; ne racuna se iz maxeva, TECH 6.7). */
fun setTarget(
    item: SessionItem,
    setIndex: Int,
): SetTarget {
    val scheme = item.repsScheme
    if (!scheme.isNullOrEmpty()) {
        return SetTarget(reps = scheme.getOrNull(setIndex % scheme.size), durationSec = null)
    }
    if (item.durationSec != null) return SetTarget(reps = null, durationSec = item.durationSec)
    return SetTarget(reps = item.reps, durationSec = null)
}

/** Ukupan broj serija bloka za status (zbir po stavkama, bez opcione penalty stavke). */
fun blockSetCount(block: SessionBlock): Int = block.items.sumOf { statusSetCount(block, it, block.items.size) }

/** Ukupan broj serija dana. */
fun daySetCount(day: SessionDay): Int = day.blocks.sumOf(::blockSetCount)

// ---------------------------------------------------------------------------
// Prikaz kvadratica (JR/ladder, TH/BH): grupe po seriji
// ---------------------------------------------------------------------------

/** Kvadratici po seriji: [[indeksi prve serije], [druge]...] (bez grupa: jedna grupa). */
fun setGroups(
    kind: BlockKind,
    count: Int,
    repsScheme: List<Int>?,
): List<List<Int>> {
    val all = List(count) { it }
    val len = repsScheme?.size ?: 0
    if (kind !in LADDER_KINDS || len < 2 || count <= len) return listOf(all)
    return all.chunked(len)
}

/** Natpis kvadratica: "Serija 3", u grupi "Serija 2, deo 1" (TH/BH) / "Serija 2, stepenik 4" (JR/ladder). */
fun setSquareLabel(
    kind: BlockKind,
    setIndex: Int,
    groupSize: Int?,
): String {
    if (groupSize == null) return "Serija ${setIndex + 1}"
    val part = if (kind == BlockKind.TH_BH) "deo" else "stepenik"
    return "Serija ${setIndex / groupSize + 1}, $part ${setIndex % groupSize + 1}"
}
