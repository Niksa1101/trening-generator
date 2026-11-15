package dev.trening.engine.testing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.opentest4j.AssertionFailedError

/**
 * Jedan izuzetak iz `parity-exceptions.json` (TECH 10.3): [case] je ime slucaja (`name` iz fixture-a),
 * [path] putanja (obrazac) cije razlike se tolerisu zajedno sa potomcima, [reason] razlog,
 * [decision] referenca na DECISIONS (`D123`). Bez ispravne reference izuzetak ne vazi.
 */
data class ParityException(
    val case: String,
    val path: String,
    val reason: String,
    val decision: String,
) {
    /** Ispravan izuzetak ima sva cetiri polja, referencu oblika `D<broj>` i ispravan obrazac putanje. */
    val isValid: Boolean
        get() =
            case.isNotBlank() && reason.isNotBlank() && DECISION_REF.matches(decision) &&
                runCatching { JsonPath.pattern(path) }.isSuccess

    companion object {
        private val DECISION_REF = Regex("D\\d{2,}")
    }
}

/**
 * Lista izuzetaka za parity poredjenje. Izuzetak potiskuje samo razlike u svom slucaju i na svojoj putanji
 * (ili ispod nje), i samo ako ima referencu na odluku; sve ostalo ostaje pad testa.
 */
class ParityExceptions(
    val entries: List<ParityException>,
) {
    private val used = mutableSetOf<ParityException>()

    /** `true` ako neki ispravan izuzetak za [case] pokriva [path]; belezi da je upotrebljen. */
    fun suppresses(
        case: String,
        path: JsonPath,
    ): Boolean {
        val match = entries.firstOrNull { it.isValid && it.case == case && JsonPath.pattern(it.path).covers(path) }
        if (match != null) used += match
        return match != null
    }

    /** Ispravni izuzeci koji nisu potisnuli nijednu razliku (zastareli unosi; test moze da ih prijavi). */
    fun unused(): List<ParityException> = entries.filter { it.isValid && it !in used }

    /** Neispravni unosi (bez reference na odluku, razloga ili sa lose putanjom). */
    fun invalid(): List<ParityException> = entries.filterNot { it.isValid }

    companion object {
        const val RESOURCE = "parity-exceptions.json"

        val NONE = ParityExceptions(emptyList())

        /**
         * Format: niz `{ "case", "path", "reason", "decision" }` ili objekat `{ "exceptions": [...] }`.
         * Neispravan oblik ili unos bez reference na odluku baca gresku (glasno, ne tiho).
         */
        fun parse(root: JsonElement): ParityExceptions {
            val array =
                when (root) {
                    is JsonArray -> root
                    is JsonObject -> root["exceptions"] as? JsonArray
                    else -> null
                } ?: error("$RESOURCE: ocekivan niz ili objekat sa poljem \"exceptions\"")
            val entries =
                array.mapIndexed { i, item ->
                    val obj = item as? JsonObject ?: error("$RESOURCE[$i]: nije objekat")
                    ParityException(
                        case = text(obj, "case", i),
                        path = text(obj, "path", i),
                        reason = text(obj, "reason", i),
                        decision = text(obj, "decision", i),
                    )
                }
            val bad = entries.filterNot { it.isValid }
            check(
                bad.isEmpty(),
            ) { "$RESOURCE: neispravni izuzeci (treba case, path, reason i decision oblika D12): $bad" }
            return ParityExceptions(entries)
        }

        /** Ucitava `parity-exceptions.json` iz test resursa; ako fajla nema, nema ni izuzetaka. */
        fun load(): ParityExceptions = Fixtures.textOrNull(RESOURCE)?.let { parse(Json.parseToJsonElement(it)) } ?: NONE

        private fun text(
            obj: JsonObject,
            key: String,
            index: Int,
        ): String =
            (obj[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
                ?: error("$RESOURCE[$index]: nedostaje \"$key\"")
    }
}

/** Rezultat parity poredjenja jednog slucaja. */
data class ParityResult(
    val case: String,
    val failures: List<JsonDifference>,
    val suppressed: List<JsonDifference>,
) {
    val isEqual: Boolean get() = failures.isEmpty()
}

/** Parity i golden provera: poredi dva JSON stabla uz ignorisane putanje i izuzetke. */
object JsonParity {
    fun compare(
        case: String,
        expected: JsonElement,
        actual: JsonElement,
        ignoredPaths: List<String> = JsonComparator.DEFAULT_IGNORED,
        exceptions: ParityExceptions = ParityExceptions.NONE,
    ): ParityResult {
        val (suppressed, failures) =
            JsonComparator
                .differences(
                    expected,
                    actual,
                    ignoredPaths,
                ).partition { exceptions.suppresses(case, it.path) }
        return ParityResult(case, failures, suppressed)
    }

    /** Pada sa prvom razlikom (JSON putanja) i brojem ostalih; potisnute razlike se ne racunaju. */
    fun assertEqual(
        case: String,
        expected: JsonElement,
        actual: JsonElement,
        ignoredPaths: List<String> = JsonComparator.DEFAULT_IGNORED,
        exceptions: ParityExceptions = ParityExceptions.NONE,
    ) {
        val result = compare(case, expected, actual, ignoredPaths, exceptions)
        val first = result.failures.firstOrNull() ?: return
        val more = if (result.failures.size > 1) " (jos ${result.failures.size - 1} razlika)" else ""
        throw AssertionFailedError("[$case] prva razlika $first$more", first.expected, first.actual)
    }
}
