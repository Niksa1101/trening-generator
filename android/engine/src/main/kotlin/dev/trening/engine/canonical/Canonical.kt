package dev.trening.engine.canonical

import dev.trening.engine.LEGACY_RULES_VERSION
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.security.MessageDigest

/**
 * Kanonski JSON (RFC 8785, JCS) i SHA-256 (TECH 4.9, D15, D85).
 * Daje isti tekst kao TS `canonicalJson` za vrednosti koje engine koristi, pa je legacy `inputsHash` identican.
 * Cist kod: bez I/O-a, sata, slucajnosti i podrazumevanog locale-a.
 */
object Canonical {
    private const val MAX_DIGITS = 17
    private const val EXP_LIMIT_HIGH = 21
    private const val EXP_LIMIT_LOW = -6
    private const val HEX = "0123456789abcdef"

    /** Kanonski tekst za [element]; ne-konacni brojevi i ne-JSON primitivi bacaju [IllegalArgumentException]. */
    fun canonicalJson(element: JsonElement): String = StringBuilder().also { write(element, it) }.toString()

    /** SHA-256 UTF-8 bajtova teksta, hex malim slovima. */
    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        val out = StringBuilder(digest.size * 2)
        for (b in digest) {
            val v = b.toInt() and 0xff
            out.append(HEX[v ushr 4]).append(HEX[v and 0x0f])
        }
        return out.toString()
    }

    /** `sha256(JCS(element))`. */
    fun inputsHash(element: JsonElement): String = sha256Hex(canonicalJson(element))

    /**
     * Legacy `inputsHash` kao TS `generateCycle`/`recomputeFrom`/`generateTestWeek`:
     * `sha256(JCS({ kind, engineVersion: "1.1.0", input, ...extra }))`.
     * [extra] nosi dodatna polja ovojnice (npr. `fromDate`, `history` za preracun).
     */
    fun legacyInputsHash(
        kind: String,
        input: JsonElement,
        extra: Map<String, JsonElement> = emptyMap(),
    ): String {
        val envelope =
            buildMap {
                putAll(extra)
                put("kind", JsonPrimitive(kind))
                put("engineVersion", JsonPrimitive(LEGACY_RULES_VERSION))
                put("input", input)
            }
        return inputsHash(JsonObject(envelope))
    }

    /** Broj kao ECMAScript `Number::toString` (najkraci round-trip, bez `Double.toString`). */
    fun formatNumber(value: Double): String {
        require(value.isFinite()) { "Kanonski JSON ne podrzava broj $value" }
        if (value == 0.0) return "0" // i -0
        val negative = value < 0
        val (digits, n) = shortestDigits(kotlin.math.abs(value))
        val k = digits.length
        val body =
            when {
                n in k..EXP_LIMIT_HIGH -> digits + "0".repeat(n - k)
                n in 1..EXP_LIMIT_HIGH -> digits.substring(0, n) + "." + digits.substring(n)
                n > EXP_LIMIT_LOW && n <= 0 -> "0." + "0".repeat(-n) + digits
                else -> exponential(digits, n - 1)
            }
        return if (negative) "-$body" else body
    }

    /** Cifre najkrace preciznosti (1..17) koja se vraca na isti [Double] i eksponent `n` (vrednost = 0.cifre x 10^n). */
    private fun shortestDigits(positive: Double): Pair<String, Int> {
        val exact = BigDecimal(positive)
        var rounded = exact
        for (precision in 1..MAX_DIGITS) {
            rounded = exact.round(MathContext(precision, RoundingMode.HALF_EVEN))
            // parseDouble je ispravno zaokruzen na JVM-u i ART-u; BigDecimal.doubleValue u starijim ART-ovima nije garantovan
            if (rounded.toString().toDouble() == positive) break
        }
        val stripped = rounded.stripTrailingZeros()
        val digits = stripped.unscaledValue().toString()
        return digits to (digits.length - stripped.scale())
    }

    private fun exponential(
        digits: String,
        exponent: Int,
    ): String {
        val mantissa = if (digits.length == 1) digits else digits.substring(0, 1) + "." + digits.substring(1)
        val sign = if (exponent < 0) "-" else "+"
        return "${mantissa}e$sign${kotlin.math.abs(exponent)}"
    }

    private fun write(
        element: JsonElement,
        out: StringBuilder,
    ) {
        when (element) {
            is JsonNull -> out.append("null")
            is JsonPrimitive -> writePrimitive(element, out)
            is JsonArray -> {
                out.append('[')
                element.forEachIndexed { i, item ->
                    if (i > 0) out.append(',')
                    write(item, out)
                }
                out.append(']')
            }
            is JsonObject -> {
                out.append('{')
                // String.compareTo poredi UTF-16 code unit-e, kao JCS
                element.keys.sorted().forEachIndexed { i, key ->
                    if (i > 0) out.append(',')
                    writeString(key, out)
                    out.append(':')
                    write(element.getValue(key), out)
                }
                out.append('}')
            }
        }
    }

    private fun writePrimitive(
        primitive: JsonPrimitive,
        out: StringBuilder,
    ) {
        if (primitive.isString) {
            writeString(primitive.content, out)
            return
        }
        val bool = primitive.booleanOrNull
        if (bool != null) {
            out.append(if (bool) "true" else "false")
            return
        }
        val number =
            requireNotNull(
                primitive.content.toDoubleOrNull(),
            ) { "Kanonski JSON ne podrzava primitiv ${primitive.content}" }
        out.append(formatNumber(number))
    }

    /** JSON.stringify escape: `"`, `\`, kontrolni znakovi, usamljeni surogati kao `\udxxx` (mala slova). */
    private fun writeString(
        text: String,
        out: StringBuilder,
    ) {
        out.append('"')
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' -> out.append("\\\"")
                c == '\\' -> out.append("\\\\")
                c == '\b' -> out.append("\\b")
                c == '\u000C' -> out.append("\\f")
                c == '\n' -> out.append("\\n")
                c == '\r' -> out.append("\\r")
                c == '\t' -> out.append("\\t")
                c < ' ' -> appendUnicodeEscape(c, out)
                c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate() -> {
                    out.append(c).append(text[i + 1])
                    i++
                }
                c.isSurrogate() -> appendUnicodeEscape(c, out)
                else -> out.append(c)
            }
            i++
        }
        out.append('"')
    }

    private fun appendUnicodeEscape(
        c: Char,
        out: StringBuilder,
    ) {
        val v = c.code
        out.append("\\u")
        for (shift in intArrayOf(12, 8, 4, 0)) out.append(HEX[(v ushr shift) and 0x0f])
    }
}
