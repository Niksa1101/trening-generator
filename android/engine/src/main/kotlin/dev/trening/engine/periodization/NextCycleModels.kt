@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.periodization

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.Schedule
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `recommendNextCycle` (PRD F14.3). Stub (T009); T042 ga implementira i sme da doda polja.

@Serializable
data class NextCycleInput(
    /** Prioriteti ciljeva u procentima (zbir 100). */
    val priorities: Map<Goal, Int>,
    /** Stvarno ostvarene razvojne nedelje po cilju (test, deload i odmor se ne racunaju). */
    val realizedDevelopmentWeeks: Map<Goal, Int>,
    /** Preostale planirane razvojne nedelje makrociklusa. */
    val prospectiveDevelopmentWeeks: Int,
    val lastGoal: Goal? = null,
    val equipment: List<EquipmentKind>,
    val schedule: Schedule,
    val elbowMode: Boolean,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    /** Okvirni kraj makrociklusa ili ciljni datum testa. */
    val targetDate: LocalDate? = null,
)

/** Kandidat za sledeci ciklus sa deficitom i razlozima (ako nije dozvoljen). */
@Serializable
data class CycleCandidate(
    val goal: Goal,
    val templateVersion: String,
    /** `priority x (realized + prospective) - realized` (nedelje). */
    val deficit: Double,
    val allowed: Boolean,
    val blockedBy: List<ReasonCode> = emptyList(),
    /** Realan kraj ako kandidat ne staje u preostalo vreme. */
    val expectedEnd: LocalDate? = null,
)

@Serializable
data class CycleRecommendation(
    /** Jedna preporuka; null kad nijedan challenge nije bezbedan pa se predlaze `bridge`. */
    val recommended: CycleCandidate? = null,
    val bridge: Boolean = false,
    val alternatives: List<CycleCandidate> = emptyList(),
    /** Obrazlozenje kao kodovi (tekst u `:app`). */
    val reasons: List<ReasonCode> = emptyList(),
    val stamp: EngineStamp,
)
