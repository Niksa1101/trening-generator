package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.entity.TrainingMaxRevisionEntity

// T031 (DB 3.4): minimalan DAO; tiket T031 dodaje upite i upise. Dodaje se samo na kraj (README 5).
@Dao
interface TestDao {
    @Insert
    suspend fun insertTestBattery(entity: TestBatteryEntity): Long

    @Insert
    suspend fun insertTestObservation(entity: TestObservationEntity): Long

    @Insert
    suspend fun insertTrainingMaxRevision(entity: TrainingMaxRevisionEntity): Long
}
