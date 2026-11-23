@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Nacrt plana koji putuje kroz v2 pipeline (TECH 4.5, koraci 3-10). Zajednicki ugovor za `week/`,
// `specialization/`, `readiness/` i `validation/`; polja se samo dodaju (sa podrazumevanom vrednoscu).

/** Jedan dan nacrta: legacy blokovi (korak 3) posle izmena dosadasnjih koraka. */
@Serializable
data class DraftDay(
    val date: LocalDate,
    val weekIndex: Int,
    val weekKind: WeekKind,
    val dayType: DayType,
    /** Uloga dana (PRD F15.1); null dok je slot mapper (T029) ne dodeli. */
    val role: TrainingDayRole? = null,
    val templateWeek: Int? = null,
    val templateDay: Int? = null,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    val blocks: List<GeneratedBlock>,
    val title: String? = null,
    val notes: String? = null,
)

/** Nacrt jednog mikrociklusa (ulaz i izlaz koraka 6, `applySpecialization`). */
@Serializable
data class WeekDraft(
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val days: List<DraftDay>,
    /** Izmene dosadasnjih koraka, redom (`Modification.seq`). */
    val modifications: List<Modification> = emptyList(),
)

/** Nacrt koji proverava finalni validator (`validatePlan`): nedelja ili jedan dan (session snapshot). */
@Serializable
data class PlanDraft(
    val days: List<DraftDay>,
    val modifications: List<Modification> = emptyList(),
)
