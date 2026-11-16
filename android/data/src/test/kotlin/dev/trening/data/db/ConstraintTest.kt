package dev.trening.data.db

import dev.trening.data.db.constraint.Constraint
import dev.trening.data.db.constraint.ConstraintEvent
import dev.trening.data.db.constraint.ConstraintSql
import dev.trening.data.db.constraint.DbConstraints
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ConstraintTest {
    @Test
    fun `chk provera pravi trigger za INSERT i UPDATE OF`() {
        val constraint =
            Constraint(
                table = "session",
                name = "chk_session_status",
                condition = ConstraintSql.notIn("status", listOf("planned", "ready")),
                columns = listOf("status"),
            )
        assertEquals(listOf("chk_session_status_i", "chk_session_status_u"), constraint.triggerNames())
        assertEquals(
            listOf(
                "CREATE TRIGGER chk_session_status_i BEFORE INSERT ON session " +
                    "WHEN NEW.status IS NOT NULL AND NEW.status NOT IN ('planned','ready') " +
                    "BEGIN SELECT RAISE(ABORT, 'chk_session_status'); END",
                "CREATE TRIGGER chk_session_status_u BEFORE UPDATE OF status ON session " +
                    "WHEN NEW.status IS NOT NULL AND NEW.status NOT IN ('planned','ready') " +
                    "BEGIN SELECT RAISE(ABORT, 'chk_session_status'); END",
            ),
            constraint.createSql(),
        )
    }

    @Test
    fun `imm provera na UPDATE i DELETE`() {
        val constraint =
            Constraint(
                table = "audit_log",
                name = "imm_audit_log",
                condition = "1",
                events = setOf(ConstraintEvent.DELETE, ConstraintEvent.UPDATE),
            )
        assertEquals(listOf("imm_audit_log_u", "imm_audit_log_d"), constraint.triggerNames())
        assertTrue(constraint.createSql().all { "UPDATE ON" in it || "DELETE ON" in it })
    }

    @Test
    fun `nevazece ime provere se odbija`() {
        assertThrows(IllegalArgumentException::class.java) { Constraint("t", "check_x", "1") }
        assertThrows(IllegalArgumentException::class.java) { Constraint("t", "chk_X", "1") }
        assertThrows(IllegalArgumentException::class.java) { Constraint("t; DROP", "chk_x", "1") }
        assertThrows(IllegalArgumentException::class.java) { Constraint("t", "chk_x", " ") }
    }

    @Test
    fun `notIn izbegava navodnike u kodovima`() {
        assertEquals("NEW.c IS NOT NULL AND NEW.c NOT IN ('a''b')", ConstraintSql.notIn("c", listOf("a'b")))
    }

    @Test
    fun `JSON provere se prepoznaju i izdvajaju`() {
        val json = Constraint("t", "chk_t_payload", ConstraintSql.badJson("payload"))
        assertEquals("NEW.payload IS NOT NULL AND json_valid(NEW.payload) = 0", json.condition)
        assertTrue(json.usesJsonFunctions)
        assertFalse(Constraint("t", "chk_t_score", ConstraintSql.notBetween("score", 0, 10)).usesJsonFunctions)
        assertFalse(Constraint("t", "chk_t_text", "NEW.note LIKE '%json%'").usesJsonFunctions)
        assertTrue(DbConstraints.withoutJson.none(Constraint::usesJsonFunctions))
    }

    @Test
    fun `badDate trazi oblik i postojanje dana`() {
        assertEquals(
            "NEW.d IS NOT NULL AND (NEW.d NOT GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]' " +
                "OR date(NEW.d, '+0 days') IS NOT NEW.d)",
            ConstraintSql.badDate("d"),
        )
        assertFalse(Constraint("t", "chk_t_d", ConstraintSql.badDate("d")).usesJsonFunctions)
    }

    @Test
    fun `agregirane provere imaju jedinstvena imena triggera`() {
        val names = DbConstraints.all.flatMap(Constraint::triggerNames)
        assertEquals(names.size, names.toSet().size)
    }
}
