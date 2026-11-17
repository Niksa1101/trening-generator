package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.dao.AuditDao
import dev.trening.data.db.dao.ProfileDao
import dev.trening.data.db.entity.AuditLogEntity
import dev.trening.data.db.entity.BodyMetricEntity
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.StateTransitionEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.data.db.mapper.ruleConfigEntity
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.WizardStep
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import dev.trening.engine.rules.RuleOverrides
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.LocalDate

/** Robolectric DAO testovi za DB 3.1 i 3.10 (T030) nad Room bazom u memoriji. */
@RunWith(RobolectricTestRunner::class)
class ProfileAreaDaoTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var profile: ProfileDao
    private lateinit var audit: AuditDao

    private val now = TestDatabases.FIXED_INSTANT
    private val day = LocalDate.of(2026, 11, 17)

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
        profile = db.profileDao()
        audit = db.auditDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // --- app_meta -----------------------------------------------------------------------------------

    @Test
    fun `app_meta restore podaci se upisuju bez promene instalacije`() =
        runBlocking {
            assertEquals(1, profile.markRestored(now.plusSeconds(5), 1, now.minusSeconds(60)))
            val meta = checkNotNull(profile.appMeta())
            assertEquals(TestDatabases.TEST_INSTALLATION_ID, meta.installationId)
            assertEquals(now.plusSeconds(5), meta.restoredAt)
            assertEquals(1, meta.restoredFromSchemaVersion)
            assertEquals(now.minusSeconds(60), meta.restoredBackupCreatedAt)
        }

    // --- training_profile ---------------------------------------------------------------------------

    @Test
    fun `profil ima DB podrazumevane vrednosti i prolazi round-trip kroz Room`() =
        runBlocking {
            profile.insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
            val row = checkNotNull(profile.trainingProfile())
            assertEquals(26, row.defaultHorizonWeeks)
            assertEquals(
                Triple(34, 33, 33),
                Triple(row.priorityMaxPct, row.priorityIzdrzljivostPct, row.priorityIzgledPct),
            )
            assertTrue(row.rehabEnabled && row.prehabEnabled)
            assertFalse(row.hashimoto)
            assertEquals("Rehab podlaktice", row.rehabText)
            assertEquals("{}", row.ruleOverridesJson)
            assertEquals("Europe/Belgrade", row.timezone)
            assertEquals(1, row.version)
            assertNull(row.thyroidStatus)
            assertNull(row.priorityTiebreakGoal)
        }

    @Test
    fun `SQL default profila (bez kolona) jednak je Kotlin default-u`() {
        sql.execSQL("INSERT INTO training_profile (id, created_at, updated_at) VALUES (1, 1, 1)")
        val row = runBlocking { checkNotNull(profile.trainingProfile()) }
        assertEquals(TrainingProfileEntity(createdAt = row.createdAt, updatedAt = row.updatedAt), row)
    }

    @Test
    fun `izmena profila sa optimistic concurrency`() =
        runBlocking {
            profile.insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
            val later = now.plusSeconds(60)
            assertEquals(1, profile.bumpTrainingProfileVersion(expectedVersion = 1, updatedAt = later))
            val loaded = checkNotNull(profile.trainingProfile())
            assertEquals(2, loaded.version)
            val edited =
                loaded.copy(
                    thyroidStatus = ThyroidStatus.STABLE,
                    priorityTiebreakGoal = Goal.MAX,
                    hashimoto = true,
                    sessionMinutesTarget = 60,
                )
            assertEquals(1, profile.updateTrainingProfile(edited))
            assertEquals(edited, profile.trainingProfile())
            // Zastareo pozivalac (još vidi verziju 1) dobija 0 redova, `stale`.
            assertEquals(0, profile.bumpTrainingProfileVersion(expectedVersion = 1, updatedAt = later))
        }

    @Test
    fun `profil se emituje kao Flow`() =
        runBlocking {
            assertNull(profile.observeTrainingProfile().first())
            profile.insertTrainingProfile(TrainingProfileEntity(createdAt = now, updatedAt = now))
            assertNotNull(profile.observeTrainingProfile().first())
        }

    // --- equipment_item -----------------------------------------------------------------------------

    @Test
    fun `dostupna oprema i tezine bucica`() =
        runBlocking {
            profile.insertEquipmentItem(EquipmentItemEntity(kind = EquipmentKind.PULLUP_BAR, addedAt = now))
            profile.insertEquipmentItem(
                EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 10_000, quantity = 2, addedAt = now),
            )
            val fiveKg =
                profile.insertEquipmentItem(
                    EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 5_000, addedAt = now),
                )
            val retired =
                profile.insertEquipmentItem(
                    EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 2_500, addedAt = now),
                )
            val unavailable =
                profile.insertEquipmentItem(
                    EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 20_000, addedAt = now),
                )
            profile.insertEquipmentItem(
                EquipmentItemEntity(kind = EquipmentKind.DUMBBELL, loadG = 10_000, addedAt = now),
            )

            assertEquals(listOf(2_500, 5_000, 10_000, 20_000), profile.availableDumbbellLoadsG())
            assertEquals(1, profile.retireEquipmentItem(retired, now.plusSeconds(1)))
            assertEquals(1, profile.setEquipmentAvailable(unavailable, false))
            assertEquals(listOf(5_000, 10_000), profile.availableDumbbellLoadsG())
            // Izbačen komad ostaje u istoriji i ne vraća se u upotrebu.
            assertEquals(0, profile.retireEquipmentItem(retired, now.plusSeconds(2)))
            assertEquals(0, profile.setEquipmentAvailable(retired, true))
            assertEquals(6, profile.equipmentItems().size)
            assertEquals(4, profile.availableEquipment().size)
            assertEquals(4, profile.observeAvailableEquipment().first().size)

            val row = checkNotNull(profile.equipmentItems().single { it.id == fiveKg })
            assertEquals(1, profile.updateEquipmentItem(row.copy(label = "5 kg")))
            assertEquals("5 kg", profile.equipmentItems().single { it.id == fiveKg }.label)
        }

    // --- user_restriction ---------------------------------------------------------------------------

    @Test
    fun `ograničenja važe u svom periodu`() =
        runBlocking {
            val open =
                profile.insertUserRestriction(
                    UserRestrictionEntity(
                        kind = RestrictionKind.FORBID_HANG,
                        activeFrom = day,
                        createdAt = now,
                    ),
                )
            val limited =
                profile.insertUserRestriction(
                    UserRestrictionEntity(
                        kind = RestrictionKind.LIMIT_REPS_PER_SET,
                        targetCode = "sklek",
                        limitValue = 12,
                        activeFrom = day.minusDays(10),
                        activeTo = day,
                        createdAt = now,
                    ),
                )
            assertEquals(listOf(open, limited), profile.activeUserRestrictions(day).map { it.id })
            assertEquals(listOf(open), profile.activeUserRestrictions(day.plusDays(1)).map { it.id })
            assertEquals(emptyList<Long>(), profile.activeUserRestrictions(day.minusDays(11)).map { it.id })
            assertEquals(2, profile.observeActiveUserRestrictions(day).first().size)

            assertEquals(1, profile.endUserRestriction(open, day.plusDays(3)))
            assertEquals(0, profile.endUserRestriction(open, day.plusDays(9)))
            assertEquals(emptyList<Long>(), profile.activeUserRestrictions(day.plusDays(4)).map { it.id })
            assertEquals(2, profile.userRestrictions().size)
            assertEquals(emptyList<Long>(), profile.userRestrictionsForInjury(99).map { it.id })
        }

    // --- tolerated_reference ------------------------------------------------------------------------

    private fun tolerated(
        exercise: String,
        reps: Int? = 10,
        total: Int? = null,
        variant: String = "std",
        at: Instant = now,
    ) = ToleratedReferenceEntity(
        exerciseCode = exercise,
        variantCode = variant,
        repsPerSet = reps,
        totalPerSession = total,
        source = ToleratedSource.USER,
        observedOn = day,
        createdAt = at,
    )

    @Test
    fun `izmena tolerisane doze zamenjuje važeći red i čuva istoriju`() =
        runBlocking {
            val first = profile.replaceToleratedReference(tolerated("sklek", reps = 10))
            val second = profile.replaceToleratedReference(tolerated("sklek", reps = 15, at = now.plusSeconds(60)))
            val other = profile.replaceToleratedReference(tolerated("sklek", reps = 20, variant = "guma"))

            assertEquals(setOf(other, second), profile.currentToleratedReferences().map { it.id }.toSet())
            assertEquals(15, checkNotNull(profile.currentToleratedReference("sklek", "std")).repsPerSet)
            val history = profile.toleratedReferenceHistory("sklek", "std")
            assertEquals(listOf(second, first), history.map { it.id })
            val old = history.last()
            assertNull(old.currentMarker)
            assertEquals(now.plusSeconds(60), old.supersededAt)
            assertEquals(2, profile.observeCurrentToleratedReferences().first().size)
        }

    @Test
    fun `dva važeća reda za istu vežbu i varijantu se odbijaju`() {
        runBlocking { profile.insertToleratedReference(tolerated("sklek")) }
        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking { profile.insertToleratedReference(tolerated("sklek", reps = 12)) }
        }
        // Zamenjeni redovi (marker NULL) se ne sudaraju, bilo koliko ih ima.
        sql.execSQL(
            "UPDATE tolerated_reference SET current_marker = NULL, superseded_at = 1 WHERE exercise_code = 'sklek'",
        )
        runBlocking { profile.insertToleratedReference(tolerated("sklek", reps = 12)) }
        sql.execSQL(
            "UPDATE tolerated_reference SET current_marker = NULL, superseded_at = 2 WHERE exercise_code = 'sklek' AND reps_per_set = 12",
        )
        runBlocking { profile.insertToleratedReference(tolerated("sklek", reps = 14)) }
        assertEquals(1L, count("SELECT COUNT(*) FROM tolerated_reference WHERE current_marker = 1"))
        assertEquals(3L, count("SELECT COUNT(*) FROM tolerated_reference"))
    }

    // --- wizard_draft -------------------------------------------------------------------------------

    @Test
    fun `wizard nacrt se pravi, menja i briše`() =
        runBlocking {
            assertNull(profile.wizardDraft())
            profile.insertWizardDraft(WizardDraftEntity(completionKey = "key-1", startedAt = now, updatedAt = now))
            val draft = checkNotNull(profile.wizardDraft())
            assertEquals(WizardStep.GOALS, draft.step)
            assertEquals("{}", draft.payloadJson)

            assertEquals(1, profile.bumpWizardDraftVersion(expectedVersion = 1, updatedAt = now.plusSeconds(5)))
            val next =
                draft.copy(
                    step = WizardStep.TOLERATED,
                    payloadJson = """{"goals":[1,2]}""",
                    version = 2,
                    updatedAt = now.plusSeconds(5),
                )
            assertEquals(1, profile.updateWizardDraft(next))
            assertEquals(next, profile.wizardDraft())
            assertEquals(next, profile.observeWizardDraft().first())
            assertEquals(0, profile.bumpWizardDraftVersion(expectedVersion = 1, updatedAt = now))

            // Singleton: drugi nacrt se ne može upisati.
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking {
                    profile.insertWizardDraft(
                        WizardDraftEntity(completionKey = "key-2", startedAt = now, updatedAt = now),
                    )
                }
            }
            assertEquals(1, profile.deleteWizardDraft())
            assertNull(profile.wizardDraft())
        }

    @Test
    fun `svi koraci wizarda iz D103 prolaze, confirm ne`() {
        runBlocking {
            profile.insertWizardDraft(WizardDraftEntity(completionKey = "k", startedAt = now, updatedAt = now))
            for (step in WizardStep.entries) {
                sql.execSQL("UPDATE wizard_draft SET step = ?", arrayOf<Any>(step.code))
                assertEquals(step, checkNotNull(profile.wizardDraft()).step)
            }
        }
        val error =
            assertThrows(
                SQLiteConstraintException::class.java,
            ) { sql.execSQL("UPDATE wizard_draft SET step = 'confirm'") }
        assertTrue(error.message.orEmpty().contains("chk_wizard_draft_step"))
    }

    // --- body_metric --------------------------------------------------------------------------------

    @Test
    fun `telesna masa je jedan red po danu`() =
        runBlocking {
            profile.upsertBodyMetric(day, 80_500, DataSource.MANUAL, now)
            profile.upsertBodyMetric(day, 80_200, DataSource.HEALTH_CONNECT, now.plusSeconds(10))
            profile.upsertBodyMetric(day.plusDays(2), 79_900, DataSource.MANUAL, now)
            val row = checkNotNull(profile.bodyMetric(day))
            assertEquals(80_200, row.massG)
            assertEquals(DataSource.HEALTH_CONNECT, row.source)
            assertEquals(now, row.createdAt)
            assertEquals(
                listOf(day, day.plusDays(2)),
                profile.bodyMetricsBetween(day, day.plusDays(5)).map { it.localDate },
            )
            assertEquals(day.plusDays(2), checkNotNull(profile.latestBodyMetric()).localDate)
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking {
                    profile.insertBodyMetric(
                        BodyMetricEntity(localDate = day, massG = 81_000, createdAt = now),
                    )
                }
            }
            assertEquals(1, profile.deleteBodyMetric(day))
            assertNull(profile.bodyMetric(day))
        }

    // --- rule_config --------------------------------------------------------------------------------

    @Test
    fun `rule_config se deduplikuje po hash-u`() =
        runBlocking {
            val plain = ruleConfigEntity(RuleOverrides.of(emptyMap(), RuleConfigs.current), now)
            val again = ruleConfigEntity(RuleOverrides.of(emptyMap(), RuleConfigs.current), now.plusSeconds(99))
            val sleep7 =
                ruleConfigEntity(
                    RuleOverrides.of(
                        mapOf(RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW.code to 7.0),
                        RuleConfigs.current,
                    ),
                    now,
                )
            assertEquals(plain.configHash, again.configHash)
            val id1 = profile.ensureRuleConfig(plain)
            val id2 = profile.ensureRuleConfig(again)
            val id3 = profile.ensureRuleConfig(sleep7)
            assertEquals(id1, id2)
            assertTrue(id3 != id1)
            assertEquals(2, profile.ruleConfigs().size)
            assertEquals(now, checkNotNull(profile.ruleConfig(id1)).createdAt)
            assertEquals(id3, checkNotNull(profile.ruleConfigByHash(sleep7.configHash)).id)
            assertEquals(-1L, profile.insertRuleConfigIfAbsent(plain))
            // Čist INSERT istog hash-a je greška (unique indeks).
            assertThrows(SQLiteConstraintException::class.java) { runBlocking { profile.insertRuleConfig(plain) } }
            Unit
        }

    // --- state_transition i audit_log ---------------------------------------------------------------

    private fun transition(
        key: String,
        entityId: Long = 7,
        at: Instant = now,
    ) = StateTransitionEntity(
        idempotencyKey = key,
        command = "ConfirmPlanVersion",
        status = CommandStatus.APPLIED,
        entityType = AuditEntity.PLAN_VERSION,
        entityId = entityId,
        fromState = "proposed",
        toState = "confirmed",
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.USER,
        resultJson = """{"plan_version_id":7}""",
        occurredAt = at,
    )

    private fun auditRow(
        transitionId: Long?,
        event: String = "plan_version_confirmed",
        entityId: Long = 7,
        at: Instant = now,
    ) = AuditLogEntity(
        stateTransitionId = transitionId,
        entityType = AuditEntity.PLAN_VERSION,
        entityId = entityId,
        event = event,
        fromState = "proposed",
        toState = "confirmed",
        reasonCode = ReasonCode.INITIAL_PLAN,
        source = ChangeSource.USER,
        detailsJson = """{"cycle_id":3}""",
        engineVersion = "2.0.0",
        occurredAt = at,
        localDate = day,
    )

    @Test
    fun `idempotency ključ je jedinstven i ponovljena komanda ne upisuje`() =
        runBlocking {
            val id = audit.insertStateTransitionIfAbsent(transition("confirm:plan_version:7:v1"))
            assertTrue(id > 0)
            assertEquals(
                -1L,
                audit.insertStateTransitionIfAbsent(transition("confirm:plan_version:7:v1", entityId = 8)),
            )
            assertEquals(1L, count("SELECT COUNT(*) FROM state_transition"))
            val stored = checkNotNull(audit.stateTransitionByKey("confirm:plan_version:7:v1"))
            assertEquals(7L, stored.entityId)
            assertEquals("""{"plan_version_id":7}""", stored.resultJson)
            assertEquals(stored, audit.stateTransition(id))
            assertNull(audit.stateTransitionByKey("nepoznat"))
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { audit.insertStateTransition(transition("confirm:plan_version:7:v1")) }
            }
            Unit
        }

    @Test
    fun `komanda pravi jedan red prelaza i više audit redova`() =
        runBlocking {
            val first = audit.insertStateTransition(transition("k1", at = now))
            val second = audit.insertStateTransition(transition("k2", entityId = 9, at = now.plusSeconds(30)))
            val ids =
                audit.insertAuditLogs(
                    listOf(
                        auditRow(first),
                        auditRow(first, event = "cycle_status_changed", entityId = 3),
                        auditRow(second, entityId = 9, at = now.plusSeconds(30)),
                    ),
                )
            audit.insertAuditLog(auditRow(null, event = "backup_exported", entityId = 1, at = now.plusSeconds(90)))
            assertEquals(3, ids.size)

            assertEquals(listOf(first), audit.stateTransitionsFor(AuditEntity.PLAN_VERSION, 7).map { it.id })
            assertEquals(listOf(second, first), audit.recentStateTransitions(10).map { it.id })
            assertEquals(listOf(second), audit.recentStateTransitions(1).map { it.id })
            assertEquals(2, audit.auditLogForTransition(first).size)
            assertEquals(
                listOf("plan_version_confirmed"),
                audit.auditLogFor(AuditEntity.PLAN_VERSION, 7).map { it.event },
            )
            assertEquals(1, audit.auditLogByEvent("backup_exported", 5).size)
            assertEquals(4, audit.auditLogBetween(day, day).size)
            assertEquals(0, audit.auditLogBetween(day.plusDays(1), day.plusDays(2)).size)
            assertEquals("backup_exported", audit.recentAuditLog(1).single().event)
            assertEquals(4L, audit.auditLogCount())
            assertEquals(ids.first(), checkNotNull(audit.auditLog(ids.first())).id)
        }

    @Test
    fun `audit i prelazi su append-only`() {
        val transitionId = runBlocking { audit.insertStateTransition(transition("k1")) }
        val auditId = runBlocking { audit.insertAuditLog(auditRow(transitionId)) }
        for ((statement, name) in listOf(
            "UPDATE audit_log SET event = 'x_y' WHERE id = $auditId" to "imm_audit_log",
            "DELETE FROM audit_log WHERE id = $auditId" to "imm_audit_log",
            "UPDATE state_transition SET command = 'X' WHERE id = $transitionId" to "imm_state_transition",
            "DELETE FROM state_transition WHERE id = $transitionId" to "imm_state_transition",
        )) {
            val error = assertThrows(statement, SQLiteConstraintException::class.java) { sql.execSQL(statement) }
            assertTrue(statement, error.message.orEmpty().contains(name))
        }
        assertEquals(1L, count("SELECT COUNT(*) FROM audit_log"))
        assertEquals(1L, count("SELECT COUNT(*) FROM state_transition"))
    }

    @Test
    fun `prelaz sa audit redovima se ne može obrisati ni da je dozvoljeno`() {
        // FK RESTRICT iz audit_log je druga linija odbrane iza `imm_state_transition`.
        val transitionId = runBlocking { audit.insertStateTransition(transition("k1")) }
        runBlocking { audit.insertAuditLog(auditRow(transitionId)) }
        sql.execSQL("DROP TRIGGER imm_state_transition_d")
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("DELETE FROM state_transition WHERE id = $transitionId")
        }
    }

    private fun count(query: String): Long =
        sql.query(query).use {
            it.moveToFirst()
            it.getLong(0)
        }
}
