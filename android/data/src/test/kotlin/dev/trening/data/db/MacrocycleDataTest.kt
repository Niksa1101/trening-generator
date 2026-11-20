package dev.trening.data.db

import android.database.sqlite.SQLiteConstraintException
import androidx.sqlite.db.SupportSQLiteDatabase
import dev.trening.data.db.MacrocycleFixtures.NOW
import dev.trening.data.db.MacrocycleFixtures.START
import dev.trening.data.db.constraint.MacrocycleConstraints
import dev.trening.data.db.entity.EntityMarkers
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestResultStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** DB 3.2-3.4: kolone, markeri, `imm_*`, DAO upiti i optimistična konkurentnost. */
@RunWith(RobolectricTestRunner::class)
class MacrocycleDataTest {
    private lateinit var db: TreningDatabase
    private lateinit var sql: SupportSQLiteDatabase

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        sql = db.openHelper.writableDatabase
    }

    @After
    fun tearDown() {
        db.close()
    }

    private val macrocycles get() = db.macrocycleDao()
    private val cycles get() = db.cycleDao()
    private val tests get() = db.testDao()

    private fun ruleConfig(): Long = runBlocking { db.profileDao().insertRuleConfig(MacrocycleFixtures.ruleConfig()) }

    private data class Ids(
        val ruleConfig: Long,
        val macrocycle: Long,
        val revision: Long,
    )

    private fun macrocycleWithRevision(): Ids =
        runBlocking {
            val rule = ruleConfig()
            val macro = macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle())
            val revision = macrocycles.insertMacrocycleRevision(MacrocycleFixtures.revision(macro, rule))
            Ids(rule, macro, revision)
        }

    private fun expectAbort(
        name: String,
        block: suspend () -> Unit,
    ) {
        val error = assertThrows(name, SQLiteConstraintException::class.java) { runBlocking { block() } }
        assertTrue("očekivano '$name', stiglo: ${error.message}", error.message.orEmpty().contains(name))
    }

    private fun tableColumns(table: String): Set<String> =
        sql.query("PRAGMA table_info($table)").use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

    // Kolone i provere

    @Test
    fun `svaka kolona iz DB 3_2 do 3_4 postoji`() {
        val expected =
            mapOf(
                "macrocycle" to
                    "id status horizon_weeks start_date target_end_date planned_end_date actual_end_date " +
                    "current_revision_id previous_macrocycle_id active_marker created_at activated_at " +
                    "completed_at version",
                "macrocycle_revision" to
                    "id macrocycle_id revision_no status reason_code source priority_max_pct " +
                    "priority_izdrzljivost_pct priority_izgled_pct horizon_weeks planned_end_date " +
                    "planned_cycles_json deficit_json explanation engine_version rule_config_id inputs_json " +
                    "inputs_hash based_on_version open_marker proposed_at decided_at version",
                "cycle" to
                    "id macrocycle_id macrocycle_revision_id sequence_no plan_marker goal template_id " +
                    "template_version status development_weeks template_week_cursor planned_start_date " +
                    "planned_end_date start_date end_date schedule_snapshot_json initial_battery_id " +
                    "retest_battery_id current_plan_version_id previous_cycle_id engine_version " +
                    "evaluation_json evaluated_at active_marker created_at activated_at completed_at version",
                "test_battery" to
                    "id cycle_id kind status start_date end_date readiness_outcome readiness_evaluated_at " +
                    "required_codes_json locked_at created_at version",
                "test_observation" to
                    "id battery_id session_id plan_block_id test_code protocol_code protocol_version " +
                    "exercise_code method result_status observed_reps observed_level reported_rir " +
                    "estimated_max band_label support_height_cm tempo body_mass_g conditions_hash " +
                    "reference_observation_id comparability deferred_reason_code note observed_at " +
                    "created_at updated_at",
                "training_max_revision" to
                    "id base_code value status reason source source_observation_id derived_from_code " +
                    "factor_bp conservative_factor_bp band_label previous_revision_id cycle_id " +
                    "effective_from explanation engine_version rule_config_id open_marker proposed_at " +
                    "decided_at version",
            )
        for ((table, columns) in expected) {
            assertEquals(table, columns.split(" ").toSet(), tableColumns(table))
        }
    }

    @Test
    fun `provere makrociklusa abortiraju nevazece vrednosti`() {
        runBlocking {
            expectAbort("chk_macrocycle_horizon_weeks") {
                macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle(horizonWeeks = 20))
            }
            // Marker mora odgovarati statusu: completed sa markerom 1 i draft bez markera padaju.
            expectAbort("chk_macrocycle_marker") {
                macrocycles.insertMacrocycle(
                    MacrocycleFixtures.macrocycle(MacrocycleStatus.COMPLETED).copy(activeMarker = 1),
                )
            }
            expectAbort("chk_macrocycle_marker") {
                macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle().copy(activeMarker = null))
            }
            expectAbort("_marker") {
                macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle().copy(activeMarker = 2))
            }
            sql.execSQL(
                "INSERT INTO macrocycle (status, horizon_weeks, start_date, target_end_date, active_marker, created_at) VALUES ('draft', 12, '2026-11-16', '2027-02-08', 1, 0)",
            )
            expectAbort("chk_macrocycle_start_date") {
                sql.execSQL("UPDATE macrocycle SET start_date = '2026-02-31'")
            }
        }
    }

    @Test
    fun `provere revizije makrociklusa abortiraju nevazece vrednosti`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            val base = MacrocycleFixtures.revision(ids.macrocycle, ids.ruleConfig, revisionNo = 2)
            expectAbort("chk_macrocycle_revision_priorities") {
                macrocycles.insertMacrocycleRevision(base.copy(priorityIzgledPct = 25))
            }
            expectAbort("chk_macrocycle_revision_explanation") {
                macrocycles.insertMacrocycleRevision(base.copy(explanation = "x".repeat(601)))
            }
            expectAbort(
                "chk_macrocycle_revision_revision_no",
            ) { macrocycles.insertMacrocycleRevision(base.copy(revisionNo = 0)) }
            // (macrocycle_id, revision_no) je jedinstven.
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { macrocycles.insertMacrocycleRevision(base.copy(revisionNo = 1)) }
            }
            // Jedan otvoren predlog po makrociklusu (open_marker).
            assertThrows(SQLiteConstraintException::class.java) {
                runBlocking { macrocycles.insertMacrocycleRevision(base) }
            }
            expectAbort("chk_macrocycle_revision_marker") {
                macrocycles.insertMacrocycleRevision(base.copy(status = DecisionStatus.CONFIRMED))
            }
            macrocycles.insertMacrocycleRevision(
                MacrocycleFixtures.revision(
                    ids.macrocycle,
                    ids.ruleConfig,
                    revisionNo = 2,
                    status = DecisionStatus.REJECTED,
                ),
            )
        }
    }

    @Test
    fun `potvrdjena revizija makrociklusa je nepromenljiva`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            val revision = checkNotNull(macrocycles.macrocycleRevision(ids.revision))
            assertEquals(
                1,
                macrocycles.decideRevision(revision.id, revision.version, DecisionStatus.CONFIRMED, null, NOW),
            )
            val confirmed = checkNotNull(macrocycles.macrocycleRevision(ids.revision))
            assertEquals(DecisionStatus.CONFIRMED, confirmed.status)
            assertNull(confirmed.openMarker)
            assertEquals(NOW, confirmed.decidedAt)
            expectAbort("imm_macrocycle_revision_confirmed") {
                macrocycles.decideRevision(revision.id, confirmed.version, DecisionStatus.OBSOLETE, null, NOW)
            }
        }
    }

    @Test
    fun `drugi aktivan ciklus ne prolazi a marker prati status`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            val first =
                cycles.insertCycle(
                    MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1, CycleStatus.TRAINING),
                )
            expectAbort("UNIQUE") {
                cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 2, CycleStatus.TESTING))
            }
            // Ciklus bez markera (proposed) smeju da postoje neograničeno.
            cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 2))
            cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 3))
            // Marker mora odgovarati statusu.
            expectAbort("chk_cycle_marker") {
                cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 4).copy(activeMarker = 1))
            }
            expectAbort("chk_cycle_marker") {
                cycles.insertCycle(
                    MacrocycleFixtures
                        .cycle(
                            ids.macrocycle,
                            ids.revision,
                            4,
                            CycleStatus.BRIDGE,
                        ).copy(activeMarker = null),
                )
            }
            // Prelaz u drugi aktivan status prolazi tek kad prvi završi.
            val second = checkNotNull(cycles.plannedCyclesOf(ids.macrocycle).first { it.sequenceNo == 2 })
            expectAbort("UNIQUE") {
                cycles.updateCycleState(
                    second.id,
                    second.version,
                    CycleStatus.TESTING,
                    EntityMarkers.ONE,
                    EntityMarkers.ONE,
                )
            }
            val running = checkNotNull(cycles.cycle(first))
            assertEquals(
                1,
                cycles.updateCycleState(
                    running.id,
                    running.version,
                    CycleStatus.COMPLETED,
                    null,
                    EntityMarkers.ONE,
                    completedAt = NOW,
                ),
            )
            assertEquals(
                1,
                cycles.updateCycleState(
                    second.id,
                    second.version,
                    CycleStatus.TESTING,
                    EntityMarkers.ONE,
                    EntityMarkers.ONE,
                ),
            )
            assertEquals(second.id, cycles.activeCycle()?.id)
        }
    }

    @Test
    fun `plan_marker dozvoljava jedan neodbacen ciklus po rednom broju i NULL samo za discarded`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1))
            expectAbort("UNIQUE") { cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1)) }
            // Odbačen ciklus istog rednog broja je dozvoljen (plan_marker NULL), i to više puta.
            cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1, CycleStatus.DISCARDED))
            cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1, CycleStatus.DISCARDED))
            expectAbort("chk_cycle_plan_marker_status") {
                cycles.insertCycle(
                    MacrocycleFixtures
                        .cycle(
                            ids.macrocycle,
                            ids.revision,
                            2,
                            CycleStatus.DISCARDED,
                        ).copy(planMarker = 1),
                )
            }
            expectAbort("chk_cycle_plan_marker_status") {
                cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 2).copy(planMarker = null))
            }
            assertEquals(1, cycles.plannedCyclesOf(ids.macrocycle).size)
            assertEquals(3, cycles.cyclesOf(ids.macrocycle).size)
        }
    }

    @Test
    fun `provere ciklusa abortiraju nevazece vrednosti`() {
        val ids = macrocycleWithRevision()
        val base = MacrocycleFixtures.cycle(ids.macrocycle, ids.revision)
        runBlocking {
            expectAbort("chk_cycle_sequence_no") { cycles.insertCycle(base.copy(sequenceNo = 0)) }
            expectAbort("chk_cycle_development_weeks") { cycles.insertCycle(base.copy(developmentWeeks = 13)) }
            expectAbort("chk_cycle_template_version") { cycles.insertCycle(base.copy(templateVersion = "Letnji1")) }
            expectAbort("chk_cycle_end_after_start") {
                cycles.insertCycle(base.copy(startDate = START, endDate = START.minusDays(1)))
            }
            // Nepostojeći datum (31. februar) ne može da se napravi kroz LocalDate, pa ide direktno SQL-om.
            val id = cycles.insertCycle(base)
            expectAbort("chk_cycle_planned_start_date") {
                sql.execSQL("UPDATE cycle SET planned_start_date = '2026-02-31' WHERE id = $id")
            }
        }
    }

    @Test
    fun `makrociklus je obavezan za ciklus i ne brise se dok ima cikluse`() {
        val ids = macrocycleWithRevision()
        runBlocking { cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision)) }
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("DELETE FROM macrocycle WHERE id = ?", arrayOf<Any>(ids.macrocycle))
        }
        assertThrows(SQLiteConstraintException::class.java) {
            sql.execSQL("INSERT INTO cycle (macrocycle_id) VALUES (NULL)")
        }
    }

    // Baterije i posmatranja

    private data class Battery(
        val ids: Ids,
        val cycle: Long,
        val battery: Long,
    )

    private fun batteryWithCycle(kind: TestBatteryKind = TestBatteryKind.INITIAL): Battery {
        val ids = macrocycleWithRevision()
        return runBlocking {
            val cycle =
                cycles.insertCycle(
                    MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1, CycleStatus.TESTING),
                )
            Battery(ids, cycle, tests.insertTestBattery(MacrocycleFixtures.battery(cycle, kind)))
        }
    }

    @Test
    fun `baterija sa posmatranjima i provere posmatranja`() {
        val b = batteryWithCycle()
        runBlocking {
            tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.Z))
            tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.AZ, reps = 12, rir = 1))
            val loaded = checkNotNull(tests.batteryWithObservations(b.battery))
            assertEquals(TestBatteryKind.INITIAL, loaded.battery.kind)
            assertEquals(setOf(TestCode.Z, TestCode.AZ), loaded.observations.map { it.testCode }.toSet())
            assertEquals(b.battery, tests.observationsOf(b.battery).first().batteryId)

            // (battery_id, test_code) je jedinstven.
            expectAbort("UNIQUE") { tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.Z)) }
            val base = MacrocycleFixtures.observation(b.battery, TestCode.N)
            expectAbort("chk_test_observation_observed_reps") {
                tests.insertTestObservation(base.copy(observedReps = 501, estimatedMax = null))
            }
            expectAbort("chk_test_observation_observed_level") {
                tests.insertTestObservation(
                    base.copy(observedReps = null, observedLevel = 101, estimatedMax = null, reportedRir = null),
                )
            }
            expectAbort(
                "chk_test_observation_reported_rir",
            ) { tests.insertTestObservation(base.copy(reportedRir = 6, estimatedMax = null)) }
            expectAbort(
                "chk_test_observation_estimated_max",
            ) { tests.insertTestObservation(base.copy(estimatedMax = 10)) }
            // observed: tačno jedno od reps / level
            expectAbort("chk_test_observation_result") {
                tests.insertTestObservation(base.copy(observedLevel = 5, estimatedMax = null))
            }
            expectAbort("chk_test_observation_result") {
                tests.insertTestObservation(base.copy(observedReps = null, estimatedMax = null, reportedRir = null))
            }
            // ne-observed: oba NULL
            expectAbort("chk_test_observation_result") {
                tests.insertTestObservation(base.copy(resultStatus = TestResultStatus.DEFERRED))
            }
            tests.insertTestObservation(
                base.copy(
                    resultStatus = TestResultStatus.DEFERRED,
                    observedReps = null,
                    reportedRir = null,
                    estimatedMax = null,
                    deferredReasonCode = dev.trening.engine.model.ReasonCode.RETEST_DEFERRED,
                ),
            )
            expectAbort("chk_test_observation_note") {
                tests.insertTestObservation(base.copy(testCode = TestCode.Ns, note = "x".repeat(1001)))
            }
        }
    }

    @Test
    fun `locked_at prati status baterije`() {
        val b = batteryWithCycle()
        runBlocking {
            expectAbort("chk_test_battery_locked_at") {
                tests.insertTestBattery(
                    MacrocycleFixtures.battery(b.cycle, TestBatteryKind.RETEST).copy(lockedAt = NOW),
                )
            }
            expectAbort("chk_test_battery_locked_at") {
                tests.insertTestBattery(
                    MacrocycleFixtures
                        .battery(
                            b.cycle,
                            TestBatteryKind.RETEST,
                            TestBatteryStatus.LOCKED,
                        ).copy(lockedAt = null),
                )
            }
            val battery = checkNotNull(tests.battery(b.battery))
            expectAbort("chk_test_battery_locked_at") {
                tests.updateBatteryState(battery.id, battery.version, TestBatteryStatus.LOCKED, null)
            }
            assertEquals(1, tests.updateBatteryState(battery.id, battery.version, TestBatteryStatus.LOCKED, NOW))
            val locked = checkNotNull(tests.battery(b.battery))
            assertEquals(TestBatteryStatus.LOCKED, locked.status)
            assertEquals(NOW, locked.lockedAt)
            assertEquals(battery.version + 1, locked.version)
            // Zastareo version: 0 izmenjenih redova (stale).
            assertEquals(0, tests.updateBatteryState(battery.id, battery.version, TestBatteryStatus.CANCELLED))
        }
    }

    @Test
    fun `izmena posmatranja posle zakljucavanja baterije abortira`() {
        val b = batteryWithCycle()
        runBlocking {
            val id = tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.Z))
            val observation = checkNotNull(tests.observation(id))
            // Dok baterija nije zaključana, izmena i brisanje prolaze.
            assertEquals(1, tests.updateTestObservation(observation.copy(observedReps = 21, estimatedMax = 23)))
            val other = tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.AZ))
            assertEquals(1, tests.deleteTestObservation(other))

            val battery = checkNotNull(tests.battery(b.battery))
            assertEquals(1, tests.updateBatteryState(battery.id, battery.version, TestBatteryStatus.LOCKED, NOW))

            expectAbort("imm_test_observation_locked") {
                tests.updateTestObservation(observation.copy(observedReps = 25, estimatedMax = 27))
            }
            expectAbort("imm_test_observation_locked") { tests.deleteTestObservation(id) }
            expectAbort("imm_test_observation_locked_new") {
                tests.insertTestObservation(MacrocycleFixtures.observation(b.battery, TestCode.N))
            }
            assertEquals(21, checkNotNull(tests.observation(id)).observedReps)
        }
    }

    @Test
    fun `retest baterija ciklusa N je pocetna baterija ciklusa N plus 1 (DB 5_6)`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            val first =
                cycles.insertCycle(
                    MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 1, CycleStatus.RETESTING),
                )
            val second = cycles.insertCycle(MacrocycleFixtures.cycle(ids.macrocycle, ids.revision, 2))
            val retest = tests.insertTestBattery(MacrocycleFixtures.battery(first, TestBatteryKind.RETEST))
            tests.insertTestObservation(MacrocycleFixtures.observation(retest, TestCode.Z, reps = 30, rir = 1))
            tests.insertTestObservation(MacrocycleFixtures.observation(retest, TestCode.AZ, reps = 14, rir = 2))
            // Ciklus 1 ima i svoju početnu bateriju; ona ne sme da procuri u upit sledećeg ciklusa.
            val initial = tests.insertTestBattery(MacrocycleFixtures.battery(first, TestBatteryKind.INITIAL))
            tests.insertTestObservation(MacrocycleFixtures.observation(initial, TestCode.Z, reps = 20, rir = 2))

            val cycle2 = checkNotNull(cycles.cycle(second))
            assertTrue(cycles.initialObservations(second).isEmpty())
            assertEquals(1, cycles.setInitialBattery(cycle2.id, cycle2.version, retest))
            val observations = cycles.initialObservations(second)
            assertEquals(setOf(TestCode.Z, TestCode.AZ), observations.map { it.testCode }.toSet())
            assertEquals(setOf(retest), observations.map { it.batteryId }.toSet())
            assertEquals(30, observations.first { it.testCode == TestCode.Z }.observedReps)
            // Bez kopije: ista posmatranja kao u bateriji ciklusa 1.
            assertEquals(tests.observationsOf(retest).map { it.id }.toSet(), observations.map { it.id }.toSet())
            // Dva retest-a istog ciklusa se razlikuju po vrsti baterije.
            assertEquals(retest, tests.latestBattery(first, TestBatteryKind.RETEST)?.id)
            assertEquals(initial, tests.latestBattery(first, TestBatteryKind.INITIAL)?.id)
            assertNull(tests.latestBattery(second, TestBatteryKind.RETEST))
            assertEquals(second, cycles.nextPlannedCycle(ids.macrocycle, 1)?.id)
        }
    }

    // Training max

    @Test
    fun `training max jedan otvoren predlog po bazi i potvrdjen red je nepromenljiv`() {
        val rule = ruleConfig()
        runBlocking {
            val z = tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.Z))
            tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.AZ, 12))
            expectAbort(
                "UNIQUE",
            ) { tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.Z, 22)) }
            expectAbort("chk_training_max_revision_marker") {
                tests.insertTrainingMaxRevision(
                    MacrocycleFixtures
                        .trainingMax(
                            rule,
                            TestCode.N,
                            status = DecisionStatus.CONFIRMED,
                        ).copy(openMarker = 1),
                )
            }
            expectAbort("chk_training_max_revision_value") {
                tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.S, 501))
            }
            expectAbort("chk_training_max_revision_factor_bp") {
                tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.S).copy(factorBp = 10001))
            }
            assertEquals(listOf(TestCode.AZ, TestCode.Z), tests.openTrainingMaxProposals().map { it.baseCode })
            assertEquals(z, tests.openTrainingMaxProposal(TestCode.Z)?.id)

            val proposal = checkNotNull(tests.trainingMaxRevision(z))
            assertEquals(1, tests.decideTrainingMax(proposal.id, proposal.version, DecisionStatus.CONFIRMED, null, NOW))
            assertEquals(listOf(TestCode.AZ), tests.openTrainingMaxProposals().map { it.baseCode })
            expectAbort("imm_training_max_revision_confirmed") {
                tests.decideTrainingMax(proposal.id, proposal.version + 1, DecisionStatus.OBSOLETE, null, NOW)
            }
            // Novi predlog iste baze je sada moguć (otvoren je samo jedan).
            tests.insertTrainingMaxRevision(
                MacrocycleFixtures.trainingMax(rule, TestCode.Z, 24).copy(previousRevisionId = z),
            )
        }
    }

    @Test
    fun `vazeci training max je poslednji potvrdjen sa effective_from do datuma`() {
        val rule = ruleConfig()
        runBlocking {
            fun confirmed(
                base: TestCode,
                value: Int,
                from: LocalDate,
            ) = MacrocycleFixtures.trainingMax(rule, base, value, DecisionStatus.CONFIRMED, from)

            tests.insertTrainingMaxRevision(confirmed(TestCode.Z, 20, START))
            tests.insertTrainingMaxRevision(confirmed(TestCode.Z, 24, START.plusDays(30)))
            val removed = tests.insertTrainingMaxRevision(confirmed(TestCode.Z, 18, START.plusDays(7)))
            tests.insertTrainingMaxRevision(confirmed(TestCode.AZ, 10, START))
            // Predlog ne važi dok nije potvrđen.
            tests.insertTrainingMaxRevision(MacrocycleFixtures.trainingMax(rule, TestCode.Z, 30, effectiveFrom = START))

            assertNull(tests.currentTrainingMax(TestCode.Z, START.minusDays(1)))
            assertEquals(20, tests.currentTrainingMax(TestCode.Z, START)?.value)
            assertEquals(18, tests.currentTrainingMax(TestCode.Z, START.plusDays(7))?.value)
            assertEquals(18, tests.currentTrainingMax(TestCode.Z, START.plusDays(29))?.value)
            assertEquals(24, tests.currentTrainingMax(TestCode.Z, START.plusDays(30))?.value)
            assertEquals(
                mapOf(TestCode.Z to 24, TestCode.AZ to 10),
                tests.currentTrainingMaxes(START.plusDays(60)).associate {
                    it.baseCode to
                        it.value
                },
            )
            assertEquals(
                listOf(TestCode.AZ, TestCode.Z),
                tests.observeCurrentTrainingMaxes(START).first().map { it.baseCode },
            )
            assertEquals(
                listOf(24, 18, 20),
                tests
                    .trainingMaxHistory(TestCode.Z)
                    .filter {
                        it.status ==
                            DecisionStatus.CONFIRMED
                    }.map { it.value },
            )
            assertNotNull(tests.trainingMaxRevision(removed))
        }
    }

    // Aktivni markeri i makrociklus

    @Test
    fun `aktivni makrociklus i ciklus kroz DAO, optimisticka konkurentnost`() {
        val ids = macrocycleWithRevision()
        runBlocking {
            assertEquals(ids.macrocycle, macrocycles.activeMacrocycle()?.id)
            assertEquals(ids.macrocycle, macrocycles.observeActiveMacrocycle().first()?.id)
            assertNull(cycles.activeCycle())
            assertEquals(2, macrocycles.nextRevisionNo(ids.macrocycle))
            assertEquals(ids.revision, macrocycles.openRevision(ids.macrocycle)?.id)
            assertNull(macrocycles.currentRevision(ids.macrocycle))

            val macro = checkNotNull(macrocycles.macrocycle(ids.macrocycle))
            // Potvrda: revizija confirmed, makrociklus pokazuje na nju i postaje active.
            val revision = checkNotNull(macrocycles.macrocycleRevision(ids.revision))
            assertEquals(
                1,
                macrocycles.decideRevision(revision.id, revision.version, DecisionStatus.CONFIRMED, null, NOW),
            )
            assertEquals(1, macrocycles.setCurrentRevision(macro.id, macro.version, ids.revision, START.plusWeeks(25)))
            val afterRevision = checkNotNull(macrocycles.macrocycle(ids.macrocycle))
            assertEquals(
                1,
                macrocycles.updateMacrocycleState(
                    afterRevision.id,
                    afterRevision.version,
                    MacrocycleStatus.ACTIVE,
                    EntityMarkers.activeMacrocycle(MacrocycleStatus.ACTIVE),
                    activatedAt = NOW,
                ),
            )
            // Stari version više ne prolazi.
            assertEquals(
                0,
                macrocycles.updateMacrocycleState(macro.id, macro.version, MacrocycleStatus.REVIEW, EntityMarkers.ONE),
            )
            val active = checkNotNull(macrocycles.activeMacrocycle())
            assertEquals(MacrocycleStatus.ACTIVE, active.status)
            assertEquals(NOW, active.activatedAt)
            assertEquals(START.plusWeeks(25), active.plannedEndDate)
            assertEquals(ids.revision, macrocycles.currentRevision(ids.macrocycle)?.id)
            assertEquals(ids.revision, macrocycles.observeActiveCurrentRevision().first()?.id)

            // Završen makrociklus gubi marker i novi može da počne.
            assertEquals(
                1,
                macrocycles.updateMacrocycleState(
                    active.id,
                    active.version,
                    MacrocycleStatus.COMPLETED,
                    null,
                    completedAt = NOW,
                ),
            )
            assertNull(macrocycles.activeMacrocycle())
            macrocycles.insertMacrocycle(MacrocycleFixtures.macrocycle().copy(previousMacrocycleId = active.id))
        }
    }

    @Test
    fun `ciklicne reference ciklusa se upisuju posle umetanja deteta`() {
        val b = batteryWithCycle()
        runBlocking {
            val cycle = checkNotNull(cycles.cycle(b.cycle))
            assertEquals(1, cycles.setInitialBattery(cycle.id, cycle.version, b.battery))
            val afterInitial = checkNotNull(cycles.cycle(b.cycle))
            assertEquals(1, cycles.setRetestBattery(afterInitial.id, afterInitial.version, null))
            assertEquals(0, cycles.setRetestBattery(cycle.id, cycle.version, null))
            val evaluated = checkNotNull(cycles.cycle(b.cycle))
            assertEquals(1, cycles.saveEvaluation(evaluated.id, evaluated.version, "{}", NOW))
            val final = checkNotNull(cycles.cycle(b.cycle))
            assertEquals(b.battery, final.initialBatteryId)
            assertEquals(NOW, final.evaluatedAt)
            assertEquals(cycle.version + 3, final.version)
            assertEquals(1, cycles.countByStatus(b.ids.macrocycle, CycleStatus.TESTING))
        }
    }

    @Test
    fun `JSON provere postoje u SQL-u iako Robolectric nema json_valid`() {
        val jsonConstraints = MacrocycleConstraints.all.filter { it.usesJsonFunctions }
        assertEquals(
            setOf(
                "chk_macrocycle_revision_planned_cycles_json",
                "chk_macrocycle_revision_deficit_json",
                "chk_macrocycle_revision_inputs_json",
                "chk_cycle_schedule_snapshot_json",
                "chk_cycle_evaluation_json",
                "chk_test_battery_required_codes_json",
            ),
            jsonConstraints.map { it.name }.toSet(),
        )
        for (constraint in jsonConstraints) {
            assertTrue(
                constraint.createSql().all {
                    "json_valid(NEW." in it &&
                        "RAISE(ABORT, '${constraint.name}')" in it
                },
            )
        }
        val names = MacrocycleConstraints.all.map { it.name }
        assertEquals(names.size, names.toSet().size)
    }
}
