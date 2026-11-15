package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.SpecializationTargetEntity

// T033 (DB 3.7-3.9): minimalan DAO; tiket T033 dodaje upite i upise (i može ga podeliti po oblastima).
// Dodaje se samo na kraj (README 5).
@Dao
interface InjuryDao {
    @Insert
    suspend fun insertInjuryState(entity: InjuryStateEntity): Long

    @Insert
    suspend fun insertPhaseDecision(entity: PhaseDecisionEntity): Long

    @Insert
    suspend fun insertPainLog(entity: PainLogEntity): Long

    @Insert
    suspend fun insertSafetyEvent(entity: SafetyEventEntity): Long

    @Insert
    suspend fun insertRecoveryPhase(entity: RecoveryPhaseEntity): Long

    @Insert
    suspend fun insertSpecializationTarget(entity: SpecializationTargetEntity): Long

    @Insert
    suspend fun insertAccessoryProgress(entity: AccessoryProgressEntity): Long
}
