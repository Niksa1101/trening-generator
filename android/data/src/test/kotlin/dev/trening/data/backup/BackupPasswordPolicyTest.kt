package dev.trening.data.backup

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class BackupPasswordPolicyTest {
    @Test
    fun `najmanje 12 znakova`() {
        assertEquals(PasswordCheck.Valid, BackupPasswordPolicy.validate("123456789012", "123456789012"))
        assertEquals(
            PasswordCheck.TooShort(minLength = 12, length = 11),
            BackupPasswordPolicy.validate("12345678901", "12345678901"),
        )
        assertEquals(PasswordCheck.TooShort(12, 0), BackupPasswordPolicy.validate("", ""))
    }

    @Test
    fun `dva razlicita unosa su Mismatch`() {
        assertEquals(PasswordCheck.Mismatch, BackupPasswordPolicy.validate("123456789012", "123456789013"))
        assertEquals(PasswordCheck.Mismatch, BackupPasswordPolicy.validate("123456789012", ""))
        assertEquals(PasswordCheck.Mismatch, BackupPasswordPolicy.validate("abcdefghijkl", "ABCDEFGHIJKL"))
    }

    @Test
    fun `kratka lozinka se prijavljuje pre neslaganja`() {
        assertEquals(PasswordCheck.TooShort(12, 5), BackupPasswordPolicy.validate("12345", "54321"))
    }

    @Test
    fun `NFC normalizacija se broji i poredi`() {
        val decomposed = "é".repeat(11)
        // 11 slozenih znakova: 22 UTF-16 jedinice, ali 11 znakova posle NFC.
        assertEquals(11, BackupPasswordPolicy.length(decomposed))
        assertEquals(PasswordCheck.TooShort(12, 11), BackupPasswordPolicy.validate(decomposed, decomposed))

        val twelveDecomposed = "é".repeat(12)
        val twelveComposed = "é".repeat(12)
        assertEquals(PasswordCheck.Valid, BackupPasswordPolicy.validate(twelveDecomposed, twelveComposed))
        assertEquals(twelveComposed, BackupPasswordPolicy.normalize(twelveDecomposed))
    }

    @Test
    fun `znakovi van BMP-a se broje kao jedan`() {
        val emoji = "💪".repeat(12)
        assertEquals(12, BackupPasswordPolicy.length(emoji))
        assertEquals(PasswordCheck.Valid, BackupPasswordPolicy.validate(emoji, emoji))
    }

    @Test
    fun `kljucni bajtovi su NFC UTF-8`() {
        val bytes = BackupPasswordPolicy.toKeyBytes("č")
        assertEquals(listOf<Byte>(0xC4.toByte(), 0x8D.toByte()), bytes.toList())
    }

    @Test
    fun `ishod provere ne sadrzi lozinku`() {
        val result = BackupPasswordPolicy.validate("tajna-lozinka", "druga-lozinka")
        assertFalse("tajna" in result.toString())
    }
}
