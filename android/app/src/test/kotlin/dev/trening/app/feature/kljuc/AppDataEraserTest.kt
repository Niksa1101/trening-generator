package dev.trening.app.feature.kljuc

import dev.trening.data.security.LocalDataWipe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** Brisanje svih podataka (T070, DB 7.3): redosled koraka i otpornost na neuspeh jednog koraka. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class AppDataEraserTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val directory: File get() = folder.root

    private val events = mutableListOf<String>()
    private lateinit var database: File
    private lateinit var keys: File

    private fun TestScope.eraser(
        cancelSteps: List<suspend () -> Unit> =
            listOf({ events += "timer" }, { events += "work" }, { events += "notifications" }),
        deleter: (File) -> Boolean = { it.delete() },
    ): AppDataEraser {
        database = File(directory, "databases/trening.db").also { it.parentFile?.mkdirs() }
        keys = File(directory, "no_backup/keys").also { it.mkdirs() }
        for (name in listOf("", "-wal", "-shm", "-journal")) File(database.path + name).writeText("x")
        for (name in listOf("db_key.bin", "db_key_escrow.bin", "backup_pw.bin")) File(keys, name).writeText("x")
        return AppDataEraser(
            cancelSteps = cancelSteps,
            wipe =
                LocalDataWipe(
                    database,
                    keys,
                    { events += "aliases" },
                    deleter = { file -> deleter(file).also { events += "file:${file.name}" } },
                ),
            clearPreferences = { events += "prefs" },
            releaseUriPermissions = { events += "saf" },
            io = StandardTestDispatcher(testScheduler),
        )
    }

    @Test
    fun `prekida poslove, brise bazu sa -wal i -shm, kljuceve, alias-e, podesavanja i SAF dozvole`() =
        runTest {
            val outcome = eraser().erase()

            assertEquals(EraseOutcome.DONE, outcome)
            val cancelled = events.indexOf("notifications")
            val firstFile = events.indexOfFirst { it.startsWith("file:") }
            assertTrue("poslovi se prekidaju pre brisanja fajlova: $events", cancelled in 0 until firstFile)
            assertEquals(listOf("timer", "work", "notifications"), events.take(3))
            assertTrue(events.indexOf("aliases") > events.indexOf("file:db_key.bin"))
            assertEquals(listOf("prefs", "saf"), events.takeLast(2))
            assertEquals(
                emptyList<String>(),
                database.parentFile
                    ?.list()
                    .orEmpty()
                    .toList(),
            )
            assertFalse(keys.exists())
        }

    @Test
    fun `neuspeh jednog koraka prekidanja ne zaustavlja brisanje`() =
        runTest {
            val outcome =
                eraser(
                    cancelSteps =
                        listOf(
                            { throw IllegalStateException("WorkManager nije inicijalizovan") },
                            { events += "notifications" },
                        ),
                ).erase()

            assertEquals(EraseOutcome.DONE, outcome)
            assertTrue("notifications" in events)
            assertFalse(keys.exists())
        }

    @Test
    fun `ako se baza ne obrise, kljucevi, podesavanja i dozvole ostaju`() =
        runTest {
            val outcome = eraser(deleter = { it.name != "trening.db-wal" && it.delete() }).erase()

            assertEquals(EraseOutcome.DATABASE_NOT_DELETED, outcome)
            assertTrue("ključ ostaje da baza ostane čitljiva", File(keys, "db_key.bin").exists())
            assertFalse("prefs" in events)
            assertFalse("saf" in events)
            assertFalse("aliases" in events)
        }

    @Test
    fun `neobrisan kljuc se prijavljuje, a ostalo se brise`() =
        runTest {
            val outcome = eraser(deleter = { it.name != "backup_pw.bin" && it.delete() }).erase()

            assertEquals(EraseOutcome.KEYS_NOT_DELETED, outcome)
            assertTrue("prefs" in events)
            assertTrue("saf" in events)
            assertTrue("aliases" in events)
        }
}
