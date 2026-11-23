package dev.trening.app.feature.kljuc

import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.RecoverOutcome
import dev.trening.app.lock.SessionSwap
import dev.trening.data.backup.KdfParams
import dev.trening.data.security.DbKeyEscrow
import dev.trening.data.security.DbKeyEscrowStore
import dev.trening.data.security.isWiped
import java.io.File

/** Lažne sesije: `recover` beleži kopiju ključa koji je dobio, `replaceDatabase` samo izvršava posao. */
class FakeKljucSessions : KljucNevaziSessions {
    var recoverOutcome: RecoverOutcome = RecoverOutcome.Opened
    val recoveredKeys = mutableListOf<ByteArray>()
    var replaceCalls = 0
    var replaceReturnsNull = false

    private var lastKey: ByteArray? = null

    override suspend fun recover(
        dbKey: ByteArray,
        authenticator: CipherAuthenticator,
    ): RecoverOutcome {
        recoveredKeys += dbKey.copyOf()
        lastKey = dbKey
        return recoverOutcome
    }

    fun lastKeyIsWiped(): Boolean = lastKey?.isWiped() == true

    override suspend fun <T> replaceDatabase(block: suspend () -> SessionSwap<T>): T? {
        replaceCalls++
        if (replaceReturnsNull) return null
        return block().value
    }
}

class FakeEraser(
    var outcome: EraseOutcome = EraseOutcome.DONE,
) : DataEraser {
    var calls = 0

    override suspend fun erase(): EraseOutcome {
        calls++
        return outcome
    }
}

/** Brz Argon2id (testovi); produkcioni parametri traju sekundu. */
val FastKdf = KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1)

fun escrowStore(
    directory: File,
    password: String? = null,
    dbKey: ByteArray = ByteArray(32) { (it + 1).toByte() },
): DbKeyEscrowStore {
    val store = DbKeyEscrowStore(File(directory, "keys/db_key_escrow.bin"))
    if (password != null) store.write(DbKeyEscrow.create(password, dbKey, FastKdf)) else store.delete()
    return store
}
