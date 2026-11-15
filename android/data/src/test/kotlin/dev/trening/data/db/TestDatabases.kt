package dev.trening.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import dev.trening.data.db.constraint.DbConstraints
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

/**
 * Fabrika baze za Robolectric testove (na običnom SQLite-u, bez SQLCipher-a): Room u memoriji sa istim
 * callback-om kao produkcija (triggeri, seed, PRAGMA). Koriste je i testovi oblasti T030-T033.
 *
 * Robolectric SQLite (3.32) nema JSON funkcije, pa su `chk_*` provere sa `json_valid` ovde izostavljene
 * (`DbConstraints.withoutJson`); njihov SQL proverava `ConstraintTest`, a rad na SQLCipher-u instrumentovani test.
 */
object TestDatabases {
    val FIXED_INSTANT: Instant = Instant.parse("2026-11-15T10:00:00Z")
    val FIXED_CLOCK: Clock = Clock.fixed(FIXED_INSTANT, ZoneOffset.UTC)
    const val TEST_INSTALLATION_ID = "test-installation"

    /** Nova prazna baza; pozivalac je zatvara (`close()`), a posle svakog testa nestaje (memorija). */
    fun inMemory(
        context: Context = ApplicationProvider.getApplicationContext(),
        clock: Clock = FIXED_CLOCK,
        installationId: String = TEST_INSTALLATION_ID,
    ): TreningDatabase =
        TreningDatabase
            .inMemoryBuilder(context, TreningDatabaseCallback(clock, DbConstraints.withoutJson) { installationId })
            .allowMainThreadQueries()
            .build()
}
