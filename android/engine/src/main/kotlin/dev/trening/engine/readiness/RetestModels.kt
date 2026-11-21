package dev.trening.engine.readiness

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.TestCode
import kotlinx.serialization.Serializable

// Ugovor `evaluateRetestReadiness` (PRD F18.2, T048). Nova polja imaju podrazumevane vrednosti.

@Serializable
data class RetestInput(
    val checkIn: CheckIn? = null,
    val recentSessions: List<SessionTolerance> = emptyList(),
    val elbowMode: Boolean = false,
    val safety: SafetyConstraints? = null,
    /** Testovi koje retest planira. */
    val plannedTests: List<TestCode> = emptyList(),
    /** Raniji check-in-ovi, za poredjenje bola (pogoršanje). */
    val recentCheckIns: List<CheckIn> = emptyList(),
    /** Regije aktivne povrede: za svaku mora postojati unos bola u današnjem check-in-u. */
    val activeInjuryRegions: List<BodyRegion> = emptyList(),
    /** Testovi koje korisnik ili plan zabranjuju bez obzira na kalendar. */
    val forbiddenTests: List<TestCode> = emptyList(),
    /** Postoji li bezbedna doza za nastavak (bridge) sa postojećim konzervativnim training maxevima. */
    val safeDoseAvailable: Boolean = true,
    /** Ima li kalendar još jedan slot za ponovnu procenu; bez njega odlaganje nema smisla. */
    val recheckSlotAvailable: Boolean = true,
)

@Serializable
data class RetestOutcome(
    val decision: RetestReadiness,
    /** Uslovi koji fale (kodovi), za "šta treba da bi retest bio moguć". */
    val missingConditions: List<ReasonCode> = emptyList(),
    val deferredTests: List<TestCode> = emptyList(),
    val stamp: EngineStamp,
    /** Testovi koji se smeju raditi (prazno za `defer` i `bridge`). */
    val testsToRun: List<TestCode> = emptyList(),
    /** Podskup `testsToRun` koji se radi submaksimalno (sa rezervom). */
    val submaximalTests: List<TestCode> = emptyList(),
    /** Razlozi odluke za prikaz (kodovi, bez teksta). */
    val reasons: List<ReasonCode> = emptyList(),
    /** Predlog stručne procene (sigurnosni signal ili lokalno pogoršanje). */
    val recommendAssessment: Boolean = false,
)
