package dev.trening.data.security

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class KeyWipeTest {
    @Test
    fun `wipe postavlja sve bajtove na nulu`() {
        val key = ByteArray(32) { (it + 1).toByte() }
        assertFalse(key.isWiped())
        key.wipe()
        assertTrue(key.isWiped())
        assertEquals(32, key.size)
    }

    @Test
    fun `wipe brise i znakove`() {
        val chars = "tajna".toCharArray()
        chars.wipe()
        assertTrue(chars.all { it == '\u0000' })
    }

    @Test
    fun `useAndWipe vraca rezultat i brise niz`() {
        val key = ByteArray(4) { 9 }
        val sum = key.useAndWipe { it.sum() }
        assertEquals(36, sum)
        assertTrue(key.isWiped())
    }

    @Test
    fun `useAndWipe brise niz i kad blok baci izuzetak`() {
        val key = ByteArray(4) { 9 }
        assertThrows(IllegalStateException::class.java) { key.useAndWipe { error("pad") } }
        assertTrue(key.isWiped())
    }

    @Test
    fun `SQLCipher passphrase je x' + 64 hex + '`() {
        val key = ByteArray(32) { (it * 8).toByte() }
        val passphrase = SqlCipherKey.passphrase(key)
        val expected =
            "x'" + key.joinToString("") { "%02x".format(it.toInt() and 0xFF) } + "'"
        assertEquals(67, passphrase.size)
        assertArrayEquals(expected.toByteArray(Charsets.US_ASCII), passphrase)
        // Ulaz se ne menja (briše ga pozivalac).
        assertFalse(key.isWiped())
    }

    @Test
    fun `SQLCipher passphrase odbija kljuc pogresne duzine`() {
        assertThrows(IllegalArgumentException::class.java) { SqlCipherKey.passphrase(ByteArray(16)) }
    }
}
