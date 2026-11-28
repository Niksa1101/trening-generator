package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import dev.trening.data.db.entity.AppMetaEntity
import dev.trening.data.db.entity.BodyMetricEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.engine.model.DataSource
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

/**
 * DAO za DB 3.1 (T030): instalacija, profil, oprema, ograničenja, tolerisane doze, wizard, telesna masa i
 * `rule_config`. Apstraktna klasa da bi par upisa mogao da bude jedna `@Transaction`. Dodaje se samo na kraj
 * grupe svoje tabele (README 5).
 *
 * Optimistic concurrency (DB 1.9) za `training_profile` i `wizard_draft`: pozivalac u jednoj transakciji prvo
 * zove `bump…Version` (0 redova = `stale`), pa `update…` sa entitetom čija je `version` = očekivana + 1.
 */
@Dao
abstract class ProfileDao {
    // --- app_meta ---------------------------------------------------------------------------------------

    @Query("SELECT * FROM app_meta WHERE id = 1")
    abstract suspend fun appMeta(): AppMetaEntity?

    /** Upisuje podatke poslednjeg restore-a (DB 7.2, korak 6); `installation_id` ostaje nov. */
    @Query(
        "UPDATE app_meta SET restored_at = :restoredAt, restored_from_schema_version = :fromSchemaVersion, " +
            "restored_backup_created_at = :backupCreatedAt WHERE id = 1",
    )
    abstract suspend fun markRestored(
        restoredAt: Instant,
        fromSchemaVersion: Int,
        backupCreatedAt: Instant,
    ): Int

    // --- training_profile -------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertTrainingProfile(entity: TrainingProfileEntity): Long

    @Query("SELECT * FROM training_profile WHERE id = 1")
    abstract suspend fun trainingProfile(): TrainingProfileEntity?

    @Query("SELECT * FROM training_profile WHERE id = 1")
    abstract fun observeTrainingProfile(): Flow<TrainingProfileEntity?>

    @Update
    abstract suspend fun updateTrainingProfile(entity: TrainingProfileEntity): Int

    /** `version = version + 1 WHERE version = :expectedVersion`; 0 redova znači da je profil u međuvremenu izmenjen. */
    @Query(
        "UPDATE training_profile SET version = version + 1, updated_at = :updatedAt WHERE id = 1 AND version = :expectedVersion",
    )
    abstract suspend fun bumpTrainingProfileVersion(
        expectedVersion: Int,
        updatedAt: Instant,
    ): Int

    // --- equipment_item ---------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertEquipmentItem(entity: EquipmentItemEntity): Long

    @Update
    abstract suspend fun updateEquipmentItem(entity: EquipmentItemEntity): Int

    @Query("SELECT * FROM equipment_item ORDER BY id")
    abstract suspend fun equipmentItems(): List<EquipmentItemEntity>

    /** Dostupna oprema: nije izbačena i korisnik je ne označava nedostupnom (DB 3.1). */
    @Query("SELECT * FROM equipment_item WHERE available = 1 AND retired_at IS NULL ORDER BY kind, id")
    abstract suspend fun availableEquipment(): List<EquipmentItemEntity>

    @Query("SELECT * FROM equipment_item WHERE available = 1 AND retired_at IS NULL ORDER BY kind, id")
    abstract fun observeAvailableEquipment(): Flow<List<EquipmentItemEntity>>

    /** Dostupne težine bučica u gramima po bučici, rastuće (DB 3.1). */
    @Query(
        "SELECT DISTINCT load_g FROM equipment_item " +
            "WHERE kind = 'dumbbell' AND available = 1 AND retired_at IS NULL AND load_g IS NOT NULL ORDER BY load_g",
    )
    abstract suspend fun availableDumbbellLoadsG(): List<Int>

    @Query("UPDATE equipment_item SET available = :available WHERE id = :id AND retired_at IS NULL")
    abstract suspend fun setEquipmentAvailable(
        id: Long,
        available: Boolean,
    ): Int

    /** Izbacuje komad iz upotrebe; red ostaje zbog istorije preskripcija. */
    @Query("UPDATE equipment_item SET retired_at = :retiredAt, available = 0 WHERE id = :id AND retired_at IS NULL")
    abstract suspend fun retireEquipmentItem(
        id: Long,
        retiredAt: Instant,
    ): Int

    // --- user_restriction -------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertUserRestriction(entity: UserRestrictionEntity): Long

    @Query("SELECT * FROM user_restriction ORDER BY active_from, id")
    abstract suspend fun userRestrictions(): List<UserRestrictionEntity>

    /** Ograničenja koja važe na dan [date]: `active_from <= date` i (`active_to` je null ili `>= date`). */
    @Query(
        "SELECT * FROM user_restriction WHERE active_from <= :date AND (active_to IS NULL OR active_to >= :date) ORDER BY id",
    )
    abstract suspend fun activeUserRestrictions(date: LocalDate): List<UserRestrictionEntity>

    @Query(
        "SELECT * FROM user_restriction WHERE active_from <= :through " +
            "AND (active_to IS NULL OR active_to >= :from) ORDER BY id",
    )
    abstract suspend fun userRestrictionsOverlapping(
        from: LocalDate,
        through: LocalDate,
    ): List<UserRestrictionEntity>

    @Query(
        "SELECT * FROM user_restriction WHERE active_from <= :date AND (active_to IS NULL OR active_to >= :date) ORDER BY id",
    )
    abstract fun observeActiveUserRestrictions(date: LocalDate): Flow<List<UserRestrictionEntity>>

    @Query("SELECT * FROM user_restriction WHERE injury_state_id = :injuryStateId ORDER BY id")
    abstract suspend fun userRestrictionsForInjury(injuryStateId: Long): List<UserRestrictionEntity>

    /** Završava ograničenje na dan [activeTo] (ukljucivo); red ostaje u istoriji. */
    @Query("UPDATE user_restriction SET active_to = :activeTo WHERE id = :id AND active_to IS NULL")
    abstract suspend fun endUserRestriction(
        id: Long,
        activeTo: LocalDate,
    ): Int

    /** Briše ograničenje koje važi tek od [today] (dodato i uklonjeno istog dana, T081); starija se završavaju. */
    @Query("DELETE FROM user_restriction WHERE id = :id AND active_from >= :today")
    abstract suspend fun deleteUserRestrictionFrom(
        id: Long,
        today: LocalDate,
    ): Int

    // --- tolerated_reference ----------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertToleratedReference(entity: ToleratedReferenceEntity): Long

    /** Važeće (nezamenjene) doze, po vežbi i varijanti. */
    @Query("SELECT * FROM tolerated_reference WHERE current_marker = 1 ORDER BY exercise_code, variant_code")
    abstract suspend fun currentToleratedReferences(): List<ToleratedReferenceEntity>

    @Query("SELECT * FROM tolerated_reference WHERE current_marker = 1 ORDER BY exercise_code, variant_code")
    abstract fun observeCurrentToleratedReferences(): Flow<List<ToleratedReferenceEntity>>

    @Query(
        "SELECT * FROM tolerated_reference WHERE exercise_code = :exerciseCode AND variant_code = :variantCode " +
            "AND current_marker = 1",
    )
    abstract suspend fun currentToleratedReference(
        exerciseCode: String,
        variantCode: String,
    ): ToleratedReferenceEntity?

    /** Sve doze vežbe i varijante, najnovija prva (važeća i zamenjene). */
    @Query(
        "SELECT * FROM tolerated_reference WHERE exercise_code = :exerciseCode AND variant_code = :variantCode " +
            "ORDER BY created_at DESC, id DESC",
    )
    abstract suspend fun toleratedReferenceHistory(
        exerciseCode: String,
        variantCode: String,
    ): List<ToleratedReferenceEntity>

    /** Važeći red postaje zamenjen (`current_marker = NULL`, `superseded_at`); 0 ako ga nema. */
    @Query(
        "UPDATE tolerated_reference SET current_marker = NULL, superseded_at = :supersededAt " +
            "WHERE exercise_code = :exerciseCode AND variant_code = :variantCode AND current_marker = 1",
    )
    abstract suspend fun supersedeToleratedReference(
        exerciseCode: String,
        variantCode: String,
        supersededAt: Instant,
    ): Int

    /**
     * Izmena doze = nov red, stari dobija `current_marker = NULL` i `superseded_at` (DB 3.1). Jedna transakcija;
     * [entity] mora imati `current_marker = 1` i `superseded_at = null`. Vraća id novog reda.
     */
    @Transaction
    open suspend fun replaceToleratedReference(entity: ToleratedReferenceEntity): Long {
        supersedeToleratedReference(entity.exerciseCode, entity.variantCode, entity.createdAt)
        return insertToleratedReference(entity)
    }

    // --- wizard_draft -----------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertWizardDraft(entity: WizardDraftEntity): Long

    @Query("SELECT * FROM wizard_draft WHERE id = 1")
    abstract suspend fun wizardDraft(): WizardDraftEntity?

    @Query("SELECT * FROM wizard_draft WHERE id = 1")
    abstract fun observeWizardDraft(): Flow<WizardDraftEntity?>

    @Update
    abstract suspend fun updateWizardDraft(entity: WizardDraftEntity): Int

    @Query(
        "UPDATE wizard_draft SET version = version + 1, updated_at = :updatedAt WHERE id = 1 AND version = :expectedVersion",
    )
    abstract suspend fun bumpWizardDraftVersion(
        expectedVersion: Int,
        updatedAt: Instant,
    ): Int

    /** Briše nacrt (završetak ili odbacivanje wizarda, D103); pravo brisanje, DB 1.7. */
    @Query("DELETE FROM wizard_draft")
    abstract suspend fun deleteWizardDraft(): Int

    // --- body_metric ------------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertBodyMetric(entity: BodyMetricEntity): Long

    /** Jedan red po danu: upis istog dana menja masu i izvor (idempotentan po prirodnom ključu, DB 1.9). */
    @Query(
        "INSERT INTO body_metric (local_date, mass_g, source, created_at) " +
            "VALUES (:localDate, :massG, :source, :createdAt) " +
            "ON CONFLICT(local_date) DO UPDATE SET mass_g = excluded.mass_g, source = excluded.source",
    )
    abstract suspend fun upsertBodyMetric(
        localDate: LocalDate,
        massG: Int,
        source: DataSource,
        createdAt: Instant,
    )

    @Query("SELECT * FROM body_metric WHERE local_date = :localDate")
    abstract suspend fun bodyMetric(localDate: LocalDate): BodyMetricEntity?

    @Query("SELECT * FROM body_metric WHERE local_date BETWEEN :from AND :to ORDER BY local_date")
    abstract suspend fun bodyMetricsBetween(
        from: LocalDate,
        to: LocalDate,
    ): List<BodyMetricEntity>

    @Query("SELECT * FROM body_metric ORDER BY local_date DESC LIMIT 1")
    abstract suspend fun latestBodyMetric(): BodyMetricEntity?

    @Query("DELETE FROM body_metric WHERE local_date = :localDate")
    abstract suspend fun deleteBodyMetric(localDate: LocalDate): Int

    // --- rule_config ------------------------------------------------------------------------------------

    @Insert
    abstract suspend fun insertRuleConfig(entity: RuleConfigEntity): Long

    /** Content-addressed: isti `config_hash` ne pravi novi red (vraća -1). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertRuleConfigIfAbsent(entity: RuleConfigEntity): Long

    @Query("SELECT * FROM rule_config WHERE id = :id")
    abstract suspend fun ruleConfig(id: Long): RuleConfigEntity?

    @Query("SELECT * FROM rule_config WHERE config_hash = :configHash")
    abstract suspend fun ruleConfigByHash(configHash: String): RuleConfigEntity?

    @Query("SELECT * FROM rule_config ORDER BY id")
    abstract suspend fun ruleConfigs(): List<RuleConfigEntity>

    /** Id reda za [entity]: nov red ili postojeći sa istim hash-om (dedup, DB 3.1). */
    @Transaction
    open suspend fun ensureRuleConfig(entity: RuleConfigEntity): Long {
        val inserted = insertRuleConfigIfAbsent(entity)
        if (inserted != NOT_INSERTED) return inserted
        return checkNotNull(ruleConfigByHash(entity.configHash)) { "rule_config nestao usred upisa" }.id
    }

    private companion object {
        /** Room vraća -1 kad `IGNORE` preskoči red. */
        const val NOT_INSERTED = -1L
    }
}
