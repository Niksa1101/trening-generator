package dev.trening.data.tx

import dev.trening.engine.state.Machine
import dev.trening.engine.state.State
import java.time.LocalDate

object TransitionKeys {
    fun confirm(
        machine: Machine,
        id: Long,
        version: Int,
    ): String = "confirm:${machine.code}:$id:v$version"

    fun lockTestBattery(
        id: Long,
        version: Int,
    ): String = "lock:${Machine.TEST_BATTERY.code}:$id:v$version"

    fun automatic(
        machine: Machine,
        id: Long,
        target: State,
        date: LocalDate,
        version: Int? = null,
    ): String {
        val key = "auto:${machine.code}:$id:to_${target.code}:$date"
        return if (version == null) key else "$key:v$version"
    }

    /** Odbijanje predloga (T059): isti oblik kao [confirm], pa dupli tap nosi isti ključ. */
    fun reject(
        machine: Machine,
        id: Long,
        version: Int,
    ): String = "reject:${machine.code}:$id:v$version"

    /**
     * Predlog revizije plana (T059): isti ciklus, ista osnova i isti ulaz i izlaz daju isti ključ, pa ponovljen
     * pokušaj (dupli tap, ponovljen posao, retry posle pada) ne pravi drugu reviziju. Heševi su skraćeni.
     */
    fun proposePlanVersion(
        cycleId: Long,
        basedOnVersion: Int,
        inputsHash: String,
        outputHash: String,
    ): String =
        "propose:plan_version:$cycleId:v$basedOnVersion:" +
            "${inputsHash.take(HASH_PREFIX)}:${outputHash.take(HASH_PREFIX)}"

    /** Prekid ciklusa (T067): isti ciklus i ista verzija daju isti ključ, pa dupli tap ne prekida dvaput. */
    fun abortCycle(
        cycleId: Long,
        version: Int,
    ): String = "abort:${Machine.CYCLE.code}:$cycleId:v$version"

    /** Odbacivanje okvirnog ciklusa kroz reviziju makrociklusa (T067), vezano za prvi odbačen ciklus. */
    fun discardProvisionalCycle(
        cycleId: Long,
        version: Int,
    ): String = "discard:${Machine.CYCLE.code}:$cycleId:v$version"

    /**
     * Baseline plana ciklusa (T078): isti ciklus i isti ulaz i izlaz daju isti ključ, pa ponovljeno generisanje ne
     * pravi drugi baseline. Heševi su skraćeni.
     */
    fun baselinePlanVersion(
        cycleId: Long,
        inputsHash: String,
        outputHash: String,
    ): String = "baseline:plan_version:$cycleId:${inputsHash.take(HASH_PREFIX)}:${outputHash.take(HASH_PREFIX)}"

    /** Isključivanje lakat režima (T080): ista epizoda i verzija daju isti ključ, pa dupli tap ne radi dvaput. */
    fun resolveInjury(
        injuryStateId: Long,
        version: Int,
    ): String = "resolve:${Machine.INJURY_STATE.code}:$injuryStateId:v$version"

    private const val HASH_PREFIX = 16
}
