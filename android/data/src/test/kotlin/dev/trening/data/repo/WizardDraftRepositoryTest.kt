package dev.trening.data.repo

import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.engine.model.WizardStep
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class WizardDraftRepositoryTest {
    private lateinit var db: TreningDatabase
    private var clock = Instant.parse("2026-11-21T08:00:00Z")
    private var keys = 0
    private lateinit var repo: WizardDraftRepository

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        repo = WizardDraftRepository(db, now = { clock }, newCompletionKey = { "kljuc-${++keys}" })
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `bez nacrta load vraca null`() =
        runBlocking {
            assertNull(repo.load())
            assertNull(repo.observe().first())
        }

    @Test
    fun `prvi upis pravi nacrt sa kljucem zavrsetka`() =
        runBlocking {
            val saved = repo.save(WizardStep.GOALS, """{"a":1}""")
            assertEquals("kljuc-1", saved.completionKey)
            assertEquals(1, saved.version)
            assertEquals(clock, saved.startedAt)
            assertEquals(saved, repo.load())
        }

    @Test
    fun `sledeci upisi cuvaju kljuc i pocetak a dizu verziju`() =
        runBlocking {
            val first = repo.save(WizardStep.GOALS, "{}")
            clock = clock.plusSeconds(60)
            val second = repo.save(WizardStep.STATE, """{"b":2}""")
            val stored = checkNotNull(repo.load())
            assertEquals(first.completionKey, stored.completionKey)
            assertEquals(first.startedAt, stored.startedAt)
            assertEquals(clock, stored.updatedAt)
            assertEquals(2, stored.version)
            assertEquals(WizardStep.STATE, stored.step)
            assertEquals("""{"b":2}""", stored.payloadJson)
            assertEquals(second, stored)
            assertEquals(1, keys)
        }

    @Test
    fun `nacrt prezivljava ponovno otvaranje repozitorijuma`() =
        runBlocking {
            repo.save(WizardStep.TOLERATED, """{"x":true}""")
            val reopened = WizardDraftRepository(db, now = { clock })
            val stored = checkNotNull(reopened.load())
            assertEquals(WizardStep.TOLERATED, stored.step)
            assertEquals("""{"x":true}""", stored.payloadJson)
        }
}
