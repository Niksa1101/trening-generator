package dev.trening.engine.formula

import kotlin.math.ceil
import kotlin.math.floor

// JS aritmetika koju engine mora da ponovi bit-po-bit (TECH 4.3). `kotlin.math.round` je ZABRANJEN
// (half-even); JS `Math.round` zaokruzuje polovinu nagore. Provera: grep + JsMathTest.

/** Preciznost na koju se zaokruzuje pre ceil-a (0.6 x 45 = 27.000000000000004 -> 27). */
const val FLOAT_PRECISION: Double = 1e9

/**
 * JS `Math.round`: polovina ide nagore (`-2.5 -> -2`, `2.5 -> 3`), NaN i beskonacnost prolaze.
 * Isto sto i `floor(x + 0.5)` (TECH 4.3), ali bez dve greske tog izraza: `x + 0.5` pri
 * `0.49999999999999994` daje 1, a pri |x| >= 2^52 menja ceo broj; JS `Math.round` ni jedno ni drugo.
 */
fun jsRound(x: Double): Double {
    if (x.isNaN() || x.isInfinite()) return x
    val f = floor(x)
    return if (x - f >= 0.5) f + 1.0 else f
}

/** `jsRound` kao ceo broj (TS `number` koji se koristi kao broj ponavljanja, serija ili sekundi). */
fun jsRoundInt(x: Double): Int = jsRound(x).toInt()

/** Uklanja float sum (npr. 27.000000000000004 -> 27). */
fun normalize(x: Double): Double = jsRound(x * FLOAT_PRECISION) / FLOAT_PRECISION

/** Procenat na 2 decimale (DB `numeric(4,2)`), npr. lakat zamena 16% x 0.8 = 12.8% -> 13%. */
fun roundPct(x: Double): Double = jsRound(normalize(x * 100)) / 100

/** ceil(x) posle uklanjanja float suma. */
fun ceilSafe(x: Double): Int = ceil(normalize(x)).toInt()
