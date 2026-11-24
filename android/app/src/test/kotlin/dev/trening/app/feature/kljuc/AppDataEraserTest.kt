package dev.trening.app.feature.kljuc

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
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
    @Config(shadows = [FailingReleaseResolver::class])
    fun `neuspeh SAF oslobađanja ne preskace sledecu dozvolu`() {
        val resolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        val first = Uri.parse("content://backup/first")
        val second = Uri.parse("content://backup/second")
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        val write = Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val shadow = Shadow.extract<FailingReleaseResolver>(resolver)
        shadow.grant(first, read)
        shadow.grant(second, write)
        shadow.rejected = first

        releaseAllUriPermissions(resolver)

        assertEquals(listOf(first to read, second to write), shadow.releaseAttempts)
        assertEquals(listOf(first), resolver.persistedUriPermissions.map { it.uri })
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

@Implements(ContentResolver::class)
class FailingReleaseResolver {
    var rejected: Uri? = null
    val releaseAttempts = mutableListOf<Pair<Uri, Int>>()
    private val permissions = mutableMapOf<Uri, UriPermission>()

    fun grant(
        uri: Uri,
        flags: Int,
    ) {
        permissions[uri] =
            ReflectionHelpers.callConstructor(
                UriPermission::class.java,
                ClassParameter.from(Uri::class.java, uri),
                ClassParameter.from(Int::class.java, flags),
                ClassParameter.from(Long::class.java, 0L),
            )
    }

    @Implementation
    fun getPersistedUriPermissions(): List<UriPermission> = permissions.values.toList()

    @Implementation
    fun releasePersistableUriPermission(
        uri: Uri,
        modeFlags: Int,
    ) {
        releaseAttempts += uri to modeFlags
        if (uri == rejected) throw SecurityException("Test release failure")
        permissions.remove(uri)
    }
}
