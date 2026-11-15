package dev.trening.data.backup

import java.text.Normalizer

/** Ishod provere backup lozinke (PRD F12.6). Namerno bez teksta lozinke, da ne procuri u log. */
sealed interface PasswordCheck {
    data object Valid : PasswordCheck

    data class TooShort(
        val minLength: Int,
        val length: Int,
    ) : PasswordCheck

    data object Mismatch : PasswordCheck
}

/** Pravila backup lozinke: najmanje 12 znakova, NFC / UTF-8, oba unosa jednaka. */
object BackupPasswordPolicy {
    const val MIN_LENGTH: Int = 12

    /** NFC normalizacija; ista lozinka kucana složeno ili rastavljeno daje isti ključ. */
    fun normalize(password: String): String = Normalizer.normalize(password, Normalizer.Form.NFC)

    /** Dužina u Unicode code point-ovima posle NFC normalizacije. */
    fun length(password: String): Int = normalize(password).let { it.codePointCount(0, it.length) }

    /** Prvo dužina (kratka lozinka), zatim poklapanje oba unosa; poređenje je posle NFC normalizacije. */
    fun validate(
        password: String,
        confirmation: String,
    ): PasswordCheck {
        val normalized = normalize(password)
        val length = normalized.codePointCount(0, normalized.length)
        return when {
            length < MIN_LENGTH -> PasswordCheck.TooShort(MIN_LENGTH, length)
            normalized != normalize(confirmation) -> PasswordCheck.Mismatch
            else -> PasswordCheck.Valid
        }
    }

    /** NFC UTF-8 bajtovi za KDF. Pozivalac briše niz posle upotrebe. */
    internal fun toKeyBytes(password: String): ByteArray = normalize(password).toByteArray(Charsets.UTF_8)
}
