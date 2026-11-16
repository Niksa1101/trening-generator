package dev.trening.data.security

import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import javax.crypto.AEADBadTagException
import javax.crypto.IllegalBlockSizeException

/**
 * Zašto ključ ili baza ne mogu da se otvore (TECH 6.4). Nijedan slučaj nije pad aplikacije: T070
 * prikazuje `KljucNevazi` za sve osim [NotAuthenticated], koji samo traži ponovnu potvrdu (T034).
 */
sealed interface DbOpenFailure {
    /** `true` kad app treba da ponudi oporavak (`KljucNevazi`), a ne samo novi pokušaj otključavanja. */
    val needsRecovery: Boolean get() = true

    /** Keystore ključ je poništen ili nestao (uklonjeno zaključavanje ekrana, obrisan alias). */
    data object KeyInvalidated : DbOpenFailure

    /** `db_key.bin` ne postoji. */
    data object KeyFileMissing : DbOpenFailure

    /** `db_key.bin` nije u formatu ili GCM tag ne prolazi. */
    data object KeyFileCorrupt : DbOpenFailure

    /** SQLCipher odbija ključ (prva stranica se ne dešifruje). Oštećena prva stranica izgleda isto. */
    data object WrongKey : DbOpenFailure

    /** Ključ je prihvaćen, ali fajl baze je oštećen ili ne može da se otvori. */
    data object DatabaseCorrupt : DbOpenFailure

    /** Korisnik nije potvrdio identitet za ovu operaciju (otkazan ili istekao prompt); nije trajno. */
    data object NotAuthenticated : DbOpenFailure {
        override val needsRecovery: Boolean get() = false
    }
}

/** Rezultat operacije nad ključem ili bazom: vrednost ili tipizirana greška, nikad izuzetak ka UI-u. */
sealed interface OpenResult<out T> {
    data class Success<T>(
        val value: T,
    ) : OpenResult<T>

    data class Failure(
        val failure: DbOpenFailure,
    ) : OpenResult<Nothing>
}

/** Vrednost ili `null` (za kod kome greška nije bitna, npr. testovi). */
fun <T> OpenResult<T>.getOrNull(): T? = (this as? OpenResult.Success)?.value

/** Mapiranje izuzetaka Keystore-a, JCA i SQLCipher-a u [DbOpenFailure] (čista funkcija, JVM testovi). */
object DbOpenFailures {
    /** Greška pri pristupu Keystore ključu ili umotavanju (`Cipher.init`, `doFinal`, `KeyStore.getKey`). */
    fun fromKeystore(error: Throwable): DbOpenFailure =
        when {
            error.hasCause<KeyPermanentlyInvalidatedException>() -> DbOpenFailure.KeyInvalidated
            error.hasCause<UserNotAuthenticatedException>() -> DbOpenFailure.NotAuthenticated
            error is DbKeyFileCorruptException -> DbOpenFailure.KeyFileCorrupt
            error is AEADBadTagException -> DbOpenFailure.KeyFileCorrupt
            // Keystore bez potvrde za auth-bound ključ na `doFinal` baca IllegalBlockSizeException.
            error is IllegalBlockSizeException -> DbOpenFailure.NotAuthenticated
            // UnrecoverableKeyException, KeyStoreException, InvalidKeyException, nestao alias i ostalo:
            // ključ ne može da se upotrebi, pa ide oporavak.
            else -> DbOpenFailure.KeyInvalidated
        }

    /** Greška pri otvaranju SQLCipher baze kroz Room. */
    fun fromDatabase(error: Throwable): DbOpenFailure =
        when {
            error.hasCause<SQLiteNotADatabaseException>() -> DbOpenFailure.WrongKey
            error.hasCause<SQLiteDatabaseCorruptException>() -> DbOpenFailure.DatabaseCorrupt
            error.causes().any { it is SQLiteException && it.message.orEmpty().contains(NOT_A_DATABASE) } ->
                DbOpenFailure.WrongKey
            else -> DbOpenFailure.DatabaseCorrupt
        }

    private const val NOT_A_DATABASE = "file is not a database"

    private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause.takeIf { c -> c !== it } }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean = causes().any { it is T }
}
