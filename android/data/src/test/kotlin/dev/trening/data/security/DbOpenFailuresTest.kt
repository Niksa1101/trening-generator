package dev.trening.data.security

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.security.InvalidKeyException
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.IllegalBlockSizeException

/** Robolectric zbog Android klasa izuzetaka (stub android.jar ih ne može da napravi). */
@RunWith(RobolectricTestRunner::class)
class DbOpenFailuresTest {
    @Test
    fun keystoreGreskeSeMapirajuNaTipove() {
        val cases =
            mapOf(
                KeyPermanentlyInvalidatedException() to DbOpenFailure.KeyInvalidated,
                IllegalStateException("omotano", KeyPermanentlyInvalidatedException()) to DbOpenFailure.KeyInvalidated,
                UserNotAuthenticatedException() to DbOpenFailure.NotAuthenticated,
                IllegalBlockSizeException() to DbOpenFailure.NotAuthenticated,
                AEADBadTagException() to DbOpenFailure.KeyFileCorrupt,
                DbKeyFileCorruptException("magic") to DbOpenFailure.KeyFileCorrupt,
                UnrecoverableKeyException() to DbOpenFailure.KeyInvalidated,
                KeyStoreException() to DbOpenFailure.KeyInvalidated,
                InvalidKeyException() to DbOpenFailure.KeyInvalidated,
                IllegalStateException("nema zaključavanja") to DbOpenFailure.KeyInvalidated,
            )
        cases.forEach { (error, expected) ->
            assertEquals(error.toString(), expected, DbOpenFailures.fromKeystore(error))
        }
    }

    @Test
    fun greskeBazeSeMapirajuNaTipove() {
        val cases =
            mapOf(
                SQLiteNotADatabaseException("file is not a database") to DbOpenFailure.WrongKey,
                SQLiteException("file is not a database (code 26 SQLITE_NOTADB)") to DbOpenFailure.WrongKey,
                RuntimeException(SQLiteNotADatabaseException()) to DbOpenFailure.WrongKey,
                SQLiteDatabaseCorruptException("database disk image is malformed") to DbOpenFailure.DatabaseCorrupt,
                SQLiteException("disk I/O error") to DbOpenFailure.DatabaseCorrupt,
                IllegalStateException("Room cannot verify the data integrity") to DbOpenFailure.DatabaseCorrupt,
            )
        cases.forEach { (error, expected) ->
            assertEquals(error.toString(), expected, DbOpenFailures.fromDatabase(error))
        }
    }

    @Test
    fun samoNeautentifikovanoNeTraziOporavak() {
        val recovery =
            listOf(
                DbOpenFailure.KeyInvalidated,
                DbOpenFailure.KeyFileMissing,
                DbOpenFailure.KeyFileCorrupt,
                DbOpenFailure.WrongKey,
                DbOpenFailure.DatabaseCorrupt,
            )
        recovery.forEach { assertTrue(it.toString(), it.needsRecovery) }
        assertFalse(DbOpenFailure.NotAuthenticated.needsRecovery)
    }
}
