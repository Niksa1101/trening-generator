package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.CycleEntity

// T031 (DB 3.3): minimalan DAO; tiket T031 dodaje upite i upise. Dodaje se samo na kraj (README 5).
@Dao
interface CycleDao {
    @Insert
    suspend fun insertCycle(entity: CycleEntity): Long
}
