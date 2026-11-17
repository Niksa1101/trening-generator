package dev.trening.engine.canonical

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** `jsNumberToString` je JS `${x}` za poruke gresaka. */
class JsNumberTest {
    @Test
    fun `nekonacne vrednosti i NaN`() {
        assertEquals("NaN", jsNumberToString(Double.NaN))
        assertEquals("Infinity", jsNumberToString(Double.POSITIVE_INFINITY))
        assertEquals("-Infinity", jsNumberToString(Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `celi brojevi bez tacke, razlomci i eksponent kao u JS-u`() {
        assertEquals("0", jsNumberToString(0.0))
        assertEquals("0", jsNumberToString(-0.0))
        assertEquals("-1", jsNumberToString(-1.0))
        assertEquals("1.5", jsNumberToString(1.5))
        assertEquals("-0.1", jsNumberToString(-0.1))
        assertEquals("501.5", jsNumberToString(501.5))
        assertEquals("1e+21", jsNumberToString(1e21))
        assertEquals("1e-7", jsNumberToString(1e-7))
        assertEquals("100000000000000000000", jsNumberToString(1e20))
    }
}
