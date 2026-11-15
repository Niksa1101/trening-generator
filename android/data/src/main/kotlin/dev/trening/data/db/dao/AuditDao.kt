package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.StateTransitionEntity

// T030 (DB 3.10): minimalan DAO; tiket T030 dodaje upite i upise (idempotency lookup, audit). Dodaje se samo na kraj.
@Dao
interface AuditDao {
    @Insert
    suspend fun insertStateTransition(entity: StateTransitionEntity): Long

    @Insert
    suspend fun insertAuditLog(entity: AuditLogEntity): Long
}
