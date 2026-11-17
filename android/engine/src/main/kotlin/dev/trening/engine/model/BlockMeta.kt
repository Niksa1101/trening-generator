package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

// Tipizovan pristup poznatim kljucevima `BlockMeta` (JSON objekat, vidi Generated.kt).
// Nepoznati kljucevi se prenose nepromenjeni; novi poznati kljuc dodaje tiket kome treba.

/** Kljucevi `plan_block.meta` koje engine cita ili pise. */
object MetaKeys {
    const val DESCENDING = "descending"
    const val PEAK = "peak"
    const val HOLDS = "holds"
    const val PENALTY = "penalty"
    const val SET_FORMULAS = "setFormulas"
    const val ROUND_OFFSETS = "roundOffsets"
    const val REST_MAX_SEC = "restMaxSec"
    const val REST_EXTRA_SEC = "restExtraSec"
    const val GROUP_REST_SEC = "groupRestSec"
    const val GROUPS = "groups"
    const val TEMPO = "tempo"
    const val MYO_TAIL = "myoTail"
    const val LEVEL = "level"
    const val WORK_SEC = "workSec"
    const val EXERCISE_CODE = "exerciseCode"
    const val PLACEHOLDER = "placeholder"
    const val SOURCE_LEVEL = "sourceLevel"
    const val TEST_CODE = "testCode"
    const val PROTOCOL = "protocol"
    const val BEEP_INTERVAL_SEC = "beepIntervalSec"
    const val PAUSED = "paused"
    const val PER_LEG = "perLeg"
    const val RIR = "rir"
    const val PREVIOUS = "previous"
    const val BAND = "band"
    const val HOLD = "hold"
}

/** Silazne: parametri gradnje odozdo (Sistem 1.3). */
@Serializable
data class DescendingMeta(
    val pTop: Pct,
    val pBottom: Pct,
    val stepPct: Pct,
    val stepReps: Int,
    /** Plafon spustio gornji procenat: serije su najvise ovoliko (ceil(pTop x MAX)). */
    val capReps: Int? = null,
)

/** Kako je dobijen vrh piramide/lestvice. */
@Serializable
enum class PeakSource {
    @SerialName("pct")
    PCT,

    @SerialName("volumeX")
    VOLUME_X,

    @SerialName("sumPct")
    SUM_PCT,

    @SerialName("fixed")
    FIXED,

    @SerialName("toFailure")
    TO_FAILURE,
}

/** Vrh piramide/lestvice i kako je dobijen. */
@Serializable
data class PeakMeta(
    val value: Int,
    val source: PeakSource,
    val target: Double? = null,
    val plus: Int? = null,
    val step: Int? = null,
    val repeatPeak: Boolean? = null,
    /** Oblik serije (JR/ladder piramida: `PUNA`); izostavljeno = podrazumevani oblik bloka. */
    val shape: PyramidKind? = null,
)

/** Gde je izdrzaj u th_bh seriji. */
@Serializable
enum class HoldPosition {
    @SerialName("gore")
    GORE,

    @SerialName("dole")
    DOLE,
}

/** th_bh: izdrzaj izmedju delova serije (delovi su `repsScheme` stavke). */
@Serializable
data class HoldsMeta(
    val code: HoldCode,
    val sec: Int,
    val position: HoldPosition,
)

/** penalty: koja stavka je kaznena serija i kada se radi. */
@Serializable
data class PenaltyMeta(
    val position: Int,
    val trigger: String,
)

/** Pokazuje na `value` kao novi meta objekat sa dodatim (ili zamenjenim) kljucem. */
fun BlockMeta.with(
    key: String,
    value: JsonElement,
): BlockMeta = JsonObject(this + (key to value))

/** Meta objekat od parova (redosled umetanja se cuva). */
fun metaOf(vararg entries: Pair<String, JsonElement>): BlockMeta = JsonObject(linkedMapOf(*entries))

/** Dekodira vrednost kljuca u tip `T`; `null` ako kljuca nema. */
inline fun <reified T> BlockMeta.decode(key: String): T? = this[key]?.let { EngineJson.decodeFromJsonElement<T>(it) }

val BlockMeta.descending: DescendingMeta? get() = decode(MetaKeys.DESCENDING)

val BlockMeta.peak: PeakMeta? get() = decode(MetaKeys.PEAK)

val BlockMeta.holds: HoldsMeta? get() = decode(MetaKeys.HOLDS)

val BlockMeta.penalty: PenaltyMeta? get() = decode(MetaKeys.PENALTY)

/** Formule po seriji za stavke sa semom (kljuc = `position` stavke kao string, kao u TS). */
val BlockMeta.setFormulas: Map<String, List<SetFormula>>? get() = decode(MetaKeys.SET_FORMULAS)

/** `true` samo ako je `meta.placeholder` tacno `true` (ABS/HIIT placeholder, D17-engine). */
val BlockMeta.isPlaceholder: Boolean get() = this[MetaKeys.PLACEHOLDER]?.jsonPrimitive?.booleanOrNull == true

fun BlockMeta.intOrNull(key: String): Int? = this[key]?.jsonPrimitive?.intOrNull

fun BlockMeta.stringOrNull(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull
