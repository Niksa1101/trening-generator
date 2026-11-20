package dev.trening.app.timer.logic

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.RestKind
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

// Cista logika pauze i izdrzaja (PRD F6.1, D70, port web/src/components/timer/rest.ts).
// Brojevi dolaze samo iz sacuvanog plana (`plan_block.rest_*`, `meta`); nista se ne racuna iz maxeva.

/** Podaci bloka koje tajmer cita (iz `plan_block`). */
data class RestBlock(
    val kind: BlockKind,
    val restKind: RestKind,
    val restSec: Int? = null,
    val restPerRepSec: Int? = null,
    val emomIntervalSec: Int? = null,
    val sets: Int? = null,
    val meta: BlockMeta = JsonObject(emptyMap()),
)

/** Podaci stavke koje tajmer cita. `optional` = kaznena serija (penalty, D70). */
data class RestItem(
    val repsScheme: List<Int>? = null,
    val optional: Boolean = false,
)

/** Kako se pauza prikazuje i meri. */
sealed interface RestPlan {
    /** Odbrojavanje. `maxSec` = gornja granica opsega ("120-150s"); `upTo` = "Do Xs" (X je najvise). */
    data class Countdown(
        val sec: Int,
        val maxSec: Int?,
        val upTo: Boolean,
    ) : RestPlan

    /** Pauza "min": meri se proteklo vreme. */
    data object Stopwatch : RestPlan
}

/** Vrste pauze koje se pokrecu same posle cekiranja serije (F6.1). */
val AUTO_REST_KINDS: Set<RestKind> =
    setOf(RestKind.FIKSNA, RestKind.DO, RestKind.MINIMALNA, RestKind.PO_PONAVLJANJU)

/** Blokovi gde se krug zavrsava tek kad su uradene sve stavke (pauza ide posle kruga). */
val ROUND_BLOCK_KINDS: Set<BlockKind> =
    setOf(BlockKind.SUPERSET, BlockKind.KOMPLEKS, BlockKind.KRUZNI, BlockKind.TALAS, BlockKind.ABS)

// ---------------------------------------------------------------------------
// Pomocnici za `meta` (JSON)
// ---------------------------------------------------------------------------

private fun JsonElement?.number(): Double? =
    (this as? JsonPrimitive)?.takeIf { !it.isString }?.doubleOrNull?.takeIf { it.isFinite() }

private fun JsonElement?.numberInt(): Int? = number()?.toInt()

private fun BlockMeta.flag(key: String): Boolean =
    (this[key] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == true

/** Grupa talasa kojoj pripada serija `setIndex` (`meta.groups` = broj serija po grupi). */
fun groupOf(
    meta: BlockMeta,
    setIndex: Int,
): Int {
    val groups = meta["groups"] as? JsonArray ?: JsonArray(emptyList())
    var acc = 0
    for ((g, element) in groups.withIndex()) {
        acc += element.numberInt() ?: 0
        if (setIndex < acc) return g
    }
    return maxOf(0, groups.size - 1)
}

/** Dodatak na pauzu po ponavljanju (talas: broj ili niz po grupi). */
private fun extraSec(
    meta: BlockMeta,
    setIndex: Int,
): Int =
    when (val e = meta["restExtraSec"]) {
        is JsonArray -> e.getOrNull(groupOf(meta, setIndex)).numberInt() ?: 0
        else -> e.numberInt() ?: 0
    }

/**
 * Pauza posle serije `setIndex` (F6.1): `fiksna` i `do` odbrojavaju, `minimalna` meri proteklo vreme,
 * `po_ponavljanju` = ponavljanja x `rest_per_rep_sec` + dodatak (talas). `manual` dozvoljava i
 * `active_rest` (dugme tajmera); `emom` i `nema` nemaju pauzu (EMOM ima svoj tajmer).
 * `reps` = uradjena ponavljanja (stvarni broj ili cilj); bez njih talas koristi `meta.groupRestSec`.
 */
fun restPlan(
    block: RestBlock,
    setIndex: Int,
    reps: Int?,
    manual: Boolean = false,
): RestPlan? {
    val maxSec = block.meta["restMaxSec"].numberInt()
    val restSec = block.restSec
    return when (block.restKind) {
        RestKind.FIKSNA ->
            restSec?.takeIf { it > 0 }?.let {
                RestPlan.Countdown(it, maxSec?.takeIf { max -> max > it }, upTo = false)
            }

        RestKind.DO -> restSec?.takeIf { it > 0 }?.let { RestPlan.Countdown(it, null, upTo = true) }

        RestKind.MINIMALNA -> RestPlan.Stopwatch

        RestKind.PO_PONAVLJANJU -> {
            val perRep = block.restPerRepSec
            val sec =
                if (perRep != null && reps != null) {
                    reps * perRep + extraSec(block.meta, setIndex)
                } else {
                    (block.meta["groupRestSec"] as? JsonArray)?.getOrNull(groupOf(block.meta, setIndex)).numberInt()
                }
            sec?.takeIf { it > 0 }?.let { RestPlan.Countdown(it, null, upTo = false) }
        }

        // Rucno (dugme bloka): odbrojavanje ako plan ima trajanje, inace stoperica (JR, piramide).
        RestKind.ACTIVE_REST ->
            when {
                !manual -> null
                restSec != null && restSec > 0 -> RestPlan.Countdown(restSec, null, upTo = false)
                else -> RestPlan.Stopwatch
            }

        RestKind.EMOM, RestKind.NEMA -> null
    }
}

/** Stavka cija ponavljanja odredjuju pauzu "po pon." (talas: prva stavka sa semom). */
fun perRepReferenceIndex(items: List<RestItem>): Int = items.indexOfFirst { it.repsScheme != null }.coerceAtLeast(0)

// ---------------------------------------------------------------------------
// Zimski MAXXING: izdrzaji TH/BH, penalty, napomena izdrzaja (D70)
// ---------------------------------------------------------------------------

/** `meta.holds` bloka `th_bh` (izdrzaj izmedju delova serije); `position` je "gore" ili "dole". */
data class HoldSpec(
    val code: String,
    val sec: Int,
    val position: String,
)

fun holdsOf(meta: BlockMeta): HoldSpec? {
    val holds = meta["holds"] as? JsonObject ?: return null
    val code = (holds["code"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull ?: return null
    val sec = holds["sec"].numberInt()?.takeIf { it > 0 } ?: return null
    val position = (holds["position"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull.orEmpty()
    return HoldSpec(code, sec, position)
}

/** Sta tajmer radi posle cekirane serije (F6.1 + MAXXING). */
sealed interface AfterSet {
    data object None : AfterSet

    data object Rest : AfterSet

    /** Odbrojavanje izdrzaja izmedju delova TH/BH serije (bez "+15 s"). */
    data class Hold(
        val sec: Int,
        /** "Izdrzaj TH 5s (gore)" */
        val title: String,
        /** Sledeci deo serije ("Sledeci deo: 3"). */
        val next: String?,
    ) : AfterSet
}

/**
 * Tajmer posle cekirane serije `setIndex`:
 *  - penalty serija (opciona stavka) -> nista (radi se odmah posle secenja, bez tajmera);
 *  - `th_bh`: posle dela koji nije poslednji -> odbrojavanje izdrzaja (`meta.holds.sec`), posle
 *    poslednjeg dela -> pauza bloka;
 *  - ostalo -> pauza bloka (ako je vrsta pauze automatska).
 */
fun afterSet(
    block: RestBlock,
    item: RestItem,
    setIndex: Int,
): AfterSet {
    if (item.optional) return AfterSet.None
    val scheme = item.repsScheme
    if (block.kind == BlockKind.TH_BH && scheme != null && scheme.size > 1) {
        val part = setIndex % scheme.size
        val hold = holdsOf(block.meta)
        if (hold != null && part < scheme.size - 1) {
            val where = if (hold.position.isNotEmpty()) " (${hold.position})" else ""
            return AfterSet.Hold(
                sec = hold.sec,
                title = "Izdržaj ${hold.code} ${hold.sec}s$where",
                next = scheme.getOrNull(part + 1)?.let { "Sledeći deo: $it" },
            )
        }
    }
    return if (block.restKind in AUTO_REST_KINDS) AfterSet.Rest else AfterSet.None
}

/** Napomena u tajmeru bloka: izdrzaj ponavljanja (piramida "4s gore") ili delova (TH/BH). */
fun restNote(meta: BlockMeta): String? {
    val hold = (meta["hold"] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
    if (!hold.isNullOrEmpty()) return "Zadržaj: $hold"
    return holdsOf(meta)?.let { "${it.code} ${it.sec}s između delova" }
}

// ---------------------------------------------------------------------------
// EMOM (F6.2)
// ---------------------------------------------------------------------------

/** Indeksi stavki koje se rade u jednom intervalu (vezba ili par) i `set_index` (krug). */
data class EmomInterval(
    val items: List<Int>,
    val setIndex: Int,
)

/** Svaki interval je jedna vezba: rotacija (deload) i kruzni EMOM ("svaka vezba na svoj minut"). */
fun emomOneExercisePerInterval(meta: BlockMeta): Boolean = meta.flag("rotate") || meta.flag("circuit")

/**
 * Intervali EMOM bloka: bez rotacije svaki interval je ceo par/kompleks (serija = interval, `sets`
 * intervala); sa rotacijom (`meta.rotate`, deload) i u kruznom EMOM-u (`meta.circuit`) svaki interval
 * je sledeca vezba, `sets` krugova x broj vezbi (D44, D70). `setIndex` = krug, pa krug r uzima
 * `repsScheme[r]` (EMOM po krugovima).
 */
fun emomIntervals(
    sets: Int?,
    meta: BlockMeta,
    itemCount: Int,
): List<EmomInterval> {
    val rounds = sets ?: 0
    if (itemCount <= 0 || rounds <= 0) return emptyList()
    return if (emomOneExercisePerInterval(meta)) {
        List(rounds * itemCount) { k -> EmomInterval(listOf(k % itemCount), k / itemCount) }
    } else {
        val all = List(itemCount) { it }
        List(rounds) { k -> EmomInterval(all, k) }
    }
}

/**
 * Natpis napretka EMOM-a: "Krug 4 / 15" kad je interval = krug, a kad se vezbe smenjuju
 * "Krug 2 / 5 · vezba 3 / 8" (`perRound` = broj vezbi u krugu).
 */
fun emomProgressLabel(
    intervalIndex: Int,
    total: Int,
    perRound: Int,
): String {
    if (perRound <= 1) return "Krug ${intervalIndex + 1} / $total"
    val rounds = (total + perRound - 1) / perRound
    val round = intervalIndex / perRound + 1
    val exercise = intervalIndex % perRound + 1
    return "Krug $round / $rounds · vežba $exercise / $perRound"
}
