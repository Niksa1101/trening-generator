package dev.trening.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import dev.trening.data.db.converter.CommonConverters
import dev.trening.data.db.converter.InjuryConverters
import dev.trening.data.db.converter.MacrocycleConverters
import dev.trening.data.db.converter.PlanConverters
import dev.trening.data.db.converter.ProfileConverters
import dev.trening.data.db.dao.AuditDao
import dev.trening.data.db.dao.BackupDao
import dev.trening.data.db.dao.CycleDao
import dev.trening.data.db.dao.InjuryDao
import dev.trening.data.db.dao.MacrocycleDao
import dev.trening.data.db.dao.PlanDao
import dev.trening.data.db.dao.ProfileDao
import dev.trening.data.db.dao.ProgressDao
import dev.trening.data.db.dao.SessionDao
import dev.trening.data.db.dao.TestDao
import dev.trening.data.db.dao.TodayDao
import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.AppMetaEntity
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.BodyMetricEntity
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.data.db.migration.Migrations

/**
 * Room baza (DB 1, 3). Verzija 1 je cela šema (D106). Sve DB 3 tabele su registrovane; entiteti su skelet
 * koji T030-T033 dopunjuju po oblastima. Zdravstveni podaci se nikad ne loguju.
 *
 * Otvaranje (SQLCipher, ključ) radi T019 preko `openHelperFactory` na [builder]-u.
 */
@Database(
    entities = [
        // T030: DB 3.1 i 3.10
        AppMetaEntity::class,
        TrainingProfileEntity::class,
        EquipmentItemEntity::class,
        UserRestrictionEntity::class,
        ToleratedReferenceEntity::class,
        WizardDraftEntity::class,
        BodyMetricEntity::class,
        RuleConfigEntity::class,
        StateTransitionEntity::class,
        AuditLogEntity::class,
        // T031: DB 3.2-3.4
        MacrocycleEntity::class,
        MacrocycleRevisionEntity::class,
        CycleEntity::class,
        TestBatteryEntity::class,
        TestObservationEntity::class,
        TrainingMaxRevisionEntity::class,
        // T032: DB 3.5-3.6
        PlanVersionEntity::class,
        PlanVersionTrainingMaxEntity::class,
        PlanWeekEntity::class,
        PlanDayEntity::class,
        PlanBlockEntity::class,
        PlanItemEntity::class,
        SessionEntity::class,
        SetLogEntity::class,
        PlanAdjustmentEntity::class,
        ReadinessLogEntity::class,
        RehabLogEntity::class,
        // T033: DB 3.7-3.9
        InjuryStateEntity::class,
        PhaseDecisionEntity::class,
        PainLogEntity::class,
        SafetyEventEntity::class,
        RecoveryPhaseEntity::class,
        SpecializationTargetEntity::class,
        AccessoryProgressEntity::class,
    ],
    version = TreningDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(
    CommonConverters::class,
    ProfileConverters::class,
    MacrocycleConverters::class,
    PlanConverters::class,
    InjuryConverters::class,
)
abstract class TreningDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao

    abstract fun macrocycleDao(): MacrocycleDao

    abstract fun cycleDao(): CycleDao

    abstract fun testDao(): TestDao

    abstract fun planDao(): PlanDao

    abstract fun sessionDao(): SessionDao

    abstract fun injuryDao(): InjuryDao

    abstract fun auditDao(): AuditDao

    abstract fun backupDao(): BackupDao

    abstract fun todayDao(): TodayDao

    abstract fun progressDao(): ProgressDao

    companion object {
        /** Room verzija; do T088 ostaje 1 (D106). */
        const val VERSION = 1

        const val FILE_NAME = "trening.db"

        /**
         * Builder za fajl baze; `DatabaseOpener` dodaje `openHelperFactory` (SQLCipher). Bez destruktivnog
         * fallback-a. Za SQLCipher bazu pozivalac **mora** da postavi journal `TRUNCATE` i ne sme da koristi
         * `setAutoCloseTimeout` ni WAL (D128): obrisan ključ ne može da otključa novu konekciju. Proverava
         * `DataHygieneTest`.
         */
        fun builder(
            context: Context,
            name: String = FILE_NAME,
            callback: Callback = TreningDatabaseCallback(),
        ): Builder<TreningDatabase> =
            Room
                .databaseBuilder(context.applicationContext, TreningDatabase::class.java, name)
                .addCallback(callback)
                .addMigrations(*Migrations.ALL)

        /** Builder za bazu u memoriji (testovi na običnom SQLite-u). */
        fun inMemoryBuilder(
            context: Context,
            callback: Callback = TreningDatabaseCallback(),
        ): Builder<TreningDatabase> =
            Room
                .inMemoryDatabaseBuilder(context.applicationContext, TreningDatabase::class.java)
                .addCallback(callback)
                .addMigrations(*Migrations.ALL)
    }
}
