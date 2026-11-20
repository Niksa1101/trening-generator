package dev.trening.data.db.dao

import androidx.room.Embedded
import androidx.room.Relation
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity

/** Baterija testova sa svim posmatranjima (`TestDao.batteryWithObservations`). */
data class TestBatteryWithObservations(
    @Embedded val battery: TestBatteryEntity,
    @Relation(parentColumn = "id", entityColumn = "battery_id")
    val observations: List<TestObservationEntity>,
)
