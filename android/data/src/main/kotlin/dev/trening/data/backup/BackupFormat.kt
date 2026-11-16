package dev.trening.data.backup

/** Konstante `.tgbak` formata (D99, TECH 7.1-7.2). Nema Android ni Room zavisnosti. */
object BackupFormat {
    /** Prva 4 bajta fajla. */
    val MAGIC: ByteArray = byteArrayOf('T'.code.toByte(), 'G'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())

    /** Najviši format koji ova verzija čita i piše (bajt posle magic-a i `format` u header-u). */
    const val CURRENT_FORMAT: Int = 1

    /** `format` u JSON payload-u. */
    const val PAYLOAD_FORMAT_ID: String = "trening-backup"

    const val KDF_ALG: String = "argon2id"
    const val CIPHER_ALG: String = "AES-256-GCM"

    const val SALT_BYTES: Int = 16
    const val NONCE_BYTES: Int = 12
    const val KEY_BYTES: Int = 32
    const val TAG_BYTES: Int = 16

    /** Header dužina je `u16`. */
    const val MAX_HEADER_BYTES: Int = 0xFFFF

    /** Gornja granica raspakovanog payload-a (zaštita od gzip bombe); stvarni backup je reda MB. */
    const val MAX_PLAINTEXT_BYTES: Int = 256 * 1024 * 1024

    const val FILE_EXTENSION: String = ".tgbak"
}

/**
 * Argon2id parametri. Čitanje prihvata samo razuman opseg ([isReadable]), jer su parametri
 * u (još neautentifikovanom) header-u pa bi inače izmenjen fajl mogao da traži proizvoljno mnogo memorije.
 */
data class KdfParams(
    val memoryKiB: Int,
    val iterations: Int,
    val parallelism: Int,
) {
    val isReadable: Boolean
        get() =
            parallelism in MIN_P..MAX_P &&
                iterations in MIN_T..MAX_T &&
                memoryKiB in (MIN_M_PER_LANE * parallelism)..MAX_M_KIB

    companion object {
        /** TECH 7.2: m = 64 MiB, t = 3, p = 1. */
        val PRODUCTION: KdfParams = KdfParams(memoryKiB = 64 * 1024, iterations = 3, parallelism = 1)

        const val MIN_P: Int = 1
        const val MAX_P: Int = 8
        const val MIN_T: Int = 1
        const val MAX_T: Int = 16
        const val MIN_M_PER_LANE: Int = 8

        /** 128 MiB: duplo od produkcionih 64 MiB, ali ispod granice na kojoj ART/Android ruši proces (D114). */
        const val MAX_M_KIB: Int = 128 * 1024
    }
}
