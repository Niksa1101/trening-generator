package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import dev.trening.data.db.entity.AppMetaEntity
import dev.trening.data.db.entity.BodyMetricEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.entity.WizardDraftEntity

// T030 (DB 3.1): minimalan DAO; tiket T030 dodaje upite i upise oblasti. Dodaje se samo na kraj (README 5).
@Dao
interface ProfileDao {
    @Query("SELECT * FROM app_meta WHERE id = 1")
    suspend fun appMeta(): AppMetaEntity?

    @Insert
    suspend fun insertTrainingProfile(entity: TrainingProfileEntity): Long

    @Insert
    suspend fun insertEquipmentItem(entity: EquipmentItemEntity): Long

    @Insert
    suspend fun insertUserRestriction(entity: UserRestrictionEntity): Long

    @Insert
    suspend fun insertToleratedReference(entity: ToleratedReferenceEntity): Long

    @Insert
    suspend fun insertWizardDraft(entity: WizardDraftEntity): Long

    @Insert
    suspend fun insertBodyMetric(entity: BodyMetricEntity): Long

    @Insert
    suspend fun insertRuleConfig(entity: RuleConfigEntity): Long
}
