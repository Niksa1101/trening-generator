package dev.trening.app.format

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs

// Istorija (PRD F10): poredjenje maxeva i odradjenih serija. Port `history.ts`. Decimalni zarez, pravi minus.

/** Promena max-a izmedju dva retesta. */
data class MaxChange(
    val before: Int?,
    val after: Int?,
    val diff: Double?,
    val pct: Double?,
)

enum class MaxTrend { GORE, DOLE, ISTO, NEPOZNATO }

object History {
    private val symbols = DecimalFormatSymbols(Locale.ROOT).apply { decimalSeparator = ',' }

    /** Najvise 1 decimala, decimalni zarez ("12,5"). */
    private fun oneDecimal(v: Double): String = DecimalFormat("0.#", symbols).format(v)

    /** Predznak sa pravim minusom: "+3", "−2", "0". */
    fun signed(n: Double): String =
        when {
            n == 0.0 -> "0"
            n > 0 -> "+${oneDecimal(abs(n))}"
            else -> "−${oneDecimal(abs(n))}"
        }

    fun signed(n: Int): String = signed(n.toDouble())

    /** Promena u procentima: "+12,5 %", "−4 %", "0 %". */
    fun pctChange(pct: Double): String = "${signed(pct)} %"

    fun trend(m: MaxChange): MaxTrend {
        val d = m.diff ?: return MaxTrend.NEPOZNATO
        return if (d > 0) {
            MaxTrend.GORE
        } else if (d < 0) {
            MaxTrend.DOLE
        } else {
            MaxTrend.ISTO
        }
    }

    /** "12 → 15 (+3, +25 %)", "12 → —" (bez retesta), "— → 15". */
    fun maxChange(m: MaxChange): String {
        val base = "${m.before ?: "—"} → ${m.after ?: "—"}"
        val diff = m.diff ?: return base
        val parts = mutableListOf(signed(diff))
        m.pct?.let { parts += pctChange(it) }
        return "$base (${parts.joinToString(", ")})"
    }

    /** "412 / 520 serija (79,2 %)"; bez plana "Nema serija u planu". */
    fun setCompletion(
        done: Int,
        total: Int,
        pct: Double?,
    ): String {
        if (total == 0 || pct == null) return "Nema serija u planu"
        return "$done / $total serija (${oneDecimal(pct)} %)"
    }
}
