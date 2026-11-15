package dev.trening.data.db.migration

import androidx.room.migration.Migration

// T043: migracije (DB 6.1). Verzija 1 je cela šema (D106); do T088 se verzija ne menja, pa je lista prazna.
// Svaka migracija (i `AutoMigrationSpec.onPostMigrate`) završava sa `DbConstraints.reinstall(db)`.
// `fallbackToDestructiveMigration` je zabranjen (zdravstvena istorija).
object Migrations {
    val ALL: Array<Migration> = emptyArray()
}
