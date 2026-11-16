@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.week

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.specialization.SpecializationInput
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `buildWeek` (PRD F15, pipeline koraci 3-11). Stub (T009); T074 ga implementira i sme da doda polja.

@Serializable
data class WeekInput(
    /** Legacy ulaz ciklusa (korak 3: sablon, raspored, testovi, lakat faze). */
    val cycle: CycleInput,
    /** Indeks nedelje ciklusa (1 = test nedelja). */
    val weekIndex: Int,
    val weekStart: LocalDate,
    /** Training max po bazi (F19.2); adaptivni plan racuna od njega umesto od MAX-a. */
    val trainingMaxes: Map<TestCode, Int> = emptyMap(),
    val safety: SafetyConstraints? = null,
    val specialization: SpecializationInput? = null,
    /** Aktivna prelazna faza te nedelje (korak 7). */
    val recovery: RecoveryPhaseType? = null,
)

/** Baseline doza jednog mikrociklusa, vec proverena validatorom. */
@Serializable
data class WeekPlan(
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val days: List<DraftDay>,
    val omitted: List<OmittedDay> = emptyList(),
    /** Sve izmene koraka 4-10, redom (`seq`). */
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
)
