package dev.trening.data.db.constraint

import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Jedini izvor provera u bazi (DB 1.5, D90): agregira fajlove po oblastima i instalira triggere.
 *
 * [reinstall] se poziva u `onCreate` i na kraju svake migracije (i `AutoMigrationSpec.onPostMigrate`): briše
 * sve `chk_*` i `imm_*` triggere iz `sqlite_master` i pravi ih ponovo iz koda, pa je skup uvek jednak kodu.
 * Triggeri sa drugim prefiksom se ne diraju.
 */
object DbConstraints {
    /** Sve provere, po oblastima iz DB 3 (vlasnici: T030, T031, T032, T033). */
    val all: List<Constraint> =
        ProfileConstraints.all +
            MacrocycleConstraints.all +
            PlanConstraints.all +
            InjuryConstraints.all

    /** [all] bez provera koje zovu JSON funkcije; za Robolectric, čiji SQLite nema JSON (vidi [Constraint.usesJsonFunctions]). */
    val withoutJson: List<Constraint> = all.filterNot(Constraint::usesJsonFunctions)

    /** Briše sve `chk_*`/`imm_*` triggere i pravi [constraints] ponovo, u jednoj transakciji. */
    fun reinstall(
        db: SupportSQLiteDatabase,
        constraints: List<Constraint> = all,
    ) {
        val names = constraints.flatMap(Constraint::triggerNames)
        require(names.size == names.toSet().size) {
            "Dupliran trigger u proverama: ${names.groupBy { it }.filterValues { it.size > 1 }.keys}"
        }
        db.beginTransaction()
        try {
            installedTriggerNames(db).forEach { db.execSQL("DROP TRIGGER IF EXISTS \"$it\"") }
            constraints.flatMap(Constraint::createSql).forEach(db::execSQL)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /** Imena svih `chk_*` i `imm_*` triggera trenutno u bazi. */
    fun installedTriggerNames(db: SupportSQLiteDatabase): Set<String> =
        db
            .query("SELECT name FROM sqlite_master WHERE type = 'trigger' AND (name GLOB 'chk_*' OR name GLOB 'imm_*')")
            .use { cursor ->
                buildSet {
                    while (cursor.moveToNext()) add(cursor.getString(0))
                }
            }
}
