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
}
