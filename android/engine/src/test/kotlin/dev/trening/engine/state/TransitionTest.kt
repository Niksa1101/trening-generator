package dev.trening.engine.state

import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SkipReason
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * Tabele prelaza protiv DB 5.9, napisane nezavisno (kao stringovi, ne iz `Events`): svaka dozvoljena ivica i
 * svako odbijanje (stanje x dogadjaj), pa pojedinacno svaki guard.
 */
class TransitionTest {
    /** Sve cinjenice ispunjene (osim `explicitBase`), pa guard ne odbija ni jednu ivicu. */
    private val allPass =
        GuardContext(
            batteryLocked = true,
            baselineConfirmed = true,
            explicitBase = false,
            cycleInProgress = false,
            skipReason = SkipReason.TIME,
            userConfirmed = true,
            criteriaMet = true,
            batteryExists = true,
            otherCycleActive = false,
            macrocycleRevisionConfirmed = true,
            firstCycleExists = true,
            basedOnCurrent = true,
            retestReadiness = RetestReadiness.STANDARD,
        )

    private val running = listOf("testing", "calibrating", "training", "deload", "taper", "retesting")
    private val helper = listOf("bridge", "paused", "assessment_required")

    private fun edges(vararg lines: String): Set<Triple<String, String, String>> =
        lines
            .flatMap { line ->
                val (froms, event, to) = line.split(" ")
                froms.split(",").map { Triple(it, event, to) }
            }.toSet()

    private val proposalEdges =
        edges(
            "proposed confirm confirmed",
            "proposed reject rejected",
            "proposed expire expired",
            "proposed supersede obsolete",
        )

    /** Referentni graf iz DB 5.9 / TECH 5.3 (D143). */
    private val reference: Map<Machine, Set<Triple<String, String, String>>> =
        mapOf(
            Machine.MACROCYCLE to
                edges(
                    "draft activate active",
                    "active begin_review review",
                    "review resume active",
                    "review complete completed",
                    "draft,completed,review archive archived",
                ),
            Machine.CYCLE to
                edges(
                    "proposed start_testing testing",
                    "proposed start_calibrating calibrating",
                    "proposed discard discarded",
                    "testing,calibrating begin_training training",
                    "training start_deload deload",
                    "deload end_deload training",
                    "training,deload start_taper taper",
                    "training,deload,taper start_retest retesting",
                    "retesting complete completed",
                    (running + helper.filter { it != "bridge" }).joinToString(",") + " enter_bridge bridge",
                    (running + helper.filter { it != "paused" }).joinToString(",") + " pause paused",
                    (running + helper.filter { it != "assessment_required" }).joinToString(",") +
                        " require_assessment assessment_required",
                    (running + helper).joinToString(",") + " abort aborted",
                ) +
                running.flatMap { to -> helper.map { Triple(it, "resume_$to", to) } },
            Machine.SESSION to
                edges(
                    "planned mark_ready ready",
                    "planned,ready adjust adjusted",
                    "ready,adjusted reset planned",
                    "planned,ready,adjusted start in_progress",
                    "in_progress complete completed",
                    "in_progress finish_partial partial",
                    "planned,ready,adjusted skip skipped",
                ),
            Machine.PLAN_VERSION to proposalEdges,
            Machine.TRAINING_MAX_REVISION to proposalEdges,
            Machine.PHASE_DECISION to proposalEdges,
            Machine.MACROCYCLE_REVISION to proposalEdges,
            Machine.ACCESSORY_PROGRESS to proposalEdges,
            Machine.RECOVERY_PHASE to
                edges(
                    "proposed confirm scheduled",
                    "proposed reject rejected",
                    "proposed expire cancelled",
                    "proposed supersede cancelled",
                    "scheduled start active",
                    "active complete completed",
                    "scheduled,active cancel cancelled",
                    "proposed,scheduled,active merge merged",
                ),
            Machine.INJURY_STATE to
                edges(
                    "active pause paused",
                    "paused resume active",
                    "active,paused require_assessment assessment_required",
                    "assessment_required confirm_active active",
                    "active,paused,assessment_required resolve resolved",
                ),
            Machine.TEST_BATTERY to
                edges(
                    "planned start in_progress",
                    "planned,in_progress edit_observation same",
                    "in_progress lock locked",
                    "planned,in_progress cancel cancelled",
                ),
        )

    private val allStates: Map<Machine, List<String>> =
        mapOf(
            Machine.MACROCYCLE to listOf("draft", "active", "review", "completed", "archived"),
            Machine.CYCLE to
                listOf("proposed") + running + helper + listOf("completed", "aborted", "discarded"),
            Machine.SESSION to listOf("planned", "ready", "adjusted", "in_progress", "completed", "partial", "skipped"),
            Machine.PLAN_VERSION to listOf("proposed", "confirmed", "rejected", "expired", "obsolete"),
            Machine.TRAINING_MAX_REVISION to listOf("proposed", "confirmed", "rejected", "expired", "obsolete"),
            Machine.PHASE_DECISION to listOf("proposed", "confirmed", "rejected", "expired", "obsolete"),
            Machine.MACROCYCLE_REVISION to listOf("proposed", "confirmed", "rejected", "expired", "obsolete"),
            Machine.ACCESSORY_PROGRESS to listOf("proposed", "confirmed", "rejected", "expired", "obsolete"),
            Machine.RECOVERY_PHASE to
                listOf("proposed", "scheduled", "active", "completed", "cancelled", "merged", "rejected"),
            Machine.INJURY_STATE to listOf("active", "paused", "assessment_required", "resolved"),
            Machine.TEST_BATTERY to listOf("planned", "in_progress", "locked", "cancelled"),
        )

    private val universe: List<String> =
        (reference.values.flatMap { edges -> edges.map { it.second } } + "bogus").distinct()

    private fun run(
        machine: Machine,
        from: String,
        event: String,
        guards: GuardContext = allPass,
    ): TransitionResult = transition(machine, State(from), Event(event), guards)

    private fun allowedTo(result: TransitionResult): String = (result as TransitionResult.Allowed).to.code

    private fun rejectedWith(result: TransitionResult): ReasonCode = (result as TransitionResult.Rejected).reason

    private fun assertRejected(
        expected: ReasonCode,
        machine: Machine,
        from: String,
        event: String,
        guards: GuardContext,
    ) = assertEquals(expected, rejectedWith(run(machine, from, event, guards)), "$machine $from -$event->")

    private fun assertAllowed(
        expectedTo: String,
        machine: Machine,
        from: String,
        event: String,
        guards: GuardContext,
    ) = assertEquals(expectedTo, allowedTo(run(machine, from, event, guards)), "$machine $from -$event->")

    @Test
    fun `tabele imaju tacno stanja i dogadjaje iz DB 5_9`() {
        Machine.entries.forEach { machine ->
            assertEquals(allStates.getValue(machine), TransitionTables.states(machine).map { it.code }, "$machine")
            assertEquals(
                reference.getValue(machine).map { it.second }.toSet(),
                TransitionTables.events(machine).map { it.code }.toSet(),
                "$machine",
            )
        }
    }

    @TestFactory
    fun `svako stanje x svaki dogadjaj daje dozvoljenu ivicu ili odbijanje`(): List<DynamicTest> =
        Machine.entries.map { machine ->
            DynamicTest.dynamicTest(machine.code) {
                for (from in allStates.getValue(machine)) {
                    for (event in universe) {
                        val edge = reference.getValue(machine).firstOrNull { it.first == from && it.second == event }
                        val result = run(machine, from, event)
                        if (edge != null) {
                            val to = if (edge.third == "same") from else edge.third
                            assertEquals(to, allowedTo(result), "$machine $from -$event->")
                        } else {
                            val closed =
                                when {
                                    machine == Machine.SESSION && from in listOf("completed", "partial", "skipped") ->
                                        ReasonCode.GUARD_SESSION_CLOSED
                                    machine == Machine.TEST_BATTERY && from == "locked" ->
                                        ReasonCode.GUARD_BATTERY_LOCKED
                                    else -> ReasonCode.TRANSITION_NOT_ALLOWED
                                }
                            assertEquals(closed, rejectedWith(result), "$machine $from -$event->")
                        }
                    }
                }
            }
        }

    @Test
    fun `nepoznato stanje je odbijeno`() {
        Machine.entries.forEach {
            assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, it, "nepostojece", "confirm", allPass)
        }
    }

    // --- guard-ovi: makrociklus ---

    @Test
    fun `makrociklus ne ide u active bez potvrdjene revizije i prvog ciklusa`() {
        val rejected = ReasonCode.GUARD_MACROCYCLE_NOT_READY
        assertRejected(
            rejected,
            Machine.MACROCYCLE,
            "draft",
            "activate",
            allPass.copy(macrocycleRevisionConfirmed = false),
        )
        assertRejected(rejected, Machine.MACROCYCLE, "draft", "activate", allPass.copy(firstCycleExists = false))
        assertRejected(
            rejected,
            Machine.MACROCYCLE,
            "review",
            "resume",
            allPass.copy(macrocycleRevisionConfirmed = false),
        )
    }

    @Test
    fun `makrociklus ne ide u review, completed ni archived dok ciklus traje`() {
        val running = allPass.copy(cycleInProgress = true)
        val rejected = ReasonCode.GUARD_CYCLE_IN_PROGRESS
        assertRejected(rejected, Machine.MACROCYCLE, "active", "begin_review", running)
        assertRejected(rejected, Machine.MACROCYCLE, "review", "complete", running)
        for (from in listOf("draft", "completed", "review")) {
            assertRejected(rejected, Machine.MACROCYCLE, from, "archive", running)
        }
    }

    @Test
    fun `makrociklus efekti markera`() {
        val set = listOf(Effects.SET_ACTIVE_MARKER)
        val clear = listOf(Effects.CLEAR_ACTIVE_MARKER)
        assertEquals(set, (run(Machine.MACROCYCLE, "draft", "activate") as TransitionResult.Allowed).effects)
        assertEquals(clear, (run(Machine.MACROCYCLE, "review", "complete") as TransitionResult.Allowed).effects)
        assertEquals(clear, (run(Machine.MACROCYCLE, "review", "archive") as TransitionResult.Allowed).effects)
        assertEquals(
            emptyList<Effect>(),
            (run(Machine.MACROCYCLE, "completed", "archive") as TransitionResult.Allowed).effects,
        )
    }

    // --- guard-ovi: ciklus ---

    @Test
    fun `ciklus ne startuje bez baterije i uz drugi aktivan ciklus`() {
        for (event in listOf("start_testing", "start_calibrating")) {
            assertRejected(
                ReasonCode.GUARD_BATTERY_MISSING,
                Machine.CYCLE,
                "proposed",
                event,
                allPass.copy(batteryExists = false),
            )
            assertRejected(
                ReasonCode.GUARD_ACTIVE_CYCLE_EXISTS,
                Machine.CYCLE,
                "proposed",
                event,
                allPass.copy(otherCycleActive = true),
            )
            val both = allPass.copy(otherCycleActive = true, batteryExists = false)
            assertRejected(ReasonCode.GUARD_ACTIVE_CYCLE_EXISTS, Machine.CYCLE, "proposed", event, both)
        }
        val started = run(Machine.CYCLE, "proposed", "start_testing") as TransitionResult.Allowed
        assertEquals(listOf(Effects.SET_ACTIVE_MARKER), started.effects)
        val discarded = run(Machine.CYCLE, "proposed", "discard", GuardContext()) as TransitionResult.Allowed
        assertEquals(listOf(Effects.CLEAR_PLAN_MARKER), discarded.effects)
    }

    @Test
    fun `ciklus ne ide u training bez zakljucane baterije i potvrdjenog baseline-a`() {
        for (from in listOf("testing", "calibrating")) {
            val missing = ReasonCode.GUARD_BASELINE_MISSING
            assertRejected(missing, Machine.CYCLE, from, "begin_training", allPass.copy(batteryLocked = false))
            assertRejected(missing, Machine.CYCLE, from, "begin_training", allPass.copy(baselineConfirmed = false))
            assertRejected(missing, Machine.CYCLE, from, "begin_training", GuardContext())
        }
    }

    @Test
    fun `eksplicitna izvedena ili prenesena baza dozvoljava training bez testa`() {
        val explicit = GuardContext(explicitBase = true)
        for (from in listOf("testing", "calibrating")) {
            assertAllowed("training", Machine.CYCLE, from, "begin_training", explicit)
        }
    }

    @Test
    fun `bez baze ciklus ipak moze u bridge`() {
        for (from in listOf("testing", "calibrating")) {
            val result = run(Machine.CYCLE, from, "enter_bridge", GuardContext())
            assertEquals(State("bridge"), (result as TransitionResult.Allowed).to)
        }
    }

    @Test
    fun `retest traje samo uz procenu koja nije odlaganje ni bridge`() {
        for (from in listOf("training", "deload", "taper")) {
            for (ok in listOf(RetestReadiness.STANDARD, RetestReadiness.SUBMAXIMAL, RetestReadiness.PARTIAL)) {
                assertAllowed("retesting", Machine.CYCLE, from, "start_retest", allPass.copy(retestReadiness = ok))
            }
            assertRejected(
                ReasonCode.RETEST_DEFERRED,
                Machine.CYCLE,
                from,
                "start_retest",
                allPass.copy(retestReadiness = RetestReadiness.DEFER),
            )
            assertRejected(
                ReasonCode.RETEST_DEFERRED,
                Machine.CYCLE,
                from,
                "start_retest",
                allPass.copy(retestReadiness = null),
            )
            assertRejected(
                ReasonCode.BRIDGE_ENTRY,
                Machine.CYCLE,
                from,
                "start_retest",
                allPass.copy(retestReadiness = RetestReadiness.BRIDGE),
            )
        }
    }

    @Test
    fun `bridge, pauza i procena cuvaju indeks sablona samo pri ulasku iz aktivnog stanja`() {
        val keep = listOf(Effects.KEEP_TEMPLATE_INDEX)
        for ((event, target) in listOf(
            "enter_bridge" to "bridge",
            "pause" to "paused",
            "require_assessment" to "assessment_required",
        )) {
            for (from in running) {
                val result = run(Machine.CYCLE, from, event, GuardContext()) as TransitionResult.Allowed
                assertEquals(State(target), result.to, "$from $event")
                assertEquals(keep, result.effects, "$from $event")
            }
            for (from in helper.filter { it != target }) {
                val result = run(Machine.CYCLE, from, event, GuardContext()) as TransitionResult.Allowed
                assertEquals(State(target), result.to, "$from $event")
                assertEquals(emptyList<Effect>(), result.effects, "$from $event")
            }
            assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.CYCLE, target, event, GuardContext())
            for (closed in listOf("proposed", "completed", "aborted", "discarded")) {
                assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.CYCLE, closed, event, GuardContext())
            }
        }
    }

    @Test
    fun `povratak iz bridge, pauze i procene traze ispunjene kriterijume`() {
        for (from in helper) {
            for (to in running) {
                val noCriteria = allPass.copy(criteriaMet = false)
                assertRejected(ReasonCode.GUARD_CRITERIA_UNMET, Machine.CYCLE, from, "resume_$to", noCriteria)
                val ok = run(Machine.CYCLE, from, "resume_$to") as TransitionResult.Allowed
                assertEquals(State(to), ok.to)
                assertEquals(listOf(Effects.RESTORE_TEMPLATE_INDEX), ok.effects)
            }
            assertRejected(
                ReasonCode.GUARD_BASELINE_MISSING,
                Machine.CYCLE,
                from,
                "resume_training",
                allPass.copy(batteryLocked = false),
            )
            assertAllowed(
                "training",
                Machine.CYCLE,
                from,
                "resume_training",
                GuardContext(criteriaMet = true, explicitBase = true),
            )
            assertRejected(
                ReasonCode.RETEST_DEFERRED,
                Machine.CYCLE,
                from,
                "resume_retesting",
                allPass.copy(retestReadiness = RetestReadiness.DEFER),
            )
            assertAllowed("deload", Machine.CYCLE, from, "resume_deload", GuardContext(criteriaMet = true))
        }
    }

    @Test
    fun `ciklus se prekida iz svakog aktivnog stanja i brise marker`() {
        for (from in running + helper) {
            val result = run(Machine.CYCLE, from, "abort", GuardContext()) as TransitionResult.Allowed
            assertEquals(State("aborted"), result.to)
            assertEquals(listOf(Effects.CLEAR_ACTIVE_MARKER), result.effects)
        }
        assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.CYCLE, "proposed", "abort", GuardContext())
        val done = run(Machine.CYCLE, "retesting", "complete", GuardContext()) as TransitionResult.Allowed
        assertEquals(listOf(Effects.CLEAR_ACTIVE_MARKER), done.effects)
    }

    // --- guard-ovi: sesija ---

    @Test
    fun `skipped trazi skip_reason`() {
        for (from in listOf("planned", "ready", "adjusted")) {
            assertRejected(
                ReasonCode.GUARD_SKIP_REASON_MISSING,
                Machine.SESSION,
                from,
                "skip",
                allPass.copy(skipReason = null),
            )
            for (reason in SkipReason.entries) {
                val result =
                    run(
                        Machine.SESSION,
                        from,
                        "skip",
                        allPass.copy(skipReason = reason),
                    ) as TransitionResult.Allowed
                assertEquals(State("skipped"), result.to)
                assertEquals(listOf(Effects.RECORD_SKIP_REASON), result.effects)
            }
        }
        assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.SESSION, "in_progress", "skip", allPass)
    }

    @Test
    fun `zatvorena sesija se nikad ne vraca u planned`() {
        for (closed in listOf("completed", "partial", "skipped")) {
            for (event in TransitionTables.events(Machine.SESSION).map { it.code } + "reopen" + "planned") {
                assertRejected(ReasonCode.GUARD_SESSION_CLOSED, Machine.SESSION, closed, event, allPass)
            }
        }
        // `reset` je dozvoljen samo pre starta (regenerisan snapshot)
        assertAllowed("planned", Machine.SESSION, "ready", "reset", allPass)
        assertAllowed("planned", Machine.SESSION, "adjusted", "reset", allPass)
        assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.SESSION, "in_progress", "reset", allPass)
    }

    // --- guard-ovi: predlozi ---

    @Test
    fun `predlog se potvrdjuje samo ako se based_on_version poklapa`() {
        val proposals =
            listOf(
                Machine.PLAN_VERSION to Effects.APPLY_REVISION,
                Machine.TRAINING_MAX_REVISION to Effects.APPLY_TRAINING_MAX,
                Machine.PHASE_DECISION to Effects.APPLY_PHASE_DECISION,
                Machine.MACROCYCLE_REVISION to Effects.APPLY_MACROCYCLE_REVISION,
                Machine.ACCESSORY_PROGRESS to Effects.APPLY_ACCESSORY_PROGRESS,
            )
        for ((machine, apply) in proposals) {
            assertRejected(
                ReasonCode.GUARD_STALE_BASIS,
                machine,
                "proposed",
                "confirm",
                allPass.copy(basedOnCurrent = false),
            )
            val confirmed = run(machine, "proposed", "confirm") as TransitionResult.Allowed
            assertEquals(State("confirmed"), confirmed.to)
            assertEquals(listOf(Effects.CLEAR_OPEN_MARKER, apply), confirmed.effects)
            // odbijanje, istek i zamena ne zavise od baze i oslobadjaju marker
            for ((event, to) in listOf("reject" to "rejected", "expire" to "expired", "supersede" to "obsolete")) {
                val result = run(machine, "proposed", event, GuardContext()) as TransitionResult.Allowed
                assertEquals(State(to), result.to)
                assertEquals(listOf(Effects.CLEAR_OPEN_MARKER), result.effects)
            }
        }
    }

    @Test
    fun `zatvoren predlog nema izlaza`() {
        for (machine in listOf(Machine.PLAN_VERSION, Machine.PHASE_DECISION)) {
            for (from in listOf("confirmed", "rejected", "expired", "obsolete")) {
                for (event in listOf("confirm", "reject", "expire", "supersede")) {
                    assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, machine, from, event, allPass)
                }
            }
        }
    }

    @Test
    fun `recovery_phase koristi recovery_status`() {
        assertRejected(
            ReasonCode.GUARD_STALE_BASIS,
            Machine.RECOVERY_PHASE,
            "proposed",
            "confirm",
            allPass.copy(basedOnCurrent = false),
        )
        val merged = run(Machine.RECOVERY_PHASE, "active", "merge") as TransitionResult.Allowed
        assertEquals(State("merged"), merged.to)
        assertEquals(listOf(Effects.CLEAR_OPEN_MARKER, Effects.LINK_MERGED_INTO), merged.effects)
        assertAllowed("cancelled", Machine.RECOVERY_PHASE, "proposed", "expire", GuardContext())
        assertAllowed("cancelled", Machine.RECOVERY_PHASE, "proposed", "supersede", GuardContext())
        assertAllowed("rejected", Machine.RECOVERY_PHASE, "proposed", "reject", GuardContext())
    }

    // --- guard-ovi: povreda ---

    @Test
    fun `resolved trazi potvrdu i ispunjene kriterijume`() {
        for (from in listOf("active", "paused", "assessment_required")) {
            val noConfirm = allPass.copy(userConfirmed = false)
            assertRejected(ReasonCode.GUARD_CONFIRMATION_MISSING, Machine.INJURY_STATE, from, "resolve", noConfirm)
            val noCriteria = allPass.copy(criteriaMet = false)
            assertRejected(ReasonCode.GUARD_CRITERIA_UNMET, Machine.INJURY_STATE, from, "resolve", noCriteria)
            assertRejected(ReasonCode.GUARD_CONFIRMATION_MISSING, Machine.INJURY_STATE, from, "resolve", GuardContext())
            val resolved = run(Machine.INJURY_STATE, from, "resolve") as TransitionResult.Allowed
            assertEquals(State("resolved"), resolved.to)
            assertEquals(listOf(Effects.CLEAR_ACTIVE_MARKER, Effects.STAMP_RESOLVED), resolved.effects)
        }
        for (event in listOf("pause", "resume", "require_assessment", "confirm_active", "resolve")) {
            assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.INJURY_STATE, "resolved", event, allPass)
        }
    }

    @Test
    fun `poostravanje povrede je uvek dozvoljeno, ublazavanje trazi potvrdu`() {
        val bare = GuardContext()
        assertAllowed("assessment_required", Machine.INJURY_STATE, "active", "require_assessment", bare)
        assertAllowed("assessment_required", Machine.INJURY_STATE, "paused", "require_assessment", bare)
        assertAllowed("active", Machine.INJURY_STATE, "paused", "resume", bare)
        assertRejected(ReasonCode.GUARD_CONFIRMATION_MISSING, Machine.INJURY_STATE, "active", "pause", bare)
        assertAllowed("paused", Machine.INJURY_STATE, "active", "pause", GuardContext(userConfirmed = true))
        assertRejected(
            ReasonCode.GUARD_CONFIRMATION_MISSING,
            Machine.INJURY_STATE,
            "assessment_required",
            "confirm_active",
            bare,
        )
        assertAllowed(
            "active",
            Machine.INJURY_STATE,
            "assessment_required",
            "confirm_active",
            GuardContext(userConfirmed = true),
        )
    }

    // --- guard-ovi: baterija testova ---

    @Test
    fun `posle locked nema izmene posmatranja`() {
        assertAllowed("planned", Machine.TEST_BATTERY, "planned", "edit_observation", allPass)
        assertAllowed("in_progress", Machine.TEST_BATTERY, "in_progress", "edit_observation", allPass)
        assertRejected(ReasonCode.GUARD_BATTERY_LOCKED, Machine.TEST_BATTERY, "locked", "edit_observation", allPass)
        assertRejected(ReasonCode.GUARD_BATTERY_LOCKED, Machine.TEST_BATTERY, "locked", "cancel", allPass)
        assertRejected(
            ReasonCode.TRANSITION_NOT_ALLOWED,
            Machine.TEST_BATTERY,
            "cancelled",
            "edit_observation",
            allPass,
        )
        val locked = run(Machine.TEST_BATTERY, "in_progress", "lock") as TransitionResult.Allowed
        assertEquals(listOf(Effects.LOCK_OBSERVATIONS), locked.effects)
        assertRejected(ReasonCode.TRANSITION_NOT_ALLOWED, Machine.TEST_BATTERY, "planned", "lock", allPass)
    }

    // --- ostalo ---

    @Test
    fun `eventsFrom i targetsFrom prate tabele`() {
        val trainingEvents = TransitionTables.eventsFrom(Machine.CYCLE, State("training")).map { it.code }
        assertTrue("start_deload" in trainingEvents && "abort" in trainingEvents && "begin_training" !in trainingEvents)
        assertEquals(
            setOf(State("locked")),
            TransitionTables.targetsFrom(Machine.TEST_BATTERY, State("in_progress")) -
                setOf(State("in_progress"), State("cancelled")),
        )
        assertEquals(
            setOf(State("planned")),
            TransitionTables.targetsFrom(Machine.TEST_BATTERY, State("planned")) -
                setOf(State("in_progress"), State("cancelled")),
        )
        assertEquals(emptySet<State>(), TransitionTables.targetsFrom(Machine.SESSION, State("completed")))
    }

    @Test
    fun `rezultat je deterministican`() {
        val a = transition(Machine.CYCLE, State("testing"), Events.Cycle.BEGIN_TRAINING, allPass)
        val b = transition(Machine.CYCLE, State("testing"), Events.Cycle.BEGIN_TRAINING, allPass)
        assertEquals(a, b)
    }
}
