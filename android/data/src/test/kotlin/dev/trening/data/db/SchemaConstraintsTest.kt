package dev.trening.data.db

import dev.trening.data.db.constraint.ConstraintEvent
import dev.trening.data.db.constraint.DbConstraints
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.File

class SchemaConstraintsTest {
    @Test
    fun `svaka dokumentovana DB 3 provera ima triggere za insert i update`() {
        val dbSection = File("../../DB.md").readText().substringAfter("### 3.1 ").substringBefore("\n## 4.")
        val tableHeader = Regex("""^\*\*`([a-z_]+)`\*\*""")
        val checkClause = Regex("""\bcheck(?:\s*:|\s+`)""")
        val documentedCounts = mutableMapOf<String, Int>()
        var table = ""
        for (line in dbSection.lineSequence()) {
            tableHeader.find(line)?.let { table = it.groupValues[1] }
            val count = checkClause.findAll(line).count()
            if (count > 0) documentedCounts.merge(table, count, Int::plus)
        }
        // U jednom check iskazu su dva odvojena pravila (način upisa rezultata i donja granica estimated_max).
        assertEquals(1, documentedCounts.put("test_observation", 2))

        assertEquals(documentedCounts, DB_CHECKS.mapValues { it.value.size })
        val registry = DbConstraints.all.associateBy { it.name }
        for ((tableName, checks) in DB_CHECKS) {
            for (suffix in checks) {
                val name = "chk_${tableName}_$suffix"
                val check = checkNotNull(registry[name]) { "Nedostaje $name" }
                assertEquals(tableName, check.table, name)
                assertEquals(setOf(ConstraintEvent.INSERT, ConstraintEvent.UPDATE), check.events, name)
            }
        }
    }

    private companion object {
        val DB_CHECKS =
            mapOf(
                "app_meta" to listOf("singleton"),
                "training_profile" to listOf("singleton", "horizon"),
                "equipment_item" to listOf("dumbbell_load"),
                "user_restriction" to listOf("limit_value"),
                "tolerated_reference" to listOf("dose"),
                "wizard_draft" to listOf("singleton"),
                "macrocycle" to listOf("horizon_weeks"),
                "cycle" to listOf("end_after_start"),
                "test_battery" to listOf("locked_at"),
                "test_observation" to listOf("result", "estimated_max"),
                "plan_version" to listOf("kind_revision"),
                "plan_day" to listOf("session_layer"),
                "plan_item" to listOf("rep_range", "dose_exactly_one"),
                "session" to listOf("skip_reason_required"),
                "set_log" to listOf("skip_reason_required"),
                "pain_log" to listOf("location"),
                "recovery_phase" to listOf("merged"),
            )
    }
}
