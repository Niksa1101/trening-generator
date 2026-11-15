package dev.trening.data.backup

import kotlinx.serialization.Serializable

/** Nešifrovani, ali autentifikovani (AAD) header `.tgbak` fajla. Bez zdravstvenih podataka (D99). */
@Serializable
data class BackupHeader(
    val format: Int,
    /** ISO-8601 UTC, npr. `2026-11-14T08:26:40Z`. */
    val createdAt: String,
    val appVersion: String,
    val schemaVersion: Int,
    val engineVersion: String,
    val kdf: KdfHeader,
    val cipher: CipherHeader,
) {
    @Serializable
    data class KdfHeader(
        val alg: String,
        /** Memorija u KiB (65536 = 64 MiB). */
        val m: Int,
        val t: Int,
        val p: Int,
        /** Base64 (16 B). */
        val salt: String,
    ) {
        val params: KdfParams get() = KdfParams(memoryKiB = m, iterations = t, parallelism = p)
    }

    @Serializable
    data class CipherHeader(
        val alg: String,
        /** Base64 (12 B). */
        val nonce: String,
    )
}
