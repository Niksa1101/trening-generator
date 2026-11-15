package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity

// T031 (DB 3.2): minimalan DAO; tiket T031 dodaje upite i upise. Dodaje se samo na kraj (README 5).
@Dao
interface MacrocycleDao {
    @Insert
    suspend fun insertMacrocycle(entity: MacrocycleEntity): Long

    @Insert
    suspend fun insertMacrocycleRevision(entity: MacrocycleRevisionEntity): Long
}
