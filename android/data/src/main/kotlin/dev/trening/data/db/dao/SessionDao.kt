package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity

// T032 (DB 3.6): minimalan DAO; tiket T032 dodaje upite i upise. Dodaje se samo na kraj (README 5).
@Dao
interface SessionDao {
    @Insert
    suspend fun insertSession(entity: SessionEntity): Long

    @Insert
    suspend fun insertSetLog(entity: SetLogEntity): Long

    @Insert
    suspend fun insertPlanAdjustment(entity: PlanAdjustmentEntity): Long

    @Insert
    suspend fun insertReadinessLog(entity: ReadinessLogEntity): Long

    @Insert
    suspend fun insertRehabLog(entity: RehabLogEntity): Long
}
