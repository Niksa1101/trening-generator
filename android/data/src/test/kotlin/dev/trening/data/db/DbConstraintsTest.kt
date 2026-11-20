package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.ConstraintEvent
import dev.trening.data.db.constraint.ConstraintSql
import dev.trening.data.db.constraint.DbConstraints
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DbConstraintsTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase

    private val sample =
        listOf(
            Constraint(
                table = "sample_t",
                name = "chk_sample_status",
                condition = ConstraintSql.notIn("status", listOf("a", "b")),
                columns = listOf("status"),
            ),
            Constraint("sample_t", "chk_sample_score", ConstraintSql.notBetween("score", 0, 10)),
            Constraint("sample_t", "chk_sample_day", ConstraintSql.badDate("day")),
            Constraint("sample_t", "chk_sample_marker", ConstraintSql.badMarker("marker")),
            Constraint(
                table = "sample_t",
                name = "imm_sample_locked",
                condition = "OLD.locked = 1",
                events = setOf(ConstraintEvent.UPDATE, ConstraintEvent.DELETE),
            ),
        )

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
        sql.execSQL(
            "CREATE TABLE sample_t (id INTEGER PRIMARY KEY, status TEXT, score INTEGER, day TEXT, " +
                "marker INTEGER, locked INTEGER NOT NULL DEFAULT 0)",
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `reinstall dvaput daje isti skup triggera`() {
        val expected = DbConstraints.all.flatMap { it.triggerNames() }.toSet()
        DbConstraints.reinstall(sql)
        val first = DbConstraints.installedTriggerNames(sql)
        DbConstraints.reinstall(sql)
        val second = DbConstraints.installedTriggerNames(sql)
        assertEquals(expected, first)
        assertEquals(first, second)
    }

    @Test
    fun `reinstall brise zastarele chk i imm triggere a ostale ne dira`() {
        sql.execSQL("CREATE TRIGGER chk_stale_i BEFORE INSERT ON sample_t BEGIN SELECT 1; END")
        sql.execSQL("CREATE TRIGGER imm_stale_d BEFORE DELETE ON sample_t BEGIN SELECT 1; END")
        sql.execSQL("CREATE TRIGGER other_trigger BEFORE INSERT ON sample_t BEGIN SELECT 1; END")
        assertTrue("chk_stale_i" in DbConstraints.installedTriggerNames(sql))

        DbConstraints.reinstall(sql)

        val installed = DbConstraints.installedTriggerNames(sql)
        assertTrue("chk_stale_i" !in installed && "imm_stale_d" !in installed)
        assertEquals(1L, count("SELECT COUNT(*) FROM sqlite_master WHERE type = 'trigger' AND name = 'other_trigger'"))
    }

    @Test
    fun `chk provere odbijaju nevazece vrednosti`() {
        DbConstraints.reinstall(sql, sample)
        sql.execSQL(
            "INSERT INTO sample_t (id, status, score, day, marker) VALUES (1, 'a', 5, '2026-11-15', 1)",
        )

        assertAborts("chk_sample_status") { sql.execSQL("INSERT INTO sample_t (id, status) VALUES (2, 'x')") }
        assertAborts("chk_sample_score") { sql.execSQL("INSERT INTO sample_t (id, score) VALUES (2, 11)") }
        assertAborts("chk_sample_day") { sql.execSQL("INSERT INTO sample_t (id, day) VALUES (2, '15.11.2026')") }
        assertAborts("chk_sample_day") { sql.execSQL("INSERT INTO sample_t (id, day) VALUES (2, '2026-02-31')") }
        assertAborts("chk_sample_day") { sql.execSQL("INSERT INTO sample_t (id, day) VALUES (2, '2026-13-01')") }
        assertAborts("chk_sample_marker") { sql.execSQL("INSERT INTO sample_t (id, marker) VALUES (2, 2)") }
        assertAborts("chk_sample_score") { sql.execSQL("UPDATE sample_t SET score = -1 WHERE id = 1") }
        assertEquals(1L, count("SELECT COUNT(*) FROM sample_t"))
    }

    @Test
    fun `datum proverava postojanje dana, prestupnu godinu i NULL`() {
        DbConstraints.reinstall(sql, sample)
        sql.execSQL("INSERT INTO sample_t (id, day) VALUES (1, '2024-02-29')")
        sql.execSQL("INSERT INTO sample_t (id, day) VALUES (2, NULL)")
        assertAborts("chk_sample_day") { sql.execSQL("INSERT INTO sample_t (id, day) VALUES (3, '2026-02-29')") }
        assertAborts("chk_sample_day") { sql.execSQL("UPDATE sample_t SET day = '2026-04-31' WHERE id = 1") }
        assertEquals(2L, count("SELECT COUNT(*) FROM sample_t"))
    }

    @Test
    fun `UPDATE OF kolone ne aktivira proveru druge kolone`() {
        DbConstraints.reinstall(sql, sample)
        // Red sa nevazecim statusom dolazi kroz trigger-free put: privremeno ga ubacimo bez provera.
        DbConstraints.reinstall(sql, emptyList())
        sql.execSQL("INSERT INTO sample_t (id, status, score) VALUES (1, 'x', 5)")
        DbConstraints.reinstall(sql, sample)

        sql.execSQL("UPDATE sample_t SET score = 6 WHERE id = 1") // chk_sample_status je UPDATE OF status
        assertAborts("chk_sample_status") { sql.execSQL("UPDATE sample_t SET status = 'y' WHERE id = 1") }
    }

    @Test
    fun `imm provera zabranjuje izmenu i brisanje zakljucanog reda`() {
        DbConstraints.reinstall(sql, sample)
        sql.execSQL("INSERT INTO sample_t (id, locked) VALUES (1, 0)")
        sql.execSQL("UPDATE sample_t SET score = 3 WHERE id = 1")
        sql.execSQL("UPDATE sample_t SET locked = 1 WHERE id = 1")

        assertAborts("imm_sample_locked") { sql.execSQL("UPDATE sample_t SET score = 4 WHERE id = 1") }
        assertAborts("imm_sample_locked") { sql.execSQL("DELETE FROM sample_t WHERE id = 1") }
        assertEquals(1L, count("SELECT COUNT(*) FROM sample_t"))
    }

    @Test
    fun `dupliran trigger u listi provera se odbija`() {
        val duplicate = sample + sample.first()
        assertThrows(IllegalArgumentException::class.java) { DbConstraints.reinstall(sql, duplicate) }
    }

    private fun assertAborts(
        name: String,
        block: () -> Unit,
    ) {
        val error = assertThrows(SQLiteConstraintException::class.java) { block() }
        assertTrue("poruka: ${error.message}", error.message.orEmpty().contains(name))
    }

    private fun count(query: String): Long =
        sql.query(query).use {
            it.moveToFirst()
            it.getLong(0)
        }
}
