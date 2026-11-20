package dev.trening.data.security

/**
 * SQLCipher raw ključ (TECH 6.3): passphrase `x'<64 hex>'` kao ASCII bajtovi, pa SQLCipher ne radi
 * PBKDF2 (ključ je već 32 nasumična bajta). Pravi se bez `String`-a, da ključ ne ostane u nepromenljivom
 * objektu; pozivalac briše rezultat ([wipe]).
 */
object SqlCipherKey {
    const val PASSPHRASE_SIZE = 3 + DbKeyFile.DB_KEY_SIZE * 2

    private val HEX = "0123456789abcdef".toByteArray(Charsets.US_ASCII)

    fun passphrase(dbKey: ByteArray): ByteArray {
        require(dbKey.size == DbKeyFile.DB_KEY_SIZE) { "Ključ baze mora imati ${DbKeyFile.DB_KEY_SIZE} B" }
        val out = ByteArray(PASSPHRASE_SIZE)
        out[0] = 'x'.code.toByte()
        out[1] = '\''.code.toByte()
        dbKey.forEachIndexed { i, b ->
            val v = b.toInt() and 0xFF
            out[2 + i * 2] = HEX[v ushr 4]
            out[3 + i * 2] = HEX[v and 0x0F]
        }
        out[PASSPHRASE_SIZE - 1] = '\''.code.toByte()
        return out
    }
}
