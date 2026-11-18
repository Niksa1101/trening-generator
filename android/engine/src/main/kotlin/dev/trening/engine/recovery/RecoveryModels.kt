@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.recovery

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.WeekDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

/** Plafoni faze su nezavisne dimenzije: pri spajanju minimumi i maksimumi se ne mnoze. */
@Serializable
data class RecoveryLimits(
    val volumeFraction: Double? = null,
    val maxSets: Int? = null,
    val maxRepsPerSet: Int? = null,
    val maxPct: Double? = null,
    val minRestSec: Int? = null,
    val minEmomIntervalSec: Int? = null,
    val forbiddenKinds: Set<BlockKind> = emptySet(),
)

/** Cist engine predlog; DB transakcija cuva `merged_into_id` i jednu verziju plana. */
@Serializable
data class RecoveryPhase(
    val id: String,
    val type: RecoveryPhaseType,
    val start: LocalDate,
    val end: LocalDate,
    val limits: RecoveryLimits = RecoveryLimits(),
    val elbowDeload: Boolean = false,
    val mergedIds: List<String> = emptyList(),
)

/** Stvarno izvedena nedelja, ne plan: pozivalac je oznacava reprezentativnom tek posle pregleda tolerancije. */
@Serializable
data class ExecutedWeek(
    val actual: WeekDraft,
    val completed: Boolean,
    val tolerated: Boolean,
    val representative: Boolean,
)

@Serializable
enum class RecoveryDisposition {
    APPLIED,
    NEEDS_TOLERATED_WEEK,
    POSTPONED,
}

/** `week == null` znaci da ovaj korak nema bezbedan nacrt za objavu. */
data class RecoveryOutcome(
    val week: WeekDraft?,
    val phase: RecoveryPhase?,
    val disposition: RecoveryDisposition,
    val modifications: List<Modification> = emptyList(),
)

/** Kurzor pokazuje sledecu nedelju sablona; prelazne nedelje ga ne pomeraju. */
@Serializable
data class TemplateCursor(
    val nextTemplateWeek: Int,
    val lastToleratedTemplateWeek: Int? = null,
    val developmentWeeksCompleted: Int = 0,
    val paused: Boolean = false,
)

@Serializable
enum class ResumeChoice { REPEAT_TOLERATED, MODIFIED_NEXT }
