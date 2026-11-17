package dev.trening.engine.state

import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SkipReason
import io.kotest.common.ExperimentalKotest
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** TECH 10.4: nijedna sekvenca dogadjaja ne dovodi do stanja van grafa (fiksan seed). */
@OptIn(ExperimentalKotest::class)
class TransitionPropertyTest {
    private val initial =
        mapOf(
            Machine.MACROCYCLE to "draft",
            Machine.CYCLE to "proposed",
            Machine.SESSION to "planned",
            Machine.PLAN_VERSION to "proposed",
            Machine.TRAINING_MAX_REVISION to "proposed",
            Machine.PHASE_DECISION to "proposed",
            Machine.RECOVERY_PHASE to "proposed",
            Machine.ACCESSORY_PROGRESS to "proposed",
            Machine.MACROCYCLE_REVISION to "proposed",
            Machine.INJURY_STATE to "active",
            Machine.TEST_BATTERY to "planned",
        )

    /** Svi dogadjaji svih masina plus jedan nepostojeci, da se gadjaju i dogadjaji bez pravila. */
    private val universe: List<Event> =
        (Machine.entries.flatMap { TransitionTables.events(it) } + Event("bogus")).distinct()

    private val retest = listOf(*RetestReadiness.entries.toTypedArray(), null)

    /** Bitovi slucajnog broja daju cinjenice guard-ova. */
    private fun guardsOf(bits: Int): GuardContext {
        fun bit(n: Int) = bits shr n and 1 == 1
        return GuardContext(
            batteryLocked = bit(0),
            baselineConfirmed = bit(1),
            explicitBase = bit(2),
            cycleInProgress = bit(3),
            skipReason = if (bit(4)) SkipReason.entries[(bits ushr 5) % SkipReason.entries.size] else null,
            userConfirmed = bit(6),
            criteriaMet = bit(7),
            batteryExists = bit(8),
            otherCycleActive = bit(9),
            macrocycleRevisionConfirmed = bit(10),
            firstCycleExists = bit(11),
            basedOnCurrent = bit(12),
            retestReadiness = retest[(bits ushr 13 and 0xFF) % retest.size],
        )
    }

    @Test
    fun `nasumicne sekvence ostaju u grafu`() {
        runBlocking {
            checkAll(
                PropTestConfig(seed = 20261117L, iterations = 1_000),
                Arb.enum<Machine>(),
                Arb.list(Arb.int(0, Int.MAX_VALUE), 1..60),
            ) { machine, steps ->
                val graph = TransitionTables
                val states = graph.states(machine).toSet()
                var state = State(initial.getValue(machine))
                steps.forEach { raw ->
                    val event = universe[raw % universe.size]
                    val result = transition(machine, state, event, guardsOf(raw / universe.size))
                    when (result) {
                        is TransitionResult.Allowed -> {
                            assertTrue(
                                result.to in states,
                                "$machine: ${state.code} -${event.code}-> ${result.to.code}",
                            )
                            assertTrue(
                                result.to in graph.targetsFrom(machine, state) &&
                                    event in graph.eventsFrom(machine, state),
                                "$machine: ${state.code} -${event.code}-> ${result.to.code} nije u tabeli",
                            )
                            if (machine == Machine.SESSION && state.code in CLOSED_SESSION) {
                                error("zatvorena sesija se pomerila: ${state.code} -> ${result.to.code}")
                            }
                            if (machine == Machine.TEST_BATTERY && state.code == "locked") {
                                error("zakljucana baterija se pomerila")
                            }
                            state = result.to
                        }
                        is TransitionResult.Rejected -> {
                            // odbijanje ne menja stanje; zatvorene masine odbijaju sa svojim razlogom
                            val closedReason =
                                when {
                                    machine == Machine.SESSION && state.code in CLOSED_SESSION ->
                                        ReasonCode.GUARD_SESSION_CLOSED
                                    machine == Machine.TEST_BATTERY && state.code == "locked" ->
                                        ReasonCode.GUARD_BATTERY_LOCKED
                                    else -> null
                                }
                            if (closedReason != null) assertEquals(closedReason, result.reason)
                        }
                    }
                }
                assertTrue(state in states)
            }
        }
    }

    private companion object {
        val CLOSED_SESSION = setOf("completed", "partial", "skipped")
    }
}
