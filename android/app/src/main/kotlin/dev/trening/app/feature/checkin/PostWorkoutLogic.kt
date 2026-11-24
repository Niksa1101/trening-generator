package dev.trening.app.feature.checkin

import dev.trening.data.repo.PainSpec
import dev.trening.data.repo.PostPain
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutSetup
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason

// Čista logika forme unosa posle treninga (T076): stanje odgovora, šta još fali i pretvaranje u unos za upis.
// Nema Compose-a ni baze, pa je pokrivena običnim testovima.

/** Razlozi koji se nude za nezabeležene serije (F5.2); bezbednosni razlog ima svoj tok. */
internal val SKIP_REASONS =
    listOf(SkipReason.TIME, SkipReason.EQUIPMENT, SkipReason.FATIGUE, SkipReason.PAIN, SkipReason.OTHER)

internal val RPE_RANGE = 1..10
internal val RIR_RANGE = 0..5
internal val DURATION_RANGE = 5..180
internal const val DURATION_STEP = 5
internal const val DEFAULT_DURATION = 45

internal enum class PostMissing { RPE, SKIP_REASON, PAIN }

/** Ono što je korisnik do sada odgovorio. `null` je neodgovoreno. */
internal data class PostWorkoutDraft(
    val rpe: Int? = null,
    /** `null` = korisnik nije menjao; važi predloženo trajanje sesije ako postoji. */
    val duration: Int? = null,
    val rir: Map<Long, Int> = emptyMap(),
    val emomOk: Boolean? = null,
    val painOn: Boolean = false,
    val pain: Map<PainKey, Int> = emptyMap(),
    val side: Side = Side.OBE,
    val skipReason: SkipReason? = null,
)

internal fun PostWorkoutDraft.shownDuration(setup: PostWorkoutSetup): Int =
    (duration ?: setup.suggestedDurationMin ?: DEFAULT_DURATION).coerceIn(DURATION_RANGE)

/** Bol koji se šalje: obavezne regije (aktivna povreda) uvek, ostale samo kad je bol uključen. */
private fun PostWorkoutDraft.activePain(specs: List<PainSpec>): List<PostPain> =
    specs
        .filter { it.required || painOn }
        .mapNotNull { spec ->
            pain[spec.key()]?.let { PostPain(spec.region, spec.location, it, sideFor(spec)) }
        }

private fun PostWorkoutDraft.sideFor(spec: PainSpec): Side = if (spec.region == BodyRegion.ELBOW) side else Side.OBE

internal fun PostWorkoutDraft.missing(setup: PostWorkoutSetup): List<PostMissing> =
    buildList {
        if (rpe == null) add(PostMissing.RPE)
        if (setup.unrecordedSets > 0 && skipReason == null) add(PostMissing.SKIP_REASON)
        if (setup.pain.any { it.required && pain[it.key()] == null }) add(PostMissing.PAIN)
    }

internal fun PostWorkoutDraft.toAnswers(setup: PostWorkoutSetup): PostWorkoutAnswers =
    PostWorkoutAnswers(
        sessionRpe = checkNotNull(rpe),
        durationMin = (duration ?: setup.suggestedDurationMin)?.coerceIn(DURATION_RANGE),
        rir = rir.filterKeys { id -> setup.rirQuestions.any { it.planItemId == id } },
        emomTechniqueOk = emomOk.takeIf { setup.hasEmom },
        pain = activePain(setup.pain),
        skipReason = skipReason.takeIf { setup.unrecordedSets > 0 },
    )

/** Popunjava formu iz već sačuvanih odgovora (ponovno otvaranje ekrana). */
internal fun PostWorkoutAnswers.toDraft(setup: PostWorkoutSetup): PostWorkoutDraft {
    val painMap = pain.associate { PainKey(it.region, it.location) to it.score }
    val optional = setup.pain.filter { !it.required }.any { (painMap[it.key()] ?: 0) > 0 }
    return PostWorkoutDraft(
        rpe = sessionRpe,
        duration = durationMin,
        rir = rir,
        emomOk = emomTechniqueOk,
        painOn = optional,
        pain = painMap,
        side = pain.firstOrNull { it.region == BodyRegion.ELBOW }?.side ?: Side.OBE,
        skipReason = skipReason,
    )
}
