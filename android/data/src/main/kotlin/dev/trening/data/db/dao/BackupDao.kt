package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Query

// T053 / T061 (DB 7.2): izvoz i restore čitaju i pune sve tabele sirovim vrednostima. T006 daje samo mesto za upite.
@Dao
interface BackupDao {
    @Query("SELECT COUNT(*) FROM app_meta")
    suspend fun appMetaCount(): Int
}
