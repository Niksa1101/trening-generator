package dev.trening.engine.canonical

/**
 * Broj kako ga JS ispisuje u `${x}` (poruke gresaka, port TS): `NaN`, `Infinity`, `-Infinity`, inace
 * ECMAScript `Number::toString` ([Canonical.formatNumber]: ceo broj bez ".0", `-0` je `0`).
 */
fun jsNumberToString(x: Double): String =
    when {
        x.isNaN() -> "NaN"
        x == Double.POSITIVE_INFINITY -> "Infinity"
        x == Double.NEGATIVE_INFINITY -> "-Infinity"
        else -> Canonical.formatNumber(x)
    }
