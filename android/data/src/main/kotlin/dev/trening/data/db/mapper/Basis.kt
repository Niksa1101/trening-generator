package dev.trening.data.db.mapper

import dev.trening.engine.model.Pct
import kotlin.math.roundToInt

/** Jedinice baze (DB 1.4): procenat maxa je u basis points (10000 = 100%), da golden poređenje nema float grešku. */
object Basis {
    const val PER_UNIT = 10_000

    /** `0.6` -> `6000`, `0.425` -> `4250`. */
    fun toBp(pct: Pct): Int = (pct * PER_UNIT).roundToInt()

    /** `6000` -> `0.6`. Deljenje je tačno zaokruženo, pa `toPct(toBp(x)) == x` za svaki `x` sa najviše 4 decimale. */
    fun toPct(bp: Int): Pct = bp.toDouble() / PER_UNIT
}
