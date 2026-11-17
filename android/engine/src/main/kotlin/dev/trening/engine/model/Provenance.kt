@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Poreklo izmena (TECH 4.7, PRD F21.1): svaka izmena doze ima razlog, izvor pravila i dozu pre/posle.

/** Korak pipeline-a (TECH 4.5) u kom je izmena nastala; `step` je broj koraka iz tabele. */
@Serializable
enum class PipelineStage(
    override val code: String,
    val step: Int,
) : Coded {
    @SerialName("periodization")
    PERIODIZATION("periodization", 1),

    @SerialName("training_max")
    TRAINING_MAX("training_max", 2),

    @SerialName("legacy_template")
    LEGACY_TEMPLATE("legacy_template", 3),

    @SerialName("slot")
    SLOT("slot", 4),

    @SerialName("injury")
    INJURY("injury", 5),

    @SerialName("specialization")
    SPECIALIZATION("specialization", 6),

    @SerialName("recovery")
    RECOVERY("recovery", 7),

    @SerialName("readiness")
    READINESS("readiness", 8),

    @SerialName("budget")
    BUDGET("budget", 8),

    @SerialName("progression")
    PROGRESSION("progression", 8),

    @SerialName("validator")
    VALIDATOR("validator", 9),

    @SerialName("rounding")
    ROUNDING("rounding", 10),

    @SerialName("snapshot")
    SNAPSHOT("snapshot", 11),
}

/** Opseg na koji izmena deluje (TECH 4.7); finija meta (stavka, blok) je u `ItemRef`. */
@Serializable
enum class Scope(
    override val code: String,
) : Coded {
    @SerialName("session")
    SESSION("session"),

    @SerialName("week")
    WEEK("week"),

    @SerialName("cycle")
    CYCLE("cycle"),

    @SerialName("macrocycle")
    MACROCYCLE("macrocycle"),
}

/** Pravilo iz kog izmena potice: konfiguracija + kljuc pravila, npr. `injury.L0.pullCap`. */
@Serializable
data class RuleRef(
    val ruleConfigId: String,
    val key: String,
)

/**
 * Meta izmene: dan, blok i stavka po indeksu u danu (null = ceo dan / nedelja). `exercise` je opciona
 * kontrola da se indeks odnosi na ocekivanu vezbu.
 */
@Serializable
data class ItemRef(
    val date: LocalDate? = null,
    val weekIndex: Int? = null,
    val blockIndex: Int? = null,
    val itemIndex: Int? = null,
    /** Indeks serije u stavci (null = cela stavka). */
    val setIndex: Int? = null,
    val exercise: ExerciseCode? = null,
)

/**
 * Doza pre ili posle izmene. Polja koja dimenzija ne koristi su null (ponavljanja, serije, procenat, pauza i
 * RIR su odvojene dimenzije, TECH 4.5). Procenat je razlomak baze (0.7 = 70%).
 */
@Serializable
data class Dose(
    val sets: Int? = null,
    val reps: Int? = null,
    val repsScheme: List<Int>? = null,
    val durationSec: Int? = null,
    val pct: Double? = null,
    val restSec: Int? = null,
    val rir: Int? = null,
    /** Spoljasnje opterecenje u gramima (DB `loadG`). */
    val loadG: Int? = null,
    /** Vezba na koju se doza odnosi (npr. kod zamene ili promene varijante). */
    val exercise: ExerciseCode? = null,
    val supportHeightCm: Int? = null,
)

/** Jedna izmena u pipeline-u (TECH 4.7). Redosled (`seq`) je deterministican (AT26). */
@Serializable
data class Modification(
    val seq: Int,
    val stage: PipelineStage,
    val reason: ReasonCode,
    val source: RuleRef,
    val target: ItemRef,
    val before: Dose? = null,
    val after: Dose? = null,
    val scope: Scope,
    val requiresConfirmation: Boolean,
    /** Vrsta izmene za `plan_adjustment.action` (DB). */
    val action: AdjustmentAction,
    /** Ko je napravio izmenu (`plan_adjustment.change_source`); pipeline je `engine`. */
    val changeSource: ChangeSource = ChangeSource.ENGINE,
    /** Argumenti za srpski tekst u `:app` (`format/ReasonText.kt`). */
    val args: Map<String, String> = emptyMap(),
)
