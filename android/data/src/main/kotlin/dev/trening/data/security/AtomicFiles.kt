package dev.trening.data.security

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption

/**
 * Atomski upis malog fajla sa ključem: privremeni fajl + `fsync` + preimenovanje + best-effort `fsync` foldera
 * (da preimenovanje preživi pad napajanja). Privremeni fajl se briše kad upis ne uspe. Koriste ga `db_key.bin`,
 * `db_key_escrow.bin` i `backup_pw.bin`.
 */
internal object AtomicFiles {
    fun write(
        file: File,
        bytes: ByteArray,
    ) {
        val dir = file.parentFile ?: throw IOException("${file.name} nema roditeljski folder")
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("folder ključeva ne može da se napravi")
        val tmp = File(dir, file.name + ".tmp")
        try {
            FileOutputStream(tmp).use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            Files.move(
                tmp.toPath(),
                file.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE,
            )
        } finally {
            // Posle uspešnog preimenovanja fajla više nema (delete je bez efekta); posle greške ne ostaje otpad.
            tmp.delete()
        }
        syncDirectory(dir)
    }

    /** `fsync` foldera; best-effort, jer neke platforme (npr. Windows JVM) ne dozvoljavaju otvaranje foldera. */
    private fun syncDirectory(dir: File) {
        try {
            FileChannel.open(dir.toPath(), StandardOpenOption.READ).use { it.force(true) }
        } catch (_: IOException) {
            // Preimenovanje je već atomsko; samo trajnost posle pada napajanja nije zagarantovana.
        } catch (_: UnsupportedOperationException) {
        }
    }
}
