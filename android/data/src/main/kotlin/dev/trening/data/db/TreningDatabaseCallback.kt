package dev.trening.data.db

import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.DbConstraints
import java.time.Clock
import java.util.UUID

/**
 * `onCreate`: jedini seed (`app_meta`, DB 6.3) i instalacija `chk_*`/`imm_*` triggera.
 * `onOpen`: `foreign_keys = ON` i `secure_delete = ON` (DB 1.7).
 *
 * Sat, provere i generator id-ja se ubrizgavaju (podrazumevano sistemski, sve provere), da testovi budu
 * deterministični; Robolectric testovi prosleđuju `DbConstraints.withoutJson`.
 */
class TreningDatabaseCallback(
    private val clock: Clock = Clock.systemUTC(),
    private val constraints: List<Constraint> = DbConstraints.all,
    private val newInstallationId: () -> String = { UUID.randomUUID().toString() },
) : RoomDatabase.Callback() {
    override fun onCreate(db: SupportSQLiteDatabase) {
        DbConstraints.reinstall(db, constraints)
        db.execSQL(
            "INSERT INTO app_meta (id, installation_id, created_at, created_schema_version) VALUES (1, ?, ?, ?)",
            arrayOf<Any>(newInstallationId(), clock.millis(), TreningDatabase.VERSION),
        )
    }

    override fun onOpen(db: SupportSQLiteDatabase) {
        // PRAGMA koji vraćaju red se izvršavaju kroz query (execSQL bi bacio izuzetak na nekim verzijama).
        db.query("PRAGMA foreign_keys = ON").use { it.moveToFirst() }
        db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
    }
}
