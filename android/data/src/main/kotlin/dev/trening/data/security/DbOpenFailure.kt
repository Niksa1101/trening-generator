package dev.trening.data.security

import android.database.SQLException
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteException
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.UserNotAuthenticatedException
import net.zetetic.database.sqlcipher.SQLiteNotADatabaseException
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.IllegalBlockSizeException

/**
 * Zašto ključ ili baza ne mogu da se otvore (TECH 6.4, 7.7). Nijedan slučaj nije pad aplikacije.
 *
 * Tri grupe, po [needsRecovery]:
 * - `true`: T070 prikazuje `KljucNevazi` (otključaj backup lozinkom, vrati iz backupa, počni od nule);
 * - `false` i prolazno ([NotAuthenticated], [KeystoreUnavailable], [KeyFileReadFailed], [KeyFileWriteFailed]):
 *   ponuditi novi pokušaj, nikad brisanje podataka;
 * - `false` i trajno do ažuriranja ([SchemaMismatch]): greška iz TECH 7.7 (ažuriraj APK, ponudi ručni backup),
 *   nikad "Počni od nule".
 */
sealed interface DbOpenFailure {
    /** `true` kad app treba da ponudi oporavak (`KljucNevazi`), a ne samo novi pokušaj ili ažuriranje. */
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

    /**
     * Keystore trenutno ne radi (sistemska greška, `KeyStoreException`, `ProviderException`): ključ nije
     * poništen, pa "pokušaj ponovo". Nestao alias i `KeyPermanentlyInvalidatedException` su [KeyInvalidated].
     */
    data object KeystoreUnavailable : DbOpenFailure {
        override val needsRecovery: Boolean get() = false
    }

    /** `db_key.bin` ne može da se upiše (I/O greška, pun disk); prethodni fajl ostaje. "Pokušaj ponovo". */
    data object KeyFileWriteFailed : DbOpenFailure {
        override val needsRecovery: Boolean get() = false
    }

    /** `db_key.bin` ne može da se pročita zbog I/O greške (ne zbog formata); fajl nije dokazano oštećen. */
    data object KeyFileReadFailed : DbOpenFailure {
        override val needsRecovery: Boolean get() = false
    }

    /**
     * Room odbija šemu: migracija ne postoji ili identity hash ne odgovara, a nema SQL greške u lancu uzroka.
     * Baza i ključ su ispravni; treba novija verzija APK-a (TECH 7.7), pa je oporavak brisanjem pogrešan.
     */
    data object SchemaMismatch : DbOpenFailure {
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
            // Ključ je trajno neupotrebljiv (Keystore ga ne može povratiti); nestao alias vraća `KeyManager`.
            error.hasCause<UnrecoverableKeyException>() -> DbOpenFailure.KeyInvalidated
            // KeyStoreException, ProviderException, InvalidKeyException i ostalo: ključ nije dokazano izgubljen,
            // pa "pokušaj ponovo", ne oporavak (brisanje podataka zbog prolazne greške je neprihvatljivo).
            else -> DbOpenFailure.KeystoreUnavailable
        }

    /**
     * Greška pri otvaranju SQLCipher baze kroz Room. Room-ov `IllegalStateException` (nema migracije, identity
     * hash) bez SQL greške u lancu uzroka je [DbOpenFailure.SchemaMismatch]; SQL greške su ključ ili oštećenje.
     */
    fun fromDatabase(error: Throwable): DbOpenFailure =
        when {
            error.hasCause<SQLiteNotADatabaseException>() -> DbOpenFailure.WrongKey
            error.hasCause<SQLiteDatabaseCorruptException>() -> DbOpenFailure.DatabaseCorrupt
            error.causes().any { it is SQLiteException && it.message.orEmpty().contains(NOT_A_DATABASE) } ->
                DbOpenFailure.WrongKey
            error.hasCause<SQLException>() -> DbOpenFailure.DatabaseCorrupt
            error.hasCause<IllegalStateException>() -> DbOpenFailure.SchemaMismatch
            else -> DbOpenFailure.DatabaseCorrupt
        }

    private const val NOT_A_DATABASE = "file is not a database"

    private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause.takeIf { c -> c !== it } }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean = causes().any { it is T }
}
