package dev.trening.data.security

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LocalDataWipeTest {
    @TempDir
    lateinit var root: File

    private val databaseDir get() = File(root, "databases").also { it.mkdirs() }
    private val keysDir get() = File(root, "no_backup/keys")

    private fun file(
        dir: File,
        name: String,
    ) = File(dir, name).also { it.writeText("x") }

    private fun fill() {
        for (suffix in listOf("", "-journal", "-wal", "-shm", ".restore-tmp", ".pre-restore", ".pre-v1")) {
            file(databaseDir, "trening.db$suffix")
        }
        keysDir.mkdirs()
        for (name in listOf("db_key.bin", "db_key.bin.new", "db_key_escrow.bin", "backup_pw.bin", "db_key.bin.tmp")) {
            file(keysDir, name)
        }
        file(databaseDir, "druga.db")
    }

    @Test
    fun `brise bazu sa pratecim fajlovima, ceo folder kljuceva i alias-e`() {
        fill()
        var aliasesDeleted = 0
        val wipe = LocalDataWipe(File(databaseDir, "trening.db"), keysDir, deleteKeystoreKeys = { aliasesDeleted++ })

        val result = wipe.wipe()

        assertTrue(result.complete)
        assertEquals(listOf("druga.db"), databaseDir.list().orEmpty().toList())
        assertFalse(keysDir.exists())
        assertEquals(1, aliasesDeleted)
    }

    @Test
    fun `radi i kad nista ne postoji`() {
        var aliasesDeleted = 0
        val wipe =
            LocalDataWipe(
                File(root, "databases/trening.db"),
                File(root, "keys"),
                deleteKeystoreKeys = { aliasesDeleted++ },
            )

        assertTrue(wipe.wipe().complete)
        assertEquals(1, aliasesDeleted)
    }

    @Test
    fun `ako se baza ne moze obrisati kljucevi i alias-i ostaju`() {
        fill()
        var aliasesDeleted = 0
        val wipe =
            LocalDataWipe(
                File(databaseDir, "trening.db"),
                keysDir,
                { aliasesDeleted++ },
                deleter = { file -> if (file.name.endsWith("-wal")) false else file.delete() },
            )

        val result = wipe.wipe()

        assertFalse(result.complete)
        assertTrue(result.databaseFailed)
        assertTrue(File(keysDir, "db_key.bin").exists())
        assertTrue(File(keysDir, "db_key_escrow.bin").exists())
        assertEquals(0, aliasesDeleted)
    }

    @Test
    fun `neuspelo brisanje kljuceva se prijavljuje, a alias-i se brisu`() {
        fill()
        var aliasesDeleted = 0
        val wipe =
            LocalDataWipe(
                File(databaseDir, "trening.db"),
                keysDir,
                { aliasesDeleted++ },
                deleter = { file -> if (file.name == "backup_pw.bin") false else file.delete() },
            )

        val result = wipe.wipe()

        assertTrue(result.keyFilesFailed)
        assertFalse(result.databaseFailed)
        assertEquals(1, aliasesDeleted)
        assertTrue(File(keysDir, "backup_pw.bin").exists())
    }
}
