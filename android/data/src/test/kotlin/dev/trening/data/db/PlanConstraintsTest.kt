package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.PlanConstraints
import dev.trening.data.db.entity.PlanAdjustmentEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.ReadinessLogEntity
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RehabKind
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Svaki `check:` iz DB 3.5-3.6 prekida nevažeću izmenu sa imenom provere (JSON provere se ne izvršavaju u
 * Robolectric-u, D117; njihov SQL proverava `PlanSchemaTest`).
 */
@RunWith(RobolectricTestRunner::class)
class PlanConstraintsTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var w: PlanFixtures.World

    /** Odbijena revizija 2 (`revision`, bez markera): bira se tamo gde `kind` i `revision_no` treba razdvojiti. */
    private var revision2 = 0L
    private var readiness = 0L
    private var rehab = 0L
    private var adjustment = 0L
    private var session2 = 0L
    private var setLog = 0L

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
        w = PlanFixtures.insertWorld(db)
        runBlocking {
            revision2 =
                db.planDao().insertPlanVersion(
                    PlanFixtures.newVersion(w.base, revisionNo = 2, status = DecisionStatus.REJECTED),
                )
            readiness =
                db.sessionDao().insertReadinessLog(
                    ReadinessLogEntity(
                        localDate = PlanFixtures.DAY1,
                        status = ReadinessStatus.GREEN,
                        inputCompletenessPct = 100,
                        engineVersion = "1.1.0",
                        ruleConfigId = w.base.ruleConfig,
                        createdAt = PlanFixtures.NOW,
                        updatedAt = PlanFixtures.NOW,
                    ),
                )
            rehab =
                db.sessionDao().insertRehabLog(
                    RehabLogEntity(
                        localDate = PlanFixtures.DAY1,
                        kind = RehabKind.REHAB,
                        createdAt = PlanFixtures.NOW,
                    ),
                )
            session2 = db.sessionDao().insertSession(PlanFixtures.newSession(w.base, w.day2, PlanFixtures.DAY2))
            adjustment =
                db.sessionDao().insertPlanAdjustment(
                    PlanAdjustmentEntity(
                        sessionId = w.session,
                        scope = AdjustmentScope.SESSION,
                        action = AdjustmentAction.REDUCE_SETS,
                        reasonCode = ReasonCode.USER_REDUCE,
                        source = ChangeSource.USER,
                        createdAt = PlanFixtures.NOW,
                    ),
                )
            setLog =
                db.sessionDao().insertSetLog(
                    SetLogEntity(
                        planItemId = w.snapshotItem,
                        sessionId = w.session,
                        setIndex = 0,
                        loggedAt = PlanFixtures.NOW,
                        updatedAt = PlanFixtures.NOW,
                    ),
                )
        }
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun assertAborts(
        check: String,
        statement: String,
    ) {
        val error = assertThrows(statement, SQLiteConstraintException::class.java) { sql.execSQL(statement) }
        assertTrue("$statement: ${error.message}", error.message.orEmpty().contains(check))
    }

    private fun update(
        table: String,
        set: String,
        id: Long,
        check: String,
    ) = assertAborts(check, "UPDATE $table SET $set WHERE id = $id")

    private fun longText(chars: Int) = "hex(zeroblob(${chars / 2}))"

    @Test
    fun `plan_version provere`() {
        val t = "plan_version"
        update(t, "revision_no = 0", revision2, "chk_plan_version_revision_no")
        update(t, "kind = 'zzz'", revision2, "chk_plan_version_kind")
        update(t, "kind = 'baseline'", revision2, "chk_plan_version_kind_revision")
        update(t, "revision_no = 2", w.version, "chk_plan_version_kind_revision")
        update(t, "status = 'zzz'", revision2, "chk_plan_version_status")
        update(t, "scope = 'set'", revision2, "chk_plan_version_scope")
        update(t, "effective_from = '2026-02-31'", revision2, "chk_plan_version_effective_from")
        update(t, "effective_to = '16.11.2026'", revision2, "chk_plan_version_effective_to")
        update(t, "reason_code = 'Bad-Code'", revision2, "chk_plan_version_reason_code")
        update(t, "reason_code = '1abc'", revision2, "chk_plan_version_reason_code")
        update(t, "source = 'zzz'", revision2, "chk_plan_version_source")
        update(t, "decided_by = 'zzz'", revision2, "chk_plan_version_decided_by")
        update(t, "explanation = ${longText(602)}", revision2, "chk_plan_version_explanation")
        update(t, "open_marker = 2", revision2, "chk_plan_version_open_marker")
        // `open_marker = 1` ⇔ `proposed`.
        update(t, "status = 'proposed'", revision2, "chk_plan_version_marker")
        update(t, "open_marker = NULL", w.version, "chk_plan_version_marker")
        update(t, "status = 'confirmed'", w.version, "chk_plan_version_marker")
    }

    @Test
    fun `plan_version insert sa nevazecim redom prekida`() {
        val bad = PlanFixtures.newVersion(w.base, revisionNo = 3, status = DecisionStatus.CONFIRMED)
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { db.planDao().insertPlanVersion(bad.copy(openMarker = 1)) }
        }
        val kindMismatch = bad.copy(kind = PlanVersionKind.BASELINE)
        val error =
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { db.planDao().insertPlanVersion(kindMismatch) }
            }
        assertTrue(error.message.orEmpty().contains("chk_plan_version_kind_revision"))
    }

    @Test
    fun `plan_week i plan_day provere`() {
        update("plan_week", "week_index = -1", w.week, "chk_plan_week_week_index")
        update("plan_week", "week_kind = 'zzz'", w.week, "chk_plan_week_week_kind")
        update("plan_week", "start_date = '2026-13-01'", w.week, "chk_plan_week_start_date")
        update("plan_week", "end_date = 'x'", w.week, "chk_plan_week_end_date")

        val d = "plan_day"
        update(d, "layer = 'zzz'", w.day, "chk_plan_day_layer")
        update(d, "layer = 'session'", w.day, "chk_plan_day_session_layer")
        update(d, "session_id = ${w.session}", w.day, "chk_plan_day_session_layer")
        update(d, "date = '2026-11-31'", w.day, "chk_plan_day_date")
        update(d, "week_index = -1", w.day, "chk_plan_day_week_index")
        update(d, "day_type = 'zzz'", w.day, "chk_plan_day_day_type")
        update(d, "day_role = 'zzz'", w.day, "chk_plan_day_day_role")
        update(d, "elbow_phase = 'L9'", w.day, "chk_plan_day_elbow_phase")
        update(d, "dips_phase = 'P9'", w.day, "chk_plan_day_dips_phase")
        update(d, "current_marker = 2", w.day, "chk_plan_day_current_marker")
        update(d, "current_marker = 1", w.snapshotDay, "chk_plan_day_marker_layer")
    }

    @Test
    fun `plan_block provere`() {
        val t = "plan_block"
        update(t, "kind = 'zzz'", w.block, "chk_plan_block_kind")
        update(t, "rest_kind = 'zzz'", w.block, "chk_plan_block_rest_kind")
        update(t, "sets = 0", w.block, "chk_plan_block_sets")
        update(t, "rest_sec = -1", w.block, "chk_plan_block_rest_sec")
        update(t, "rest_per_rep_sec = -1", w.block, "chk_plan_block_rest_per_rep_sec")
        update(t, "emom_interval_sec = 0", w.block, "chk_plan_block_emom_interval_sec")
    }

    @Test
    fun `plan_item provere`() {
        val t = "plan_item"
        update(t, "role = 'zzz'", w.item, "chk_plan_item_role")
        update(t, "base_code = 'ZZ'", w.item, "chk_plan_item_base_code")
        update(t, "per_leg = 2", w.item, "chk_plan_item_per_leg")
        update(t, "unilateral = 2", w.item, "chk_plan_item_unilateral")
        update(t, "rehab_substitution = 2", w.item, "chk_plan_item_rehab_substitution")
        update(t, "reps = -1", w.item, "chk_plan_item_reps")
        update(t, "duration_sec = -1, reps = NULL", w.item, "chk_plan_item_duration_sec")
        update(t, "target_rir = 6", w.item, "chk_plan_item_target_rir")
        update(t, "target_rir = -1", w.item, "chk_plan_item_target_rir")
        update(t, "rep_range_min = 8, rep_range_max = 6", w.item, "chk_plan_item_rep_range")
        // Tačno jedno od reps / reps_scheme_json / duration_sec.
        update(t, "duration_sec = 30", w.item, "chk_plan_item_dose_exactly_one")
        update(t, "reps_scheme_json = '[3,2]'", w.item, "chk_plan_item_dose_exactly_one")
        update(t, "reps = NULL", w.item, "chk_plan_item_dose_exactly_one")
        // Prekid serija: oba polja zajedno, samo u session sloju, kod je iz kataloga.
        update(t, "cancelled_from_set = 1", w.snapshotItem, "chk_plan_item_cancel_pair")
        update(t, "cancel_reason_code = 'safety_stop'", w.snapshotItem, "chk_plan_item_cancel_pair")
        update(
            t,
            "cancelled_from_set = -1, cancel_reason_code = 'safety_stop'",
            w.snapshotItem,
            "chk_plan_item_cancelled_from_set",
        )
        update(
            t,
            "cancelled_from_set = 1, cancel_reason_code = 'Bad Code'",
            w.snapshotItem,
            "chk_plan_item_cancel_reason_code",
        )
        update(t, "cancelled_from_set = 1, cancel_reason_code = 'safety_stop'", w.item, "chk_plan_item_cancel_layer")
    }

    @Test
    fun `plan_item insert sa dve doze prekida`() {
        val error =
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking {
                    db.planDao().insertPlanItem(
                        PlanItemEntity(
                            planBlockId = w.block,
                            position = 5,
                            exerciseCode = "zgib",
                            reps = 5,
                            durationSec = 30,
                        ),
                    )
                }
            }
        assertTrue(error.message.orEmpty().contains("chk_plan_item_dose_exactly_one"))
        val none =
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking {
                    db.planDao().insertPlanItem(
                        PlanItemEntity(planBlockId = w.block, position = 6, exerciseCode = "zgib"),
                    )
                }
            }
        assertTrue(none.message.orEmpty().contains("chk_plan_item_dose_exactly_one"))
    }

    @Test
    fun `session provere`() {
        val t = "session"
        update(t, "status = 'zzz'", w.session, "chk_session_status")
        update(t, "readiness_status = 'zzz'", w.session, "chk_session_readiness_status")
        update(t, "end_reason = 'zzz'", w.session, "chk_session_end_reason")
        update(t, "skip_reason = 'zzz'", w.session, "chk_session_skip_reason")
        update(t, "duration_min = 0", w.session, "chk_session_duration_min")
        update(t, "duration_min = 601", w.session, "chk_session_duration_min")
        update(t, "session_rpe = 0", w.session, "chk_session_session_rpe")
        update(t, "session_rpe = 11", w.session, "chk_session_session_rpe")
        update(t, "status = 'skipped'", w.session, "chk_session_skip_reason_required")
        update(t, "note = ${longText(2002)}", w.session, "chk_session_note")
        update(t, "local_date = '2026-00-10'", w.session, "chk_session_local_date")
        update(t, "plan_day_id = ${w.snapshotDay}", w.session, "chk_session_plan_day_layer")
        // Dobar upis prolazi.
        sql.execSQL("UPDATE session SET status = 'skipped', skip_reason = 'time' WHERE id = ${w.session}")
    }

    @Test
    fun `set_log provere`() {
        val t = "set_log"
        update(t, "set_index = -1", setLog, "chk_set_log_set_index")
        update(t, "actual_reps = 1000", setLog, "chk_set_log_actual_reps")
        update(t, "actual_reps = -1", setLog, "chk_set_log_actual_reps")
        update(t, "actual_duration_sec = -1", setLog, "chk_set_log_actual_duration_sec")
        update(t, "done = 2", setLog, "chk_set_log_done")
        update(t, "skip_reason = 'zzz'", setLog, "chk_set_log_skip_reason")
        update(t, "done = 0", setLog, "chk_set_log_skip_reason_required")
        update(t, "rir = 11", setLog, "chk_set_log_rir")
        update(t, "is_rir_reference = 2", setLog, "chk_set_log_is_rir_reference")
        update(t, "technique_ok = 2", setLog, "chk_set_log_technique_ok")
        // `set_log` pokazuje samo na stavke session sloja i to sesije koja je upisana.
        // Stavka plan sloja krši i sloj i podudaranje sesije (koji trigger prvi prekine nije određeno).
        update(t, "plan_item_id = ${w.item}", setLog, "chk_set_log_session_")
        update(t, "session_id = $session2", setLog, "chk_set_log_session_match")
        // Dobar upis: neodrađena serija sa razlogom.
        sql.execSQL("UPDATE set_log SET done = 0, skip_reason = 'pain' WHERE id = $setLog")
    }

    @Test
    fun `plan_adjustment provere`() {
        val t = "plan_adjustment"
        update(t, "scope = 'zzz'", adjustment, "chk_plan_adjustment_scope")
        update(t, "action = 'zzz'", adjustment, "chk_plan_adjustment_action")
        update(t, "reason_code = 'Bad Code'", adjustment, "chk_plan_adjustment_reason_code")
        update(t, "source = 'zzz'", adjustment, "chk_plan_adjustment_source")
        // Tačno jedno od session_id / plan_version_id.
        update(t, "plan_version_id = ${w.version}", adjustment, "chk_plan_adjustment_owner")
        update(t, "session_id = NULL", adjustment, "chk_plan_adjustment_owner")
    }

    @Test
    fun `readiness_log provere`() {
        val t = "readiness_log"
        update(t, "local_date = '2026-1-1'", readiness, "chk_readiness_log_local_date")
        update(t, "sleep_min = 961", readiness, "chk_readiness_log_sleep_min")
        update(t, "sleep_quality = 6", readiness, "chk_readiness_log_sleep_quality")
        update(t, "sleep_quality = 0", readiness, "chk_readiness_log_sleep_quality")
        update(t, "sleep_source = 'zzz'", readiness, "chk_readiness_log_sleep_source")
        update(t, "energy = 6", readiness, "chk_readiness_log_energy")
        update(t, "fatigue = 0", readiness, "chk_readiness_log_fatigue")
        update(t, "stress = 6", readiness, "chk_readiness_log_stress")
        update(t, "new_symptoms = 2", readiness, "chk_readiness_log_new_symptoms")
        update(t, "symptoms_note = ${longText(1002)}", readiness, "chk_readiness_log_symptoms_note")
        update(t, "morning_hr_bpm = 29", readiness, "chk_readiness_log_morning_hr_bpm")
        update(t, "morning_hr_bpm = 221", readiness, "chk_readiness_log_morning_hr_bpm")
        update(t, "hr_source = 'zzz'", readiness, "chk_readiness_log_hr_source")
        update(t, "status = 'zzz'", readiness, "chk_readiness_log_status")
        update(t, "input_completeness_pct = 101", readiness, "chk_readiness_log_input_completeness_pct")
    }

    @Test
    fun `rehab_log provere`() {
        val t = "rehab_log"
        update(t, "local_date = 'x'", rehab, "chk_rehab_log_local_date")
        update(t, "kind = 'zzz'", rehab, "chk_rehab_log_kind")
        update(t, "done = 2", rehab, "chk_rehab_log_done")
        update(t, "minutes = 0", rehab, "chk_rehab_log_minutes")
        update(t, "minutes = 181", rehab, "chk_rehab_log_minutes")
        update(t, "dose_note = ${longText(502)}", rehab, "chk_rehab_log_dose_note")
    }

    @Test
    fun `plan_version_training_max baza je iz test_code`() {
        // Red zahteva training_max_revision (oblast T031); proverava se samo SQL tekst provere.
        val check =
            PlanConstraints.all
                .first { it.name == "chk_plan_version_training_max_base_code" }
        assertTrue(check.createSql().first().contains("NOT IN ('AZ',"))
        assertEquals(
            listOf("chk_plan_version_training_max_base_code_i", "chk_plan_version_training_max_base_code_u"),
            check.triggerNames(),
        )
    }
}
