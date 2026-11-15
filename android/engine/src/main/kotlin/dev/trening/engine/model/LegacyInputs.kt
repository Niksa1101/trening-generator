package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Ulazi i izlazi legacy generatora (generate.ts, bases.ts `TestInput`, elbow-policy.ts). Ulazni modeli
// nemaju podrazumevane vrednosti: opciono je `T? = null`, pa se izostavljeno polje ne upisuje u JSON
// i hes legacy ulaza (`inputsHash`) ostaje isti kao u TS-u (TECH 4.3).

/** Rezultat jednog testa iz test nedelje (TS `TestInput`). */
@Serializable
data class TestInput(
    val code: TestCode,
    /** Upisani rezultat; `null` = nije testirano. */
    val value: Int? = null,
    /** Oznaka gume (PRD F2.4). */
    val band: String? = null,
    /** Prenet iz retesta prethodnog ciklusa: vrednost je vec efektivna (DB `prenet`). */
    val carried: Boolean? = null,
)

/** PRD F3.5, F9, F11 (DB `user_settings`). */
@Serializable
data class FixedItemSettings(
    val rehabEnabled: Boolean,
    val rehabText: String,
    val prehabEnabled: Boolean,
    val prehabText: String,
)

/** Podrazumevana podesavanja fiksnih stavki (TS `DEFAULT_FIXED_ITEMS`). */
val DEFAULT_FIXED_ITEMS: FixedItemSettings =
    FixedItemSettings(
        rehabEnabled = true,
        rehabText = "Rehab podlaktice",
        prehabEnabled = true,
        prehabText = "Prehab ramena",
    )

/** PRD F7.4: tolerisani (bezbolni) volumen po vezbi. */
@Serializable
data class ToleratedVolume(
    val exercise: ExerciseCode,
    val repsPerSet: Int? = null,
    val totalPerSession: Int? = null,
)

/** Lakat i propadanje faze jedne nedelje (TS `ElbowPhases`). */
@Serializable
data class ElbowPhases(
    val elbow: ElbowPhase,
    val dips: DipsPhase,
)

/** PRD F7.2 / D5: lakat rezim krece od L0 i P0. */
val DEFAULT_START_PHASES: ElbowPhases = ElbowPhases(elbow = ElbowPhase.L0, dips = DipsPhase.P0)

/** Potvrdjena promena faze (DB `phase_decision`), vazi od `effectiveFrom` (ukljucivo). TS: `kind` = "L" | "P". */
@Serializable
sealed interface PhaseHistoryEntry {
    val effectiveFrom: String

    @Serializable
    @SerialName("L")
    data class Elbow(
        val phase: ElbowPhase,
        override val effectiveFrom: String,
    ) : PhaseHistoryEntry

    @Serializable
    @SerialName("P")
    data class Dips(
        val phase: DipsPhase,
        override val effectiveFrom: String,
    ) : PhaseHistoryEntry
}

/** Ulaz generatora: cist podatak (kopira se u `cycle.inputs`, hesira se za `inputsHash`). */
@Serializable
data class CycleInput(
    val goal: Goal,
    /** Podrazumevano sablon iz cilja (`Templates.templateForGoal`). */
    val template: TemplateId? = null,
    val elbowMode: Boolean,
    /** Prvi dan test nedelje (`YYYY-MM-DD`). */
    val startDate: String,
    val schedule: Schedule,
    /** Rezultati test nedelje (korak 1: `resolveMaxes`). */
    val tests: List<TestInput>,
    /** Lakat: stari efektivni maxevi (ceil(0.8 x stari) za netestiranu vucu, Sistem 13.3). */
    val previousMaxes: Map<TestCode, Int>? = null,
    val settings: FixedItemSettings? = null,
    val tolerated: List<ToleratedVolume>? = null,
    /** Lakat: pocetne faze (F7.2; podrazumevano L0/P0). */
    val startPhases: ElbowPhases? = null,
    /** Sledeci cilj (retest: burpi samo za izdrzljivost); podrazumevano isti cilj (F3.3). */
    val nextGoal: Goal? = null,
    /** Redni broj ciklusa korisnika (1 = prvi; ABS/HIIT nivo F8.3). */
    val cycleOrdinal: Int,
)

/** Ulaz za dane test nedelje (upisuju se pri kreiranju ciklusa, DB 5.3). */
@Serializable
data class TestWeekInput(
    val goal: Goal,
    val elbowMode: Boolean,
    val startDate: String,
    val schedule: Schedule,
    val startPhases: ElbowPhases? = null,
)

@Serializable
data class TestWeekPlan(
    val engineVersion: String,
    val inputsHash: String,
    val days: List<GeneratedDay>,
    val endDate: String,
)
