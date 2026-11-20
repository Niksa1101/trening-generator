package dev.trening.data.security

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

/** Kopira samo šifrovani fajl. SQLCipher poziva [beforeUpgrade] pre prvog upisa migracije. */
internal class MigrationBackup(
    private val database: File,
) {
    private var upgradeStarted = false
    private var backup: File? = null

    fun beforeUpgrade(oldVersion: Int) {
        upgradeStarted = true
        val copy = File(database.parentFile, "${database.name}.pre-v$oldVersion")
        copyAtomically(database, copy)
        backup = copy
        val prefix = "${database.name}.pre-v"
        database.parentFile?.listFiles()?.forEach { previous ->
            val version =
                previous.name
                    .takeIf { it.startsWith(prefix) }
                    ?.removePrefix(prefix)
                    ?.toIntOrNull()
            if (version != null && version != oldVersion) {
                previous.delete()
            }
        }
    }

    fun <T> open(
        closeDatabase: () -> Unit,
        openDatabase: () -> T,
    ): OpenResult<T> =
        try {
            OpenResult.Success(openDatabase())
        } catch (failure: IOException) {
            handleFailure(failure, closeDatabase)
        } catch (failure: RuntimeException) {
            handleFailure(failure, closeDatabase)
        }

    private fun handleFailure(
        failure: Exception,
        closeDatabase: () -> Unit,
    ): OpenResult.Failure {
        val closed = runCatching(closeDatabase).isSuccess
        if (!upgradeStarted) return OpenResult.Failure(DbOpenFailures.fromDatabase(failure))

        // Obnova ide posle zatvaranja konekcije, tako da stari journal ne može da menja vraćenu kopiju.
        if (closed) {
            backup?.let { copy ->
                runCatching {
                    Files.deleteIfExists(File("${database.path}-journal").toPath())
                    copyAtomically(copy, database)
                }
            }
        }
        return OpenResult.Failure(DbOpenFailure.SchemaMismatch)
    }

    private fun copyAtomically(
        source: File,
        destination: File,
    ) {
        val temp = File("${destination.path}.new")
        try {
            source.inputStream().use { input ->
                temp.outputStream().use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
            Files.move(temp.toPath(), destination.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}
