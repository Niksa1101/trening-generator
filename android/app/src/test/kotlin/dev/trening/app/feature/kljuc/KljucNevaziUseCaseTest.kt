package dev.trening.app.feature.kljuc

import dev.trening.app.lock.AuthOutcome
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.RecoverOutcome
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.LocalDataWipe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

/**
 * `KljucNevazi` (T070, AT32): opcije po grešci, otključavanje escrow-om, "Počni od nule" i garancija da se fajl
 * baze ne briše bez potvrde ("OBRIŠI") ni pri pogrešnoj lozinki.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KljucNevaziUseCaseTest {
    @TempDir
    lateinit var directory: File

    private val password = "tačna konjska baterija"
    private val dbKey = ByteArray(32) { (it * 3 + 1).toByte() }
    private val authenticator = CipherAuthenticator { AuthOutcome.Success(it) }
    private val sessions = FakeKljucSessions()
    private val eraser = FakeEraser()

    private fun TestScope.useCase(
        escrowPassword: String? = password,
        databaseExists: Boolean = true,
        eraser: DataEraser = this@KljucNevaziUseCaseTest.eraser,
    ) = KljucNevaziUseCase(
        escrow = escrowStore(directory, escrowPassword, dbKey.copyOf()),
        databaseExists = { databaseExists },
        sessions = sessions,
        eraser = eraser,
        scope = backgroundScope,
        io = StandardTestDispatcher(testScheduler),
    )

    private val keyProblems =
        listOf(DbOpenFailure.KeyInvalidated, DbOpenFailure.KeyFileMissing, DbOpenFailure.KeyFileCorrupt)

    @Test
    fun `lozinka se nudi samo kad je problem u kljucu, baza i escrow postoje`() =
        runTest {
            keyProblems.forEach {
                assertTrue(useCase().options(it).canUnlockWithPassword, "$it")
            }
            assertTrue(useCase().options(DbOpenFailure.WrongKey).canUnlockWithPassword)
            // Ključ je dobar, baza nije: escrow ne pomaže.
            assertFalse(useCase().options(DbOpenFailure.DatabaseCorrupt).canUnlockWithPassword)
            assertFalse(useCase(escrowPassword = null).options(DbOpenFailure.KeyInvalidated).canUnlockWithPassword)
            assertFalse(useCase(databaseExists = false).options(DbOpenFailure.KeyInvalidated).canUnlockWithPassword)
        }

    @Test
    fun `restore pravi nov Keystore kljuc samo kad stari ne vazi`() =
        runTest {
            keyProblems.forEach { assertTrue(useCase().options(it).restoreReplacesKek, "$it") }
            listOf(DbOpenFailure.WrongKey, DbOpenFailure.DatabaseCorrupt).forEach {
                assertFalse(useCase().options(it).restoreReplacesKek, "$it")
            }
        }

    @Test
    fun `pocni od nule se nudi samo za greske koje traze oporavak`() =
        runTest {
            val all = DbOpenFailure::class.sealedSubclasses.map { requireNotNull(it.objectInstance) }
            all.forEach { failure ->
                assertEquals(failure.needsRecovery, useCase().options(failure).canStartOver, "$failure")
            }
            // Prolazne greške i SchemaMismatch nikad ne nude brisanje (D140).
            listOf(
                DbOpenFailure.NotAuthenticated,
                DbOpenFailure.KeystoreUnavailable,
                DbOpenFailure.SchemaMismatch,
                DbOpenFailure.KeyFileWriteFailed,
            ).forEach { assertFalse(useCase().options(it).canStartOver, "$it") }
        }

    @Test
    fun `tacna lozinka daje kljuc iz escrow-a i otvara bazu`() =
        runTest {
            val result = useCase().unlockWithPassword(password, authenticator)

            assertEquals(PasswordUnlockResult.Opened, result)
            assertEquals(1, sessions.recoveredKeys.size)
            assertArrayEquals(dbKey, sessions.recoveredKeys.single())
            assertTrue(sessions.lastKeyIsWiped(), "ključ se briše posle upotrebe")
            assertEquals(0, eraser.calls)
        }

    @Test
    fun `pogresna lozinka ne menja nista i ne dira bazu`() =
        runTest {
            val result = useCase().unlockWithPassword("druga lozinka ovde", authenticator)

            assertEquals(PasswordUnlockResult.WrongPassword, result)
            assertTrue(sessions.recoveredKeys.isEmpty())
            assertEquals(0, sessions.replaceCalls)
            assertEquals(0, eraser.calls)
        }

    @Test
    fun `bez escrow-a nema otkljucavanja`() =
        runTest {
            val result = useCase(escrowPassword = null).unlockWithPassword(password, authenticator)

            assertEquals(PasswordUnlockResult.NoEscrow, result)
            assertTrue(sessions.recoveredKeys.isEmpty())
        }

    @Test
    fun `ishodi oporavka se prevode u ishode ekrana`() =
        runTest {
            sessions.recoverOutcome = RecoverOutcome.Failed(DbOpenFailure.NotAuthenticated)
            assertEquals(PasswordUnlockResult.NotAuthenticated, useCase().unlockWithPassword(password, authenticator))

            sessions.recoverOutcome = RecoverOutcome.Failed(DbOpenFailure.WrongKey)
            assertEquals(
                PasswordUnlockResult.Failed(DbOpenFailure.WrongKey),
                useCase().unlockWithPassword(password, authenticator),
            )

            sessions.recoverOutcome = RecoverOutcome.Busy
            assertEquals(PasswordUnlockResult.Busy, useCase().unlockWithPassword(password, authenticator))
        }

    @Test
    fun `pocni od nule brise tek posle kucanja reci i unutar zamene baze`() =
        runTest {
            val useCase = useCase()

            listOf("", "obriši", "OBRISI", "obrisi sve", "DA").forEach {
                assertEquals(
                    StartOverResult.NotConfirmed,
                    useCase.startOver(it, DbOpenFailure.KeyInvalidated),
                    "'$it'",
                )
            }
            assertEquals(0, eraser.calls)
            assertEquals(0, sessions.replaceCalls)

            assertEquals(StartOverResult.Started, useCase.startOver("OBRIŠI", DbOpenFailure.KeyInvalidated))
            assertEquals(1, eraser.calls)
            assertEquals(1, sessions.replaceCalls)
        }

    @Test
    fun `pocni od nule se odbija za greske koje nisu kvar kljuca ni baze`() =
        runTest {
            listOf(
                DbOpenFailure.NotAuthenticated,
                DbOpenFailure.KeystoreUnavailable,
                DbOpenFailure.SchemaMismatch,
                DbOpenFailure.KeyFileWriteFailed,
                DbOpenFailure.KeyFileReadFailed,
            ).forEach {
                assertEquals(StartOverResult.NotAllowed, useCase().startOver("OBRIŠI", it), "$it")
            }
            assertEquals(0, eraser.calls)
            assertEquals(0, sessions.replaceCalls)
        }

    @Test
    fun `neuspelo brisanje i zauzeta kapija se prijavljuju`() =
        runTest {
            eraser.outcome = EraseOutcome.DATABASE_NOT_DELETED
            assertEquals(
                StartOverResult.Failed(EraseOutcome.DATABASE_NOT_DELETED),
                useCase().startOver("OBRIŠI", DbOpenFailure.WrongKey),
            )
            sessions.replaceReturnsNull = true
            assertEquals(StartOverResult.Busy, useCase().startOver("OBRIŠI", DbOpenFailure.WrongKey))
        }

    @Test
    fun `fajl baze se ne brise bez potvrde, a brise se posle nje`() =
        runTest {
            val database = File(directory, "databases/trening.db").also { it.parentFile?.mkdirs() }
            database.writeText("sifrovano")
            val keys = File(directory, "keys").also { it.mkdirs() }
            File(keys, "db_key.bin").writeText("kljuc")
            val erase =
                AppDataEraser(
                    cancelSteps = emptyList(),
                    wipe = LocalDataWipe(database, keys, {}),
                    clearPreferences = {},
                    releaseUriPermissions = {},
                    io = StandardTestDispatcher(testScheduler),
                )
            val useCase = useCase(eraser = erase)

            useCase.unlockWithPassword("pogresna lozinka ovde", authenticator)
            useCase.startOver("", DbOpenFailure.KeyInvalidated)
            useCase.startOver("obriši", DbOpenFailure.KeyInvalidated)
            useCase.startOver("OBRIŠI", DbOpenFailure.KeystoreUnavailable)
            assertTrue(database.exists(), "baza ostaje bez potvrde")
            assertTrue(File(keys, "db_key.bin").exists())

            assertEquals(StartOverResult.Started, useCase.startOver("OBRIŠI", DbOpenFailure.KeyInvalidated))
            assertFalse(database.exists())
            assertFalse(keys.exists())
        }
}
