package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.entity.PlanWeekEntity

// T032 (DB 3.5): minimalan DAO; tiket T032 dodaje upite i upise. Dodaje se samo na kraj (README 5).
@Dao
interface PlanDao {
    @Insert
    suspend fun insertPlanVersion(entity: PlanVersionEntity): Long

    @Insert
    suspend fun insertPlanVersionTrainingMax(entity: PlanVersionTrainingMaxEntity)

    @Insert
    suspend fun insertPlanWeek(entity: PlanWeekEntity): Long

    @Insert
    suspend fun insertPlanDay(entity: PlanDayEntity): Long

    @Insert
    suspend fun insertPlanBlock(entity: PlanBlockEntity): Long

    @Insert
    suspend fun insertPlanItem(entity: PlanItemEntity): Long
}
