@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.week

import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.recovery.ExecutedWeek
import dev.trening.engine.recovery.RecoveryDisposition
import dev.trening.engine.recovery.RecoveryPhase
import dev.trening.engine.specialization.SpecializationInput
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `buildWeek` (PRD F15, pipeline koraci 3-11).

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
    val phaseHistory: List<PhaseHistoryEntry> = emptyList(),
    val recoveryPhases: List<RecoveryPhase> = emptyList(),
    val actualWeeks: List<ExecutedWeek> = emptyList(),
    val previousWeekMissed: Boolean = false,
    val taperAllowed: Boolean = true,
    /** Pozicija u izvornom kalendaru (1 = test), kad je dodatna pauza/deload pomerila stvarni indeks. */
    val calendarWeekIndex: Int? = null,
    /** Planirani deload koji ujedno sluzi kao kontrolna nedelja lakta. */
    val elbowDeload: Boolean = false,
    /** `null` je legacy ulaz bez inventara. Prazna lista znači da nema opreme. */
    val equipment: List<EquipmentKind>? = null,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val datedRestrictions: List<DatedRestriction> = emptyList(),
)

/** Datumi važenja korisničkog ograničenja, uključujući oba kraja intervala. */
@Serializable
data class DatedRestriction(
    val restriction: Restriction,
    val from: LocalDate,
    val through: LocalDate? = null,
) {
    fun appliesOn(date: LocalDate): Boolean = from <= date && (through == null || date <= through)
}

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
    /** Baze koje je generator racunao kao TM, za snapshot i prikaz procenata. */
    val trainingMaxBases: Set<TestCode> = emptySet(),
    /** Kada prelazna doza nije bezbedno izracunljiva, izlaz nema trening dozu. */
    val recoveryDisposition: RecoveryDisposition? = null,
)
