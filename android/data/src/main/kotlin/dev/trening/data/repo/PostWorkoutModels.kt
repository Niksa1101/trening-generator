package dev.trening.data.repo

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason
import java.time.LocalDate

// Modeli unosa posle treninga (T076, PRD F5.5, F16.1). `:app` ih prikazuje i popunjava; engine tipovi
// (`PostWorkoutFacts`, `SessionTolerance`) ostaju unutar repozitorijuma.

/** Pitanje o RIR-u poslednje relevantne radne serije jedne glavne vežbe; [rir] je ranije sačuvan odgovor. */
data class RirQuestion(
    val exerciseCode: ExerciseCode,
    /** Stavka snapshot-a sesije koja nosi seriju. */
    val planItemId: Long,
    val setIndex: Int,
    val targetRir: Int?,
    val rir: Int?,
)

/** Bol posle treninga za jednu regiju (lakat po lokaciji i strani). */
data class PostPain(
    val region: BodyRegion,
    val location: PainLocation,
    val score: Int,
    val side: Side = Side.OBE,
)

/**
 * Odgovori korisnika. [sessionRpe] (1-10) je jedino obavezno polje. [rir] je po stavci snapshot-a (0-10),
 * [emomTechniqueOk] samo kad dan ima EMOM blok, [skipReason] samo kad dan ima nezabeležene serije.
 */
data class PostWorkoutAnswers(
    val sessionRpe: Int,
    val durationMin: Int? = null,
    val rir: Map<Long, Int> = emptyMap(),
    val emomTechniqueOk: Boolean? = null,
    val pain: List<PostPain> = emptyList(),
    val skipReason: SkipReason? = null,
)

/**
 * Sve što ekran traži pre prikaza: šta se pita za današnju sesiju i ranije sačuvani odgovori ([saved]).
 * [unrecordedSets] su serije dana koje nisu ni urađene ni preskočene (za njih je razlog obavezan).
 */
data class PostWorkoutSetup(
    val date: LocalDate,
    /** `null` kad za dan nema sesije. Unos je moguć samo za `completed` / `partial`. */
    val sessionStatus: SessionStatus?,
    val rirQuestions: List<RirQuestion>,
    val hasEmom: Boolean,
    val unrecordedSets: Int,
    val pain: List<PainSpec>,
    /** Trajanje iz `started_at` / `ended_at` (1-600 min), ako postoji. */
    val suggestedDurationMin: Int?,
    val saved: PostWorkoutAnswers?,
) {
    val open: Boolean get() = sessionStatus == SessionStatus.COMPLETED || sessionStatus == SessionStatus.PARTIAL
}

sealed interface PostWorkoutOutcome {
    /** Upisano; [reactive] kaže da li je trend napravio predlog za rasterećenje. */
    data class Saved(
        val setup: PostWorkoutSetup,
        val reactive: ReactiveResult,
    ) : PostWorkoutOutcome

    /** Sesija nije završena (ili je nema): ništa nije upisano. */
    data class NotFinished(
        val setup: PostWorkoutSetup,
    ) : PostWorkoutOutcome
}
