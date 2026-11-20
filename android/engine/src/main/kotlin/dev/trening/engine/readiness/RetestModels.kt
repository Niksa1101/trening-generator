package dev.trening.engine.readiness

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.TestCode
import kotlinx.serialization.Serializable

// Ugovor `evaluateRetestReadiness` (PRD F18.2). Stub (T009); T048 ga implementira i sme da doda polja.

@Serializable
data class RetestInput(
    val checkIn: CheckIn? = null,
    val recentSessions: List<SessionTolerance> = emptyList(),
    val elbowMode: Boolean = false,
    val safety: SafetyConstraints? = null,
    /** Testovi koje retest planira. */
    val plannedTests: List<TestCode> = emptyList(),
)

@Serializable
data class RetestOutcome(
    val decision: RetestReadiness,
    /** Uslovi koji fale (kodovi), za "sta treba da bi retest bio moguc". */
    val missingConditions: List<ReasonCode> = emptyList(),
    val deferredTests: List<TestCode> = emptyList(),
    val stamp: EngineStamp,
)
