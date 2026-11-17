package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.constraint.DbConstraints
import dev.trening.data.db.constraint.InjuryConstraints
import dev.trening.data.db.converter.InjuryCodecs
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.SpecPriority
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

/** DB 3.7-3.9: kolone, provere, markeri, DAO upiti (T033). */
@RunWith(RobolectricTestRunner::class)
class InjuryAreaTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase
    private lateinit var parents: InjuryTestFixtures.Parents

    private val dao get() = db.injuryDao()
    private val now = InjuryTestFixtures.NOW
    private val fx = InjuryTestFixtures

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
        parents = fx.insertParents(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    // --- šema ---

    @Test
    fun `svaka kolona iz DB 3_7-3_9 postoji, NOT NULL i default po specifikaciji`() {
        for ((table, expected) in EXPECTED_COLUMNS) {
            val actual = columns(table)
            assertEquals("kolone $table", expected.keys, actual.keys)
            for ((name, notNull) in expected) {
                assertEquals("$table.$name NOT NULL", notNull, actual.getValue(name).notNull)
            }
        }
        assertEquals("'elbow'", columns("injury_state").getValue("region").default)
        assertEquals("'active'", columns("injury_state").getValue("status").default)
        assertEquals("'proposed'", columns("phase_decision").getValue("status").default)
        assertEquals("'{}'", columns("phase_decision").getValue("evidence_json").default)
        assertEquals("'opste'", columns("pain_log").getValue("location").default)
        assertEquals("'{}'", columns("recovery_phase").getValue("constraints_json").default)
        assertEquals("'[]'", columns("recovery_phase").getValue("reasons_json").default)
        assertEquals("'std'", columns("accessory_progress").getValue("variant_code").default)
        assertEquals("0", columns("accessory_progress").getValue("unilateral").default)
    }

    @Test
    fun `safety_event nema nijednu kolonu za zaobilazenje`() {
        val names = columns("safety_event").keys
        assertTrue(names.none { "override" in it || "bypass" in it || "ignore" in it || "force" in it })
    }

    @Test
    fun `pain_log lokacija je NOT NULL pa unique kljuc radi`() {
        assertTrue(columns("pain_log").getValue("location").notNull)
        val indexed = indexColumns("pain_log").single { it.first == "unique" }.second
        assertEquals(listOf("reference_date", "moment", "region", "side", "location"), indexed)
    }

    @Test
    fun `provere oblasti su instalirane, a JSON provere postoje u SQL-u`() {
        val installed = DbConstraints.installedTriggerNames(sql)
        val (json, plain) = InjuryConstraints.all.partition { it.usesJsonFunctions }
        assertEquals(
            setOf("chk_phase_decision_evidence", "chk_recovery_phase_json", "chk_safety_event_symptoms"),
            json.map { it.name }.toSet(),
        )
        assertTrue(plain.isNotEmpty())
        assertTrue(installed.containsAll(plain.flatMap { it.triggerNames() }))
        // Robolectric SQLite nema JSON: te provere se ovde ne instaliraju (D117), pa se proverava njihov SQL.
        assertTrue(json.none { c -> c.triggerNames().any { it in installed } })
        val symptoms = json.single { it.name == "chk_safety_event_symptoms" }.createSql().joinToString()
        assertTrue("json_array_length" in symptoms && "json_valid" in symptoms && "'sharp_pain'" in symptoms)
        val evidence = json.single { it.name == "chk_phase_decision_evidence" }.createSql().joinToString()
        assertTrue("json_valid(NEW.evidence_json) = 0" in evidence)
    }

    // --- injury_state ---

    @Test
    fun `druga aktivna povreda iste regije pada, druga regija i razresena prolaze`() =
        runBlocking<Unit> {
            val first = dao.insertInjuryState(fx.injuryState())
            expectAbort("injury_state") { dao.insertInjuryState(fx.injuryState()) }
            dao.insertInjuryState(fx.injuryState(region = BodyRegion.SHOULDER))
            // Razrešena epizoda oslobađa mesto.
            val active = checkNotNull(dao.injuryState(first))
            dao.updateInjuryState(
                active.copy(
                    status = InjuryStatus.RESOLVED,
                    activeMarker = null,
                    resolvedOn = fx.TODAY,
                    resolvedAt = now,
                    version = 2,
                ),
            )
            assertNull(dao.activeInjury(BodyRegion.ELBOW))
            val second = dao.insertInjuryState(fx.injuryState(previous = first))
            assertEquals(second, dao.activeInjury(BodyRegion.ELBOW)?.id)
            assertEquals(listOf(second, first), dao.injuryHistory(BodyRegion.ELBOW).map { it.id })
            assertEquals(first, dao.injuryState(second)?.previousInjuryStateId)
        }

    @Test
    fun `marker povrede prati status, razresena traži datum`() =
        runBlocking<Unit> {
            val bad = fx.injuryState(status = InjuryStatus.RESOLVED).copy(activeMarker = 1)
            assertThrows(SQLiteConstraintException::class.java) { runBlocking { dao.insertInjuryState(bad) } }
            val noMarker = fx.injuryState().copy(activeMarker = null)
            expectCheck("chk_injury_state_marker") { dao.insertInjuryState(noMarker) }
            val noDate = fx.injuryState(status = InjuryStatus.RESOLVED).copy(resolvedOn = null)
            expectCheck("chk_injury_state_resolved") { dao.insertInjuryState(noDate) }
            val ok = dao.insertInjuryState(fx.injuryState())
            expectSql("chk_injury_state_dates", "UPDATE injury_state SET l_phase_since = '2026-02-30' WHERE id = $ok")
            expectSql("chk_injury_state_dates", "UPDATE injury_state SET activated_on = '16.11.2026' WHERE id = $ok")
            Unit
        }

    @Test
    fun `aktivna povreda i prvi upis faza se citaju preko DAO`() =
        runBlocking<Unit> {
            val id =
                dao.insertInjuryState(
                    fx.injuryState().copy(
                        currentLPhase = ElbowPhase.L1,
                        currentPPhase = DipsPhase.P0,
                        lPhaseSince = fx.TODAY,
                    ),
                )
            val row = checkNotNull(dao.activeInjury(BodyRegion.ELBOW))
            assertEquals(id, row.id)
            assertEquals(ElbowPhase.L1, row.currentLPhase)
            assertEquals(fx.TODAY, row.lPhaseSince)
            assertNull(row.pPhaseSince)
            assertEquals(1, row.version)
            assertEquals(InjuryStatus.ACTIVE, row.status)
        }

    // --- phase_decision ---

    @Test
    fun `jedna otvorena odluka po epizodi i vrsti faze`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val l = dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig))
            expectAbort("phase_decision") { dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig)) }
            val p =
                dao.insertPhaseDecision(
                    fx.phaseDecision(injury, parents.ruleConfig, kind = PhaseKind.P, from = "P0", to = "P1"),
                )
            assertEquals(listOf(l, p), dao.openPhaseDecisions(injury).map { it.id })
            assertEquals(l, dao.openPhaseDecision(injury, PhaseKind.L)?.id)

            // Potvrda skida marker i oslobađa mesto za sledeći predlog.
            val confirmed =
                checkNotNull(dao.phaseDecision(l)).copy(
                    status = DecisionStatus.CONFIRMED,
                    openMarker = null,
                    decidedAt = now,
                    decidedBy = ChangeSource.USER,
                    effectiveFrom = fx.TODAY,
                )
            dao.updatePhaseDecision(confirmed)
            assertNull(dao.openPhaseDecision(injury, PhaseKind.L))
            dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig, from = "L1", to = "L2"))
            assertEquals(2, dao.openPhaseDecisions(injury).size)
        }

    @Test
    fun `faze odluke moraju odgovarati vrsti faze, from je null samo za pocetnu`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            expectCheck("chk_phase_decision_phases") {
                dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig, to = "P1"))
            }
            expectCheck("chk_phase_decision_phases") {
                dao.insertPhaseDecision(
                    fx.phaseDecision(injury, parents.ruleConfig, kind = PhaseKind.P, from = "L0", to = "P1"),
                )
            }
            expectCheck("chk_phase_decision_phases") {
                dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig, from = null))
            }
            expectCheck("chk_phase_decision_phases") {
                dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig, to = "L9"))
            }
            // Početna odluka nema `from`.
            dao.insertPhaseDecision(
                fx.phaseDecision(
                    injury,
                    parents.ruleConfig,
                    from = null,
                    to = "L0",
                    decision = PhaseDecisionKind.POCETNA,
                    trigger = PhaseTrigger.ACTIVATION,
                    status = DecisionStatus.CONFIRMED,
                    decidedAt = now,
                    decidedBy = ChangeSource.SAFETY,
                    effectiveFrom = fx.TODAY,
                ),
            )
        }

    @Test
    fun `marker odluke prati status, hard stop odluka je odmah potvrdjena`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val confirmedWithMarker =
                fx.phaseDecision(injury, parents.ruleConfig, status = DecisionStatus.CONFIRMED, decidedAt = now)
            expectCheck("chk_phase_decision_marker") {
                dao.insertPhaseDecision(confirmedWithMarker.copy(openMarker = 1))
            }
            expectCheck("chk_phase_decision_marker") {
                dao.insertPhaseDecision(fx.phaseDecision(injury, parents.ruleConfig).copy(openMarker = null))
            }
            expectCheck("chk_phase_decision_safety") {
                dao.insertPhaseDecision(
                    fx.phaseDecision(
                        injury,
                        parents.ruleConfig,
                        decision = PhaseDecisionKind.NAZAD,
                        trigger = PhaseTrigger.IMMEDIATE_REGRESSION,
                        decidedBy = ChangeSource.SAFETY,
                    ),
                )
            }
            expectCheck("chk_phase_decision_decided") {
                dao.insertPhaseDecision(
                    fx.phaseDecision(injury, parents.ruleConfig, status = DecisionStatus.CONFIRMED),
                )
            }
            Unit
        }

    @Test
    fun `poslednja potvrdjena odluka daje kes faze, istorija ide hronoloski`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val t1 = now.plusSeconds(60)
            val t2 = now.plusSeconds(120)

            fun confirmed(
                from: String,
                to: String,
                at: Instant,
                date: String,
            ) = fx.phaseDecision(
                injury,
                parents.ruleConfig,
                from = from,
                to = to,
                status = DecisionStatus.CONFIRMED,
                decidedAt = at,
                decidedBy = ChangeSource.USER,
                effectiveFrom = LocalDate.parse(date),
            )
            dao.insertPhaseDecision(confirmed("L0", "L1", t1, "2026-11-17"))
            val last = dao.insertPhaseDecision(confirmed("L1", "L2", t2, "2026-12-01"))
            dao.insertPhaseDecision(
                fx.phaseDecision(injury, parents.ruleConfig, kind = PhaseKind.P, from = "P0", to = "P1"),
            )
            assertEquals(listOf("L1", "L2"), dao.confirmedPhaseDecisions(injury).map { it.toPhase })
            val latest = checkNotNull(dao.lastConfirmedPhaseDecision(injury, PhaseKind.L))
            assertEquals(last, latest.id)
            assertEquals("L2", latest.toPhase)
            assertNull(dao.lastConfirmedPhaseDecision(injury, PhaseKind.P))

            // Invarijanta: keš `current_l_phase` jednak `to_phase` poslednje potvrđene odluke (isti upis, jedna transakcija).
            val state = checkNotNull(dao.injuryState(injury))
            db.runInTransaction {
                runBlocking {
                    dao.updateInjuryState(
                        state.copy(
                            currentLPhase = InjuryCodecs.elbowPhase.decode(latest.toPhase),
                            lPhaseSince = latest.effectiveFrom,
                        ),
                    )
                }
            }
            assertEquals(latest.toPhase, checkNotNull(dao.injuryState(injury)).currentLPhase?.code)
        }

    @Test
    fun `brisanje epizode sa odlukama je zabranjeno (RESTRICT), pain_log i safety_event idu na NULL`() =
        runBlocking<Unit> {
            val withDecision = dao.insertInjuryState(fx.injuryState(region = BodyRegion.SHOULDER))
            dao.insertPhaseDecision(
                fx.phaseDecision(withDecision, parents.ruleConfig, from = "L0", to = "L1"),
            )
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM injury_state WHERE id = ?", arrayOf<Any>(withDecision))
            }
            val plain = dao.insertInjuryState(fx.injuryState())
            val pain = dao.insertPainLog(fx.painLog(injuryStateId = plain))
            val event = dao.insertSafetyEvent(fx.safetyEvent(injuryStateId = plain))
            sql.execSQL("DELETE FROM injury_state WHERE id = ?", arrayOf<Any>(plain))
            assertNull(checkNotNull(dao.painLog(pain)).injuryStateId)
            assertNull(checkNotNull(dao.safetyEvent(event)).injuryStateId)
        }

    // --- pain_log ---

    @Test
    fun `upis bola je idempotentan po prirodnom kljucu i cuva prvi unos`() =
        runBlocking<Unit> {
            val key = fx.painLog()

            suspend fun upsert(
                score: Int,
                at: Instant,
                note: String? = null,
            ) = dao.upsertPainLogByKey(
                referenceDate = key.referenceDate,
                moment = key.moment,
                region = key.region,
                side = key.side,
                location = key.location,
                score = score,
                rom = null,
                functionLoss = null,
                sessionId = null,
                readinessLogId = null,
                injuryStateId = null,
                exerciseCode = null,
                note = note,
                now = at,
            )
            upsert(score = 2, at = now)
            val first =
                checkNotNull(dao.painLogByKey(key.referenceDate, key.moment, key.region, key.side, key.location))
            assertEquals(2, first.score)
            assertEquals(now, first.loggedAt)

            val later = now.plusSeconds(3600)
            upsert(score = 5, at = later, note = "jače")
            upsert(score = 5, at = later, note = "jače")
            assertEquals(1L, count("pain_log"))
            val second =
                checkNotNull(dao.painLogByKey(key.referenceDate, key.moment, key.region, key.side, key.location))
            assertEquals(first.id, second.id)
            assertEquals(5, second.score)
            assertEquals("jače", second.note)
            assertEquals(now, second.loggedAt)
            assertEquals(later, second.updatedAt)

            // Druga lokacija, strana ili momenat su drugi redovi.
            dao.insertPainLog(fx.painLog(location = PainLocation.UNUTRA))
            dao.insertPainLog(fx.painLog(side = Side.LEVI))
            dao.insertPainLog(fx.painLog(moment = PainMoment.SUTRADAN))
            assertEquals(4L, count("pain_log"))
            // Običan insert istog ključa pada.
            expectAbort("pain_log") { dao.insertPainLog(fx.painLog()) }
        }

    @Test
    fun `provere bola, ocena, lokacija po regiji i datum`() =
        runBlocking<Unit> {
            expectCheck("chk_pain_log_score") { dao.insertPainLog(fx.painLog(score = 11)) }
            expectCheck("chk_pain_log_score") { dao.insertPainLog(fx.painLog(score = -1)) }
            expectCheck("chk_pain_log_location") {
                dao.insertPainLog(fx.painLog(location = PainLocation.OPSTE))
            }
            expectCheck("chk_pain_log_location") {
                dao.insertPainLog(fx.painLog(region = BodyRegion.SHOULDER, location = PainLocation.SPOLJA))
            }
            expectCheck("chk_pain_log_note") { dao.insertPainLog(fx.painLog().copy(note = "x".repeat(1001))) }
            val valid = dao.insertPainLog(fx.painLog(date = LocalDate.parse("2026-11-01")))
            expectSql(
                "chk_pain_log_reference_date",
                "UPDATE pain_log SET reference_date = '2026-02-30' WHERE id = $valid",
            )
            // Ostale regije imaju `opste`, ocena 0 i 10 prolaze.
            dao.insertPainLog(fx.painLog(region = BodyRegion.SHOULDER, location = PainLocation.OPSTE, score = 0))
            dao.insertPainLog(fx.painLog(score = 10))
        }

    @Test
    fun `bol po datumu, prozoru i epizodi`() =
        runBlocking<Unit> {
            val injury = dao.insertInjuryState(fx.injuryState())
            val d1 = LocalDate.parse("2026-11-10")
            val d2 = LocalDate.parse("2026-11-12")
            val d3 = LocalDate.parse("2026-11-20")
            dao.insertPainLog(fx.painLog(date = d2, moment = PainMoment.POSLE, injuryStateId = injury))
            dao.insertPainLog(fx.painLog(date = d1, moment = PainMoment.TOKOM, injuryStateId = injury))
            dao.insertPainLog(fx.painLog(date = d2, moment = PainMoment.TOKOM))
            dao.insertPainLog(fx.painLog(date = d3, region = BodyRegion.SHOULDER, location = PainLocation.OPSTE))
            assertEquals(2, dao.painLogsForDate(d2).size)
            assertEquals(3, dao.painLogsBetween(BodyRegion.ELBOW, d1, d2).size)
            assertEquals(listOf(d1, d2, d2), dao.painLogsBetween(BodyRegion.ELBOW, d1, d3).map { it.referenceDate })
            assertEquals(2, dao.painLogsForInjury(injury).size)
            assertTrue(dao.painLogsForSession(1).isEmpty())
        }

    // --- safety_event ---

    @Test
    fun `nereseni sigurnosni dogadjaji, najstariji prvi`() =
        runBlocking<Unit> {
            val a = dao.insertSafetyEvent(fx.safetyEvent(occurredAt = now.plusSeconds(10)))
            val b = dao.insertSafetyEvent(fx.safetyEvent(occurredAt = now))
            dao.insertSafetyEvent(fx.safetyEvent(resolvedAt = now.plusSeconds(60)))
            assertEquals(listOf(b, a), dao.unresolvedSafetyEvents().map { it.id })
            assertEquals(2, dao.unresolvedSafetyEventCount())
            val event = checkNotNull(dao.safetyEvent(a))
            dao.updateSafetyEvent(event.copy(acknowledgedAt = now.plusSeconds(20)))
            assertEquals(2, dao.unresolvedSafetyEventCount())
            dao.updateSafetyEvent(event.copy(resolvedAt = now.plusSeconds(30)))
            assertEquals(listOf(b), dao.unresolvedSafetyEvents().map { it.id })
        }

    @Test
    fun `sigurnosni dogadjaj proverava akciju, regiju i datum`() =
        runBlocking<Unit> {
            val ok = dao.insertSafetyEvent(fx.safetyEvent().copy(region = BodyRegion.ELBOW, side = Side.LEVI))
            expectSql("chk_safety_event_local_date", "UPDATE safety_event SET local_date = '2026-13-01' WHERE id = $ok")
            expectSql("chk_safety_event_enums", "UPDATE safety_event SET action = 'ignore' WHERE id = $ok")
            assertEquals(Side.LEVI, checkNotNull(dao.safetyEvent(ok)).side)
        }

    // --- recovery_phase ---

    @Test
    fun `guard preklapanja vraca 0 posle spajanja i vise od 0 za dve preklopljene faze`() =
        runBlocking<Unit> {
            val cycle = parents.cycle
            val rc = parents.ruleConfig
            assertEquals(0, dao.overlappingRecoveryPhasePairs(cycle))
            val planned = dao.insertRecoveryPhase(fx.recoveryPhase(cycle, rc, "2026-12-01", "2026-12-07"))
            val injury =
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-05", "2026-12-11", type = RecoveryPhaseType.INJURY_DELOAD),
                )
            assertEquals(1, dao.overlappingRecoveryPhasePairs(cycle))

            // Spajanje (DB 5.7): preživela dobija nove datume, druga je `merged` sa `merged_into_id`.
            val survivor = checkNotNull(dao.recoveryPhase(planned))
            dao.updateRecoveryPhase(
                survivor.copy(plannedEndDate = LocalDate.parse("2026-12-11"), version = survivor.version + 1),
            )
            val absorbed = checkNotNull(dao.recoveryPhase(injury))
            dao.updateRecoveryPhase(
                absorbed.copy(status = RecoveryStatus.MERGED, mergedIntoId = planned, version = absorbed.version + 1),
            )
            assertEquals(0, dao.overlappingRecoveryPhasePairs(cycle))
            assertEquals(listOf(planned), dao.effectiveRecoveryPhases(cycle).map { it.id })
            assertEquals(listOf(planned, injury), dao.recoveryPhasesForCycle(cycle).map { it.id })
            assertEquals(planned, checkNotNull(dao.recoveryPhase(injury)).mergedIntoId)
        }

    @Test
    fun `guard preklapanja ne broji susedne faze, predloge i druge cikluse`() =
        runBlocking<Unit> {
            val cycle = parents.cycle
            val rc = parents.ruleConfig
            dao.insertRecoveryPhase(fx.recoveryPhase(cycle, rc, "2026-12-01", "2026-12-07"))
            dao.insertRecoveryPhase(
                fx.recoveryPhase(cycle, rc, "2026-12-08", "2026-12-14", status = RecoveryStatus.ACTIVE),
            )
            // Predlog i odbačene faze se ne računaju čak ni kad se datumi poklapaju.
            dao.insertRecoveryPhase(
                fx.recoveryPhase(cycle, rc, "2026-12-01", "2026-12-14", status = RecoveryStatus.PROPOSED),
            )
            dao.insertRecoveryPhase(
                fx.recoveryPhase(cycle, rc, "2026-12-01", "2026-12-14", status = RecoveryStatus.REJECTED),
            )
            assertEquals(0, dao.overlappingRecoveryPhasePairs(cycle))
            // Preklapanje na jedan dan (deljen granični datum) jeste preklapanje.
            dao.insertRecoveryPhase(
                fx.recoveryPhase(cycle, rc, "2026-12-07", "2026-12-08", status = RecoveryStatus.ACTIVE),
            )
            assertEquals(2, dao.overlappingRecoveryPhasePairs(cycle))
            assertEquals(0, dao.overlappingRecoveryPhasePairs(cycle + 1000))
        }

    @Test
    fun `jedan otvoren predlog faze po ciklusu, merged traži merged_into_id`() =
        runBlocking<Unit> {
            val cycle = parents.cycle
            val rc = parents.ruleConfig
            val proposed =
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-01", "2026-12-07", status = RecoveryStatus.PROPOSED),
                )
            expectAbort("recovery_phase") {
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-10", "2026-12-14", status = RecoveryStatus.PROPOSED),
                )
            }
            assertEquals(proposed, dao.openRecoveryPhase(cycle)?.id)
            expectCheck("chk_recovery_phase_merged") {
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-20", "2026-12-21", status = RecoveryStatus.MERGED),
                )
            }
            expectCheck("chk_recovery_phase_merged") {
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-20", "2026-12-21", mergedIntoId = proposed),
                )
            }
            expectCheck("chk_recovery_phase_marker") {
                dao.insertRecoveryPhase(
                    fx.recoveryPhase(cycle, rc, "2026-12-20", "2026-12-21").copy(openMarker = 1),
                )
            }
            expectCheck("chk_recovery_phase_dates") {
                dao.insertRecoveryPhase(fx.recoveryPhase(cycle, rc, "2026-12-21", "2026-12-20"))
            }
            expectSql(
                "chk_recovery_phase_dates",
                "UPDATE recovery_phase SET planned_end_date = '2026-02-30' WHERE id = $proposed",
            )
            val self = checkNotNull(dao.recoveryPhase(proposed))
            expectCheck("chk_recovery_phase_merged") {
                dao.updateRecoveryPhase(
                    self.copy(status = RecoveryStatus.MERGED, mergedIntoId = proposed, openMarker = null),
                )
            }
            Unit
        }

    @Test
    fun `preživela faza se ne brise dok pokazuje spojena (RESTRICT)`() =
        runBlocking<Unit> {
            val rc = parents.ruleConfig
            val survivor = dao.insertRecoveryPhase(fx.recoveryPhase(parents.cycle, rc, "2026-12-01", "2026-12-07"))
            dao.insertRecoveryPhase(
                fx.recoveryPhase(
                    parents.cycle,
                    rc,
                    "2026-12-03",
                    "2026-12-05",
                    status = RecoveryStatus.MERGED,
                    mergedIntoId = survivor,
                ),
            )
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM recovery_phase WHERE id = ?", arrayOf<Any>(survivor))
            }
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM cycle WHERE id = ?", arrayOf<Any>(parents.cycle))
            }
        }

    // --- specialization_target ---

    @Test
    fun `promena prioriteta je nov red, stari se deaktivira a istorija ostaje`() =
        runBlocking<Unit> {
            val first = dao.insertSpecializationTarget(fx.specializationTarget(priority = SpecPriority.DEVELOP))
            dao.insertSpecializationTarget(fx.specializationTarget(group = MuscleGroup.DELT_SIDE))
            expectAbort("specialization_target") {
                dao.insertSpecializationTarget(fx.specializationTarget(priority = SpecPriority.HIGH))
            }
            assertEquals(
                listOf(MuscleGroup.CHEST_UPPER, MuscleGroup.DELT_SIDE),
                dao.activeSpecializationTargets().map { it.muscleGroup },
            )

            val later = now.plusSeconds(86_400)
            db.runInTransaction {
                runBlocking {
                    assertEquals(1, dao.deactivateSpecializationTarget(first, later))
                    dao.insertSpecializationTarget(
                        fx.specializationTarget(priority = SpecPriority.HIGH).copy(activatedAt = later),
                    )
                }
            }
            val active = dao.activeSpecializationTargets().single { it.muscleGroup == MuscleGroup.CHEST_UPPER }
            assertEquals(SpecPriority.HIGH, active.priority)
            val history = dao.specializationHistory(MuscleGroup.CHEST_UPPER)
            assertEquals(listOf(SpecPriority.HIGH, SpecPriority.DEVELOP), history.map { it.priority })
            val old = checkNotNull(dao.specializationTarget(first))
            assertNull(old.activeMarker)
            assertEquals(later, old.deactivatedAt)
            assertEquals(2, old.version)
            // Drugo deaktiviranje istog reda ne menja ništa.
            assertEquals(0, dao.deactivateSpecializationTarget(first, later))
        }

    @Test
    fun `marker specijalizacije prati deaktivaciju`() =
        runBlocking<Unit> {
            expectCheck("chk_specialization_target_marker") {
                dao.insertSpecializationTarget(fx.specializationTarget().copy(deactivatedAt = now))
            }
            expectCheck("chk_specialization_target_marker") {
                dao.insertSpecializationTarget(fx.specializationTarget().copy(activeMarker = null))
            }
            dao.insertSpecializationTarget(fx.specializationTarget().copy(deactivatedAt = now, activeMarker = null))
            dao.insertSpecializationTarget(fx.specializationTarget())
            assertEquals(1, dao.activeSpecializationTargets().size)
        }

    // --- accessory_progress ---

    @Test
    fun `jedan otvoren predlog po vezbi i varijanti, potvrda oslobadja mesto`() =
        runBlocking<Unit> {
            val rc = parents.ruleConfig
            val first = dao.insertAccessoryProgress(fx.accessory(rc))
            expectAbort("accessory_progress") { dao.insertAccessoryProgress(fx.accessory(rc)) }
            dao.insertAccessoryProgress(fx.accessory(rc, variant = "tezi"))
            dao.insertAccessoryProgress(fx.accessory(rc, exercise = "odrucenje_bucicama"))
            assertEquals(3, dao.openAccessoryProposals().size)
            assertEquals(first, dao.openAccessoryProposal("decline_sklek", "std")?.id)

            dao.updateAccessoryProgress(
                checkNotNull(dao.accessoryProgress(first)).copy(
                    status = DecisionStatus.CONFIRMED,
                    openMarker = null,
                    decidedAt = now,
                ),
            )
            assertNull(dao.openAccessoryProposal("decline_sklek", "std"))
            val next = dao.insertAccessoryProgress(fx.accessory(rc, sets = 4, previousRevisionId = first))
            assertEquals(next, dao.openAccessoryProposal("decline_sklek", "std")?.id)
            assertEquals(3, dao.openAccessoryProposals().size)
            assertEquals(listOf(next, first), dao.accessoryHistory("decline_sklek", "std").map { it.id })
            // Prethodna revizija se ne briše dok je neka revizija pokazuje (RESTRICT).
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("DELETE FROM accessory_progress WHERE id = ?", arrayOf<Any>(first))
            }
        }

    @Test
    fun `vazeca preskripcija je poslednja potvrdjena do datuma`() =
        runBlocking<Unit> {
            val rc = parents.ruleConfig
            val d1 = LocalDate.parse("2026-11-01")
            val d2 = LocalDate.parse("2026-11-15")

            fun confirmed(
                at: LocalDate,
                sets: Int,
            ) = fx.accessory(rc, status = DecisionStatus.CONFIRMED, effectiveFrom = at, sets = sets).copy(
                openMarker = null,
                decidedAt = now,
            )
            dao.insertAccessoryProgress(confirmed(d1, 3))
            dao.insertAccessoryProgress(confirmed(d2, 4))
            dao.insertAccessoryProgress(confirmed(d2, 2).copy(exerciseCode = "odrucenje_bucicama"))
            dao.insertAccessoryProgress(fx.accessory(rc, exercise = "tricep_ekstenzija", sets = 5))
            assertEquals(3, dao.currentAccessory("decline_sklek", "std", LocalDate.parse("2026-11-10"))?.sets)
            assertEquals(4, dao.currentAccessory("decline_sklek", "std", d2)?.sets)
            assertNull(dao.currentAccessory("decline_sklek", "std", LocalDate.parse("2026-10-01")))
            val all = dao.currentAccessories(LocalDate.parse("2026-11-20"))
            assertEquals(
                listOf("decline_sklek" to 4, "odrucenje_bucicama" to 2),
                all.map { it.exerciseCode to it.sets },
            )
        }

    @Test
    fun `provere preskripcije, serije, opseg, RIR i izlaganja`() =
        runBlocking<Unit> {
            val rc = parents.ruleConfig
            expectCheck("chk_accessory_progress_sets") { dao.insertAccessoryProgress(fx.accessory(rc, sets = 11)) }
            expectCheck("chk_accessory_progress_sets") { dao.insertAccessoryProgress(fx.accessory(rc, sets = -1)) }
            expectCheck(
                "chk_accessory_progress_reps",
            ) { dao.insertAccessoryProgress(fx.accessory(rc).copy(repMin = 0)) }
            expectCheck("chk_accessory_progress_reps") {
                dao.insertAccessoryProgress(fx.accessory(rc).copy(repMin = 13, repMax = 12))
            }
            expectCheck(
                "chk_accessory_progress_reps",
            ) { dao.insertAccessoryProgress(fx.accessory(rc).copy(repMax = 51)) }
            expectCheck(
                "chk_accessory_progress_rir",
            ) { dao.insertAccessoryProgress(fx.accessory(rc).copy(targetRirMax = 6)) }
            expectCheck(
                "chk_accessory_progress_rir",
            ) { dao.insertAccessoryProgress(fx.accessory(rc).copy(targetRirMin = -1)) }
            expectCheck("chk_accessory_progress_exposures") {
                dao.insertAccessoryProgress(fx.accessory(rc).copy(exposuresPerWeek = 4))
            }
            expectCheck("chk_accessory_progress_marker") {
                dao.insertAccessoryProgress(fx.accessory(rc).copy(openMarker = null))
            }
            // Granice prolaze: 0 serija (privremeno izostavljeno), opseg 1..50, RIR 0..5, 0 izlaganja.
            dao.insertAccessoryProgress(
                fx
                    .accessory(
                        rc,
                        sets = 0,
                    ).copy(repMin = 1, repMax = 50, targetRirMin = 0, targetRirMax = 5, exposuresPerWeek = 0),
            )
        }

    @Test
    fun `enum kolone odbacuju nepoznat kod u bazi`() {
        val injury = runBlocking { dao.insertInjuryState(fx.injuryState()) }
        val unknown =
            assertThrows(SQLiteConstraintException::class.java) {
                sql.execSQL("UPDATE injury_state SET status = 'nepoznato' WHERE id = ?", arrayOf<Any>(injury))
            }
        assertTrue(unknown.message.orEmpty().contains("chk_injury_state_status"))
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("UPDATE injury_state SET current_l_phase = 'P1' WHERE id = ?", arrayOf<Any>(injury))
        }
        assertFalse(InjuryConstraints.all.isEmpty())
        assertNotNull(runBlocking { dao.injuryState(injury) })
    }

    // --- pomoćne ---

    private data class Column(
        val notNull: Boolean,
        val default: String?,
    )

    private fun columns(table: String): Map<String, Column> =
        sql.query("PRAGMA table_info($table)").use { cursor ->
            buildMap {
                while (cursor.moveToNext()) {
                    put(
                        cursor.getString(cursor.getColumnIndexOrThrow("name")),
                        Column(
                            notNull = cursor.getInt(cursor.getColumnIndexOrThrow("notnull")) == 1,
                            default = cursor.getString(cursor.getColumnIndexOrThrow("dflt_value")),
                        ),
                    )
                }
            }
        }

    /** (`unique`|`index`, kolone) po indeksu tabele. */
    private fun indexColumns(table: String): List<Pair<String, List<String>>> =
        sql.query("PRAGMA index_list($table)").use { list ->
            buildList {
                while (list.moveToNext()) {
                    val name = list.getString(list.getColumnIndexOrThrow("name"))
                    val unique = list.getInt(list.getColumnIndexOrThrow("unique")) == 1
                    val cols =
                        sql.query("PRAGMA index_info($name)").use { info ->
                            buildList {
                                while (info.moveToNext()) add(info.getString(info.getColumnIndexOrThrow("name")))
                            }
                        }
                    add((if (unique) "unique" else "index") to cols)
                }
            }
        }

    private fun count(table: String): Long =
        sql.query("SELECT COUNT(*) FROM $table").use {
            it.moveToFirst()
            it.getLong(0)
        }

    /** Pad na unique indeksu (marker/ključ), bez imena provere. */
    private fun expectAbort(
        table: String,
        block: suspend () -> Unit,
    ) {
        val e = assertThrows(SQLiteConstraintException::class.java) { runBlocking { block() } }
        assertTrue("$table: ${e.message}", e.message.orEmpty().contains("UNIQUE", ignoreCase = true))
    }

    /** Sirova izmena koja mora da padne na `chk_*` triggeru (datumi koji ne postoje ne mogu kroz `LocalDate`). */
    private fun expectSql(
        name: String,
        statement: String,
    ) {
        val e = assertThrows(SQLiteConstraintException::class.java) { sql.execSQL(statement) }
        assertTrue("očekivano $name, a poruka: ${e.message}", e.message.orEmpty().contains(name))
    }

    /** Pad na `chk_*` triggeru, poruka je ime provere. */
    private fun expectCheck(
        name: String,
        block: suspend () -> Unit,
    ) {
        val e = assertThrows(SQLiteConstraintException::class.java) { runBlocking { block() } }
        assertTrue("očekivano $name, a poruka: ${e.message}", e.message.orEmpty().contains(name))
    }

    private companion object {
        private fun cols(vararg spec: String): Map<String, Boolean> =
            spec.associate { it.removeSuffix("?") to !it.endsWith("?") }

        val EXPECTED_COLUMNS: Map<String, Map<String, Boolean>> =
            mapOf(
                "injury_state" to
                    cols(
                        "id",
                        "region",
                        "status",
                        "activation_source",
                        "previous_injury_state_id?",
                        "safety_event_id?",
                        "activated_on",
                        "activated_at",
                        "resolved_on?",
                        "resolved_at?",
                        "current_l_phase?",
                        "current_p_phase?",
                        "l_phase_since?",
                        "p_phase_since?",
                        "active_marker?",
                        "note?",
                        "created_at",
                        "updated_at",
                        "version",
                    ),
                "phase_decision" to
                    cols(
                        "id",
                        "injury_state_id",
                        "phase_kind",
                        "from_phase?",
                        "to_phase",
                        "decision",
                        "trigger",
                        "status",
                        "evidence_json",
                        "explanation?",
                        "effective_from?",
                        "plan_version_id?",
                        "engine_version",
                        "rule_config_id",
                        "based_on_version",
                        "open_marker?",
                        "proposed_at",
                        "decided_at?",
                        "decided_by?",
                        "version",
                    ),
                "pain_log" to
                    cols(
                        "id",
                        "reference_date",
                        "moment",
                        "region",
                        "side",
                        "location",
                        "score",
                        "rom?",
                        "function_loss?",
                        "session_id?",
                        "readiness_log_id?",
                        "injury_state_id?",
                        "exercise_code?",
                        "note?",
                        "logged_at",
                        "updated_at",
                    ),
                "safety_event" to
                    cols(
                        "id",
                        "occurred_at",
                        "local_date",
                        "session_id?",
                        "symptoms_json",
                        "region?",
                        "side?",
                        "action",
                        "advice_code",
                        "injury_state_id?",
                        "acknowledged_at?",
                        "resolved_at?",
                        "note?",
                    ),
                "recovery_phase" to
                    cols(
                        "id",
                        "cycle_id",
                        "type",
                        "status",
                        "planned_start_date",
                        "planned_end_date",
                        "actual_start_date?",
                        "actual_end_date?",
                        "paused_template_week?",
                        "resume_template_week?",
                        "merged_into_id?",
                        "constraints_json",
                        "reasons_json",
                        "readiness_outcome?",
                        "plan_version_id?",
                        "engine_version",
                        "rule_config_id",
                        "based_on_version",
                        "open_marker?",
                        "proposed_at",
                        "decided_at?",
                        "decided_by?",
                        "version",
                    ),
                "specialization_target" to
                    cols(
                        "id",
                        "muscle_group",
                        "priority",
                        "source",
                        "active_marker?",
                        "activated_at",
                        "deactivated_at?",
                        "note?",
                        "version",
                    ),
                "accessory_progress" to
                    cols(
                        "id",
                        "exercise_code",
                        "variant_code",
                        "status",
                        "state",
                        "load_g?",
                        "support_height_cm?",
                        "band_label?",
                        "unilateral",
                        "sets",
                        "rep_min",
                        "rep_max",
                        "target_rir_min",
                        "target_rir_max",
                        "rest_sec?",
                        "tempo?",
                        "exposures_per_week",
                        "reason_code",
                        "source",
                        "source_session_id?",
                        "previous_revision_id?",
                        "effective_from",
                        "explanation?",
                        "engine_version",
                        "rule_config_id",
                        "open_marker?",
                        "proposed_at",
                        "decided_at?",
                        "version",
                    ),
            )
    }
}
