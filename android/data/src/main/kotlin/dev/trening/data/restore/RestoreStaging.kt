package dev.trening.data.restore

import android.content.Context
import android.database.SQLException
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import dev.trening.data.backup.BackupPayload
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.mapper.AuditDetails
import dev.trening.data.security.CipherOpenHelperFactory
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.DbOpenFailure
import dev.trening.data.security.OpenResult
import dev.trening.data.security.SecurePragmasHook
import dev.trening.data.security.SqlCipherKey
import dev.trening.data.security.wipe
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.io.IOException
import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Zašto restore ne može da nastavi, pre ikakve izmene lokalnih podataka. Nijedan slučaj ne nosi vrednosti iz backupa. */
sealed interface RestoreFailure {
    /** APK nema šemu [version] u `assets/schemas` (backup je iz verzije koju ova aplikacija ne poznaje). */
    data class UnknownSchema(
        val version: Int,
    ) : RestoreFailure

    /** Payload ne prolazi proveru ili ga baza odbija; [code] je kratak kod tabele/kolone, bez vrednosti. */
    data class InvalidData(
        val code: String,
    ) : RestoreFailure

    /** Privremena baza ne može da se otvori ili migrira do tekuće šeme. */
    data class MigrationFailed(
        val failure: DbOpenFailure,
    ) : RestoreFailure

    /** Disk: privremena baza ne može da se napravi (nema mesta, I/O). */
    data object Storage : RestoreFailure
}

class RestoreException(
    val failure: RestoreFailure,
) : Exception(failure.toString())

/** Pregled pre potvrde (PRD F12.7): datum backupa, verzija šeme, broj ciklusa i poslednji trening. */
data class RestorePreview(
    val backupCreatedAt: Instant,
    val schemaVersion: Int,
    val cycleCount: Int,
    /** Poslednji završen ili delimičan trening; `null` kad ga nema. */
    val lastTrainingDate: LocalDate?,
)

/**
 * Baze privremenog restore-a: pravljenje u šemi backupa i otvaranje Room-om (migracije do tekuće šeme). Dva
 * izvora: [SqlCipherRestoreDatabases] u aplikaciji, a JVM testovi prosleđuju običan SQLite bez ključa.
 */
interface RestoreDatabases {
    /** Pravi i puni privremenu bazu ključem [dbKey] (ne briše ga). Greške su [RestoreException]. */
    fun build(
        dbKey: ByteArray,
        schema: RestoreSchema,
        steps: List<RestoreStep>,
        installationId: String,
        nowEpochMs: Long,
    )

    /** Otvara privremenu bazu Room-om i primenjuje migracije do tekuće verzije; pozivalac zatvara. */
    fun openMigrated(dbKey: ByteArray): OpenResult<TreningDatabase>
}

/** Produkcija: SQLCipher sa raw ključem (TECH 6.3), isti `SecurePragmasHook` i fabrika kao živa baza. */
class SqlCipherRestoreDatabases(
    context: Context,
    private val files: RestoreFiles,
) : RestoreDatabases {
    private val appContext: Context = context.applicationContext

    override fun build(
        dbKey: ByteArray,
        schema: RestoreSchema,
        steps: List<RestoreStep>,
        installationId: String,
        nowEpochMs: Long,
    ) {
        DatabaseOpener.loadSqlCipher()
        val passphrase = SqlCipherKey.passphrase(dbKey)
        try {
            val factory = CipherOpenHelperFactory(SupportOpenHelperFactory(passphrase, SecurePragmasHook, false))
            RestoreTemp.build(
                factory,
                SupportSQLiteOpenHelper.Configuration.builder(appContext).name(files.temp.name),
                schema,
                steps,
                installationId,
                nowEpochMs,
            )
        } finally {
            passphrase.wipe()
        }
    }

    override fun openMigrated(dbKey: ByteArray): OpenResult<TreningDatabase> =
        DatabaseOpener(appContext, files.temp.name).open(dbKey.copyOf())
}

/** Pravi i proverava privremenu bazu preko zadate fabrike (SQLCipher ili SQLite u testovima). */
object RestoreTemp {
    fun build(
        factory: SupportSQLiteOpenHelper.Factory,
        configuration: SupportSQLiteOpenHelper.Configuration.Builder,
        schema: RestoreSchema,
        steps: List<RestoreStep>,
        installationId: String,
        nowEpochMs: Long,
        constraintsFor: (Int) -> List<Constraint> = { DbConstraints.all },
    ) {
        val constraints = constraintsFor(schema.version)
        val lockedObservationGuard = constraints.singleOrNull { it.name == LOCKED_OBSERVATION_INSERT }
        val helper =
            RestoreDatabaseBuilder.open(factory, configuration, schema) {
                constraints.filterNot { it == lockedObservationGuard }
            }
        try {
            val db: SupportSQLiteDatabase = helper.writableDatabase
            RestoreDatabaseBuilder.insertRows(db, steps)
            // U praznu privremenu bazu se vraćaju i posmatranja koja su postojala pre zaključavanja baterije.
            lockedObservationGuard?.createSql()?.forEach(db::execSQL)
            RestoreDatabaseBuilder.insertAppMeta(db, installationId, nowEpochMs, schema.version)
            RestoreDatabaseBuilder.verify(db)
        } catch (e: RestoreInvalidException) {
            throw RestoreException(RestoreFailure.InvalidData(e.code))
        } catch (_: SQLException) {
            throw RestoreException(RestoreFailure.Storage)
        } catch (_: IOException) {
            throw RestoreException(RestoreFailure.Storage)
        } finally {
            helper.close()
        }
    }

    private const val LOCKED_OBSERVATION_INSERT = "imm_test_observation_locked_new"
}

/** Priprema i dovršavanje privremene baze restore-a; [RestoreStaging] je prava, testovi mogu da prosleđuju lažnu. */
interface RestoreStager {
    /** Gradi privremenu bazu iz [payload] i vraća pregled; baca [RestoreException]. */
    fun stage(
        payload: BackupPayload,
        dbKey: ByteArray,
        nowEpochMs: Long,
    ): RestorePreview

    /** Posle potvrde: `app_meta.restored_*` i audit `backup_restored` u privremenoj bazi. */
    suspend fun finalize(
        dbKey: ByteArray,
        schemaVersion: Int,
        backupCreatedAt: Instant,
        restoredAt: Instant,
        zone: ZoneId,
    )
}

/**
 * Priprema restore-a nad već dešifrovanim payload-om (TECH 7.6.3-7.6.5): validacija, privremena baza u šemi
 * backupa, `foreign_key_check`/`integrity_check`, migracije do tekuće verzije i pregled. Privremeni fajl je
 * [RestoreFiles.temp]; živa baza i ključevi se ovde nikad ne diraju. [finalize] se zove tek posle potvrde.
 */
class RestoreStaging(
    private val databases: RestoreDatabases,
    private val schemas: (String) -> InputStream?,
    private val newInstallationId: () -> String,
) : RestoreStager {
    /**
     * Gradi privremenu bazu iz [payload] i vraća pregled. Baca [RestoreException]; pozivalac briše privremene
     * fajlove ([RestoreSwap.discardPrepared]) i ključ kad ovo ne uspe.
     */
    override fun stage(
        payload: BackupPayload,
        dbKey: ByteArray,
        nowEpochMs: Long,
    ): RestorePreview {
        val schema =
            RestoreSchema.load(payload.schemaVersion, schemas)
                ?: throw RestoreException(RestoreFailure.UnknownSchema(payload.schemaVersion))
        val steps =
            try {
                RestorePayloadValidator.validate(payload, schema)
            } catch (e: RestoreInvalidException) {
                throw RestoreException(RestoreFailure.InvalidData(e.code))
            }
        databases.build(dbKey, schema, steps, newInstallationId(), nowEpochMs)
        val database =
            when (val opened = databases.openMigrated(dbKey)) {
                is OpenResult.Success -> opened.value
                is OpenResult.Failure -> throw RestoreException(RestoreFailure.MigrationFailed(opened.failure))
            }
        try {
            return preview(database.openHelper.readableDatabase, payload)
        } finally {
            database.close()
        }
    }

    /**
     * Posle potvrde: `app_meta.restored_*` i audit `backup_restored` (`source = restore`) u privremenoj bazi, pa
     * se tek ona zamenjuje (TECH 7.6.5, DB 7.2.6). Bez ovoga živa baza posle zamene ne bi imala trag o restore-u.
     */
    override suspend fun finalize(
        dbKey: ByteArray,
        schemaVersion: Int,
        backupCreatedAt: Instant,
        restoredAt: Instant,
        zone: ZoneId,
    ) {
        val database =
            when (val opened = databases.openMigrated(dbKey)) {
                is OpenResult.Success -> opened.value
                is OpenResult.Failure -> throw RestoreException(RestoreFailure.MigrationFailed(opened.failure))
            }
        try {
            RestoreDatabaseBuilder.markRestored(
                database.openHelper.writableDatabase,
                restoredAtEpochMs = restoredAt.toEpochMilli(),
                fromSchemaVersion = schemaVersion,
                backupCreatedAtEpochMs = backupCreatedAt.toEpochMilli(),
            )
            database.auditDao().insertAuditLog(
                AuditLogEntity(
                    entityType = AuditEntity.APP,
                    entityId = APP_ENTITY_ID,
                    event = EVENT_RESTORED,
                    source = ChangeSource.RESTORE,
                    detailsJson = AuditDetails.of { code("source_schema", "v$schemaVersion") }.json,
                    occurredAt = restoredAt,
                    localDate = restoredAt.atZone(zone).toLocalDate(),
                ),
            )
        } finally {
            database.close()
        }
    }

    private fun preview(
        db: SupportSQLiteDatabase,
        payload: BackupPayload,
    ): RestorePreview {
        val cycles = db.query("SELECT COUNT(*) FROM cycle").use { if (it.moveToFirst()) it.getInt(0) else 0 }
        val last =
            db
                .query("SELECT MAX(local_date) FROM session WHERE status IN ('completed', 'partial')")
                .use { if (it.moveToFirst() && !it.isNull(0)) it.getString(0) else null }
        return RestorePreview(
            backupCreatedAt = Instant.ofEpochMilli(payload.createdAtEpochMs),
            schemaVersion = payload.schemaVersion,
            cycleCount = cycles,
            lastTrainingDate = last?.let(LocalDate::parse),
        )
    }

    companion object {
        const val EVENT_RESTORED = "backup_restored"

        /** Isti `entity_id` kao ostali audit zapisi nivoa aplikacije (`backup_exported`). */
        const val APP_ENTITY_ID = 1L
    }
}
