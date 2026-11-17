package dev.trening.engine.state

import dev.trening.engine.model.Coded
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.SkipReason
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Ugovor `transition` (TECH 5.3, DB 5.9). Tabele prelaza su u `TransitionTables.kt` (T023, D149).

/** Masina stanja; `code` je ime entiteta u bazi (`state_transition.entity_type`). */
@Serializable
enum class Machine(
    override val code: String,
) : Coded {
    @SerialName("macrocycle")
    MACROCYCLE("macrocycle"),

    @SerialName("cycle")
    CYCLE("cycle"),

    @SerialName("session")
    SESSION("session"),

    @SerialName("plan_version")
    PLAN_VERSION("plan_version"),

    @SerialName("training_max_revision")
    TRAINING_MAX_REVISION("training_max_revision"),

    @SerialName("phase_decision")
    PHASE_DECISION("phase_decision"),

    @SerialName("recovery_phase")
    RECOVERY_PHASE("recovery_phase"),

    @SerialName("accessory_progress")
    ACCESSORY_PROGRESS("accessory_progress"),

    @SerialName("macrocycle_revision")
    MACROCYCLE_REVISION("macrocycle_revision"),

    @SerialName("injury_state")
    INJURY_STATE("injury_state"),

    @SerialName("test_battery")
    TEST_BATTERY("test_battery"),
}

/** Stanje kao kod statusa iz DB 2.2 (npr. `training`); masina odredjuje koji enum vazi. */
@Serializable
@JvmInline
value class State(
    val code: String,
)

/** Dogadjaj prelaza (npr. `lock`, `confirm`); skup dogadjaja po masini je u `Events` (T023). */
@Serializable
@JvmInline
value class Event(
    val code: String,
)

/** Cinjenice za guard-ove (DB 5.9); bez I/O-a, app ih cita iz baze pre poziva. */
@Serializable
data class GuardContext(
    val batteryLocked: Boolean = false,
    val baselineConfirmed: Boolean = false,
    /** Eksplicitno dozvoljena izvedena ili prenesena baza (ciklus sme u `training` bez testa). */
    val explicitBase: Boolean = false,
    val cycleInProgress: Boolean = false,
    val skipReason: SkipReason? = null,
    val userConfirmed: Boolean = false,
    val criteriaMet: Boolean = false,
    /** T023: nova polja su false/null dok app ne dokaze suprotno, pa guard odbija. Baterija ciklusa postoji. */
    val batteryExists: Boolean = false,
    /** Neki drugi ciklus je vec aktivan (`active_marker`); jedan aktivan ciklus odjednom. */
    val otherCycleActive: Boolean = false,
    /** Revizija makrociklusa je potvrdjena (`draft -> active`). */
    val macrocycleRevisionConfirmed: Boolean = false,
    /** Prvi ciklus makrociklusa postoji (`draft -> active`). */
    val firstCycleExists: Boolean = false,
    /** Predlog je zasnovan na trenutnoj `version` roditelja (`based_on_version`), pa se sme potvrditi. */
    val basedOnCurrent: Boolean = false,
    /** Ishod `evaluateRetestReadiness`; `null` = nije procenjen. Retest ne sme na odlaganje ni bridge. */
    val retestReadiness: RetestReadiness? = null,
)

/** Posledica prelaza koju app izvrsava u istoj transakciji (npr. `apply_revision`); kodovi su u `Effects`. */
@Serializable
@JvmInline
value class Effect(
    val code: String,
)

/** Rezultat `transition`: dozvoljen prelaz sa efektima ili odbijanje sa razlogom. */
@Serializable
sealed interface TransitionResult {
    @Serializable
    @SerialName("allowed")
    data class Allowed(
        val to: State,
        val effects: List<Effect> = emptyList(),
    ) : TransitionResult

    @Serializable
    @SerialName("rejected")
    data class Rejected(
        val reason: ReasonCode,
    ) : TransitionResult
}
