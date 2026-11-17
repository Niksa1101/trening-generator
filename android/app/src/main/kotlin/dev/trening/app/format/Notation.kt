package dev.trening.app.format

import dev.trening.engine.formula.jsRound
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.HoldsMeta
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.descending
import dev.trening.engine.model.holds
import dev.trening.engine.model.penalty
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

// Notacija plana (PRD F4.4, F4.5, D40, D70). Port `notation.ts`. Samo formatira sacuvane brojeve:
// nista se ne racuna ponovo (F21.3). Formula sa TM bazom se uvek pise sa "TM" (F4.4).

/** `0.6` -> "60%", `0.128` -> "12.8%" (najvise 1 decimala, kao TS). */
fun pctLabel(p: Double): String {
    val v = jsRound(p * 1000) / 10
    return if (v == floor(v)) "${v.toLong()}%" else "${String.format(Locale.ROOT, "%.1f", v)}%"
}

fun secLabel(sec: Int): String = "${sec}s"

/** Cele vrednosti bez ".0" (`30.0` -> "30"). */
internal fun numLabel(v: Double): String = if (v == floor(v)) v.toLong().toString() else v.toString()

object Notation {
    /** Najmanje duzine za "..." notaciju (krace seme se pisu sa "/", F4.5: `30 / 27 / 24 / 21 / 18`). */
    private const val ELLIPSIS_MIN = 6

    /** Vrste blokova gde je broj serija u natpisu, pa stavka nosi samo ponavljanja po seriji/krugu. */
    private val ROUNDS_IN_HEADER =
        setOf(
            BlockKind.SUPERSET,
            BlockKind.KOMPLEKS,
            BlockKind.KRUZNI,
            BlockKind.EMOM,
            BlockKind.ABS,
            BlockKind.HIIT,
            BlockKind.TALAS,
        )

    /** Vrste gde se sema ponavlja `sets` puta (JR/ladder, TH/BH delovi). */
    private val REPEATED_SCHEME = setOf(BlockKind.JR, BlockKind.LADDER, BlockKind.TH_BH)

    private const val NBSP = ' '

    private val DAY_NOTE_SPLIT = Regex("""\.\s+(?=[A-ZČĆŠŽĐ])""")
    private val TRAILING_NUMBER = Regex(" ([0-9]+)$")

    // -----------------------------------------------------------------------
    // Naslovi
    // -----------------------------------------------------------------------

    /** Naslov bloka: natpis iz plana ili naziv vrste (ravne serije nemaju natpis). */
    fun blockTitle(block: GeneratedBlock): String = block.label ?: Labels.blockKind(block.kind)

    // -----------------------------------------------------------------------
    // Seme
    // -----------------------------------------------------------------------

    private fun step(xs: List<Int>): Int? {
        if (xs.size < 2) return null
        val s = xs[1] - xs[0]
        if (s == 0) return null
        for (i in 2 until xs.size) if (xs[i] - xs[i - 1] != s) return null
        return s
    }

    /** Uzastopni isti brojevi: [(vrednost, broj), ...]. */
    private fun runs(xs: List<Int>): List<Pair<Int, Int>> {
        val out = mutableListOf<Pair<Int, Int>>()
        for (x in xs) {
            val last = out.lastOrNull()
            if (last != null && last.first == x) out[out.lastIndex] = last.first to last.second + 1 else out += x to 1
        }
        return out
    }

    /**
     * Sema ponavljanja (F4.5): `1…14…1` (puna piramida), `15…1` (silazna), `1…17` (lestvica),
     * `2…34 (po 2)`, talas `5 × 12 · 4 × 18`, ostalo `46 / 36 / 32 / 30`.
     */
    fun scheme(scheme: List<Int>): String {
        val n = scheme.size
        if (n == 0) return ""
        if (n == 1) return scheme[0].toString()
        val r = runs(scheme)
        if (r.size == 1) return "$n × ${scheme[0]}"

        val st = step(scheme)
        if (st != null && n >= ELLIPSIS_MIN) {
            val by = if (abs(st) > 1) " (po ${abs(st)})" else ""
            return "${scheme[0]}…${scheme[n - 1]}$by"
        }
        fullPyramid(scheme)?.let { return it }
        if (n > ELLIPSIS_MIN && r.size < n) return r.joinToString(" · ") { (v, k) -> "$k × $v" }
        return scheme.joinToString(" / ")
    }

    /** Puna piramida: rastuce do vrha (vrh moze 2x), pa opadajuce istim korakom. */
    private fun fullPyramid(scheme: List<Int>): String? {
        val n = scheme.size
        val peak = scheme.max()
        val first = scheme.indexOf(peak)
        val last = scheme.lastIndexOf(peak)
        if (!(first > 0 && last < n - 1 && last - first <= 1)) return null
        val up = scheme.subList(0, first + 1)
        val down = scheme.subList(last, n)
        val s1 = step(up)
        val s2 = step(down)
        if (s1 == null || s2 == null || s1 <= 0 || s2 != -s1) return null
        val by = if (s1 > 1) " (po $s1)" else ""
        val twice = if (last > first) " (vrh 2×)" else ""
        return "${up[0]}…$peak…${down.last()}$by$twice"
    }

    // -----------------------------------------------------------------------
    // Doziranje
    // -----------------------------------------------------------------------

    private fun holdsOf(meta: BlockMeta): HoldsMeta? = meta.holds

    /** Penalty serija (Zimski MAXXING): opciona stavka bloka (`meta.penalty.position`). */
    fun isPenaltyItem(
        block: GeneratedBlock,
        item: GeneratedItem,
    ): Boolean = block.meta.penalty?.position == item.position

    /** Delovi jedne TH/BH serije: "4 + 5s TH + 3 + 5s TH + 2". */
    fun holdSeries(
        scheme: List<Int>,
        holds: HoldsMeta,
    ): String = scheme.joinToString(" + ${secLabel(holds.sec)} ${holds.code.code} + ")

    /** "Penalty set: Sklek 23 (posle svakog sečenja)". */
    fun penaltyLine(
        block: GeneratedBlock,
        item: GeneratedItem,
    ): String = "Penalty set: ${Labels.exercise(item.exerciseCode)} ${itemDose(block, item)} (posle svakog sečenja)"

    /** EMOM po krugovima: sema je broj ponavljanja po krugu (duzina = broj krugova). */
    internal fun isRoundScheme(
        block: GeneratedBlock,
        item: GeneratedItem,
    ): Boolean {
        val s = item.repsScheme
        return block.kind == BlockKind.EMOM && s != null && s.size > 1 && block.sets == s.size
    }

    /**
     * Doziranje stavke (F4.5): `5 × 27`, `8/n`, `4 × 60s`, `1…14…1`, `4 × (1…6)`, `17 / 15 / 13 +3+2`.
     * Za superset, kompleks, EMOM, ABS/HIIT i talas broj krugova je u zaglavlju bloka.
     */
    fun itemDose(
        block: GeneratedBlock,
        item: GeneratedItem,
    ): String {
        val perLeg = if (item.perLeg) "/n" else ""
        val sets = block.sets ?: 1
        val prefix = if (sets > 1 && block.kind !in ROUNDS_IN_HEADER) "$sets × " else ""
        val reps = item.reps
        val duration = item.durationSec
        val repsScheme = item.repsScheme
        return when {
            repsScheme != null -> schemeDose(block, item, repsScheme, perLeg)
            reps != null ->
                when {
                    // Kaznena serija: broj ponavljanja jedne serije (broj serija zavisi od secenja).
                    isPenaltyItem(block, item) -> "$reps$perLeg"
                    item.note == "MAX" -> "${prefix}MAX ($reps$perLeg)"
                    else -> "$prefix$reps$perLeg"
                }
            duration != null -> "$prefix${secLabel(duration)}$perLeg"
            else -> ""
        }
    }

    private fun schemeDose(
        block: GeneratedBlock,
        item: GeneratedItem,
        scheme: List<Int>,
        perLeg: String,
    ): String {
        val sets = block.sets
        val holds = if (block.kind == BlockKind.TH_BH) holdsOf(block.meta) else null
        if (holds != null) {
            val series = "${holdSeries(scheme, holds)}$perLeg"
            return if ((sets ?: 1) > 1) "$sets × ($series)" else series
        }
        if (isRoundScheme(block, item)) return "Krug 1–${scheme.size}: ${scheme.joinToString(" / ")}$perLeg"
        val s = scheme(scheme)
        val tail = block.meta.numbers("myoTail")?.joinToString("", prefix = " ") { "+$it" } ?: ""
        // JR/ladder (i piramida 1-N-N-1) uvek, active rest kad broj serija != duzina seme: sema se ponavlja `sets` puta.
        val repeated =
            sets != null &&
                sets > 1 &&
                (block.kind in REPEATED_SCHEME || sets != scheme.size) &&
                block.kind !in ROUNDS_IN_HEADER
        val body = if (repeated) "$sets × (${s.replace(" (vrh 2×)", ", vrh 2×")}$perLeg)" else "$s$perLeg"
        return "$body$tail"
    }

    // -----------------------------------------------------------------------
    // Pauze
    // -----------------------------------------------------------------------

    /** Pauza bloka (F4.5): "300s", "120–150s", "Do 90s", "min", "EMOM 40s × 15", "5s po pon.". */
    fun rest(block: GeneratedBlock): String? {
        val restSec = block.restSec
        return when (block.restKind) {
            RestKind.FIKSNA -> fixedRest(block, restSec, block.meta.number("restMaxSec"))
            RestKind.DO -> restSec?.let { "Do ${it}s" }
            RestKind.MINIMALNA -> "min"
            RestKind.EMOM -> emomRest(block)
            RestKind.PO_PONAVLJANJU -> block.restPerRepSec?.let { "${it}s po pon." }
            RestKind.ACTIVE_REST -> if (restSec != null) "Active rest (${restSec}s)" else "Active rest"
            RestKind.NEMA -> null
        }
    }

    private fun fixedRest(
        block: GeneratedBlock,
        restSec: Int?,
        max: Int?,
    ): String? {
        block.meta.text("restNote")?.let { return it }
        if (restSec == null) return null
        val work = block.meta.number("workSec")
        if (block.kind == BlockKind.HIIT && work != null) return "${work}s rad / ${restSec}s odmor"
        return if (max != null && max > restSec) "$restSec–${max}s" else secLabel(restSec)
    }

    private fun emomRest(block: GeneratedBlock): String {
        val interval = block.emomIntervalSec ?: return "EMOM"
        val sets = block.sets ?: return "EMOM ${interval}s"
        // Vezbe se smenjuju po intervalu (rotacija, kruzni EMOM): broj krugova, ne intervala.
        if (block.meta.flag("rotate") || block.meta.flag("circuit")) {
            return "EMOM ${interval}s, $sets ${plural(sets, "krug", "kruga", "krugova")}"
        }
        return "EMOM ${interval}s × $sets"
    }

    /** Dodatne linije uz pauzu (talas: pauza posle grupe; EMOM krug: pauza posle kruga). */
    fun restDetails(block: GeneratedBlock): List<String> =
        buildList {
            block.meta.numbers("groupRestSec")?.takeIf { it.isNotEmpty() }?.let {
                add("Posle talasa: ${it.joinToString(" / ")}s")
            }
            block.meta.text("circuitRestText")?.let { add(it) }
        }

    // -----------------------------------------------------------------------
    // Zamene, napomene, oznake
    // -----------------------------------------------------------------------

    /** Napomena zamene ("Umesto propadanja: P1 ..."). Engine pise `<kod> umesto ...`; kod se uklanja. */
    fun substitutionText(item: GeneratedItem): String? {
        val from = item.substitutedFrom ?: return null
        val note = item.note?.trim()
        if (!note.isNullOrEmpty()) {
            val prefix = "${from.code} "
            return capitalize(if (note.startsWith(prefix)) note.substring(prefix.length) else note)
        }
        return "Umesto: ${Labels.exercise(from)}"
    }

    /** Napomena stavke za prikaz (bez "MAX", teksta zamene i delova TH/BH serije, koji su vec u doziranju). */
    fun itemNote(
        item: GeneratedItem,
        block: GeneratedBlock? = null,
    ): String? {
        val note = item.note
        if (note.isNullOrEmpty() || note == "MAX" || item.substitutedFrom != null) return null
        if (block != null && block.kind == BlockKind.TH_BH && holdsOf(block.meta) != null) return null
        return note
    }

    /** Oznake lakat i raspored izmena bloka (meta), za kratke natpise. */
    fun blockHints(block: GeneratedBlock): List<String> {
        val m = block.meta
        val out = mutableListOf<String>()
        val tempo = m.text("tempo")
        if (tempo != null && block.label?.contains(tempo) != true) out += "Tempo $tempo"
        m.text("hold")?.let { out += "Zadržaj: $it" }
        if (m.flag("rotate") && block.kind == BlockKind.EMOM) out += "Svaki interval sledeća vežba"
        if (m.flag("circuit")) out += "Svaka vežba na svoj minut"
        if (m.isArray("roundOffsets")) out += "Ponavljanja opadaju po krugu"
        m.descending?.capReps?.let { out += "Plafon: ≤ $it po seriji" }
        val deHeavy = m.text("deHeavy")
        if (deHeavy == "penalty") {
            out += "Penalty → ravne serije (raspored)"
        } else if (deHeavy != null) {
            out += "Najteži hvat spušten (raspored)"
        }
        if (m.text("elbowHoldFrom") == "BH") out += "BH → TH, lakat"
        if (m.flag("elbowNoTop")) out += "Lakat: bez top serije"
        if (m.text("emomFrom") != null) out += "Lakat: EMOM umesto serija"
        m.number("emomIntervalRaisedFrom")?.let { out += "Lakat: interval podignut sa ${it}s" }
        val factor = m.obj("elbowVolume")?.decimal("factor")
        if (factor != null && factor < 1) out += "Lakat: volumen ${pctLabel(factor)}"
        return out
    }

    /** `plan_day.notes` -> pojedinacne napomene ("Izostavljeno zbog rasporeda: ..."). */
    fun dayNotes(notes: String?): List<String> {
        if (notes.isNullOrEmpty()) return emptyList()
        return notes
            .split(DAY_NOTE_SPLIT)
            .map { it.trim().removeSuffix(".") }
            .filter { it.isNotEmpty() }
    }

    /** Kratak sadrzaj dana za nedeljni pregled: vezbe redom (bez ponavljanja) + ABS/HIIT natpisi. */
    fun daySummary(blocks: List<GeneratedBlock>): String {
        val parts = mutableListOf<String>()
        for (b in blocks) {
            if (b.kind == BlockKind.TEKST || b.kind == BlockKind.TEST) continue
            if (b.kind == BlockKind.ABS || b.kind == BlockKind.HIIT) {
                // "ABS 1" ne sme da se prelomi (nivo sam u novom redu).
                parts += blockTitle(b).replace(TRAILING_NUMBER, "$NBSP$1")
                continue
            }
            for (i in b.items) {
                val name = Labels.exercise(i.exerciseCode)
                if (name !in parts) parts += name
            }
        }
        return parts.joinToString(" · ")
    }

    /** Ime vezbe stavke (kratica za pozive iz ekrana). */
    fun exerciseName(code: ExerciseCode): String = Labels.exercise(code)
}
