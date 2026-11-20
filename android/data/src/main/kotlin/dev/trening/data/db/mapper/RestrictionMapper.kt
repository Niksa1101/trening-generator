package dev.trening.data.db.mapper

import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.Coded
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.fromCode
import java.time.Instant
import java.time.LocalDate

/**
 * `user_restriction` red u ograničenje engine-a (DB 3.1): `target_code` je kod vežbe (`forbid_exercise` i
 * `limit_*`), porodice (`forbid_family`) ili obrasca (`forbid_pattern`); `forbid_hang` nema cilj. Nepoznat kod
 * baca `IllegalArgumentException` (katalog je u engine-u, ne u bazi). `reason` je null: korisnička ograničenja
 * nemaju kod razloga, a datumi, regija i napomena ostaju u entitetu.
 */
fun UserRestrictionEntity.toRestriction(): Restriction =
    when (kind) {
        RestrictionKind.FORBID_EXERCISE -> Restriction(kind, exercise = target<ExerciseCode>())
        RestrictionKind.FORBID_FAMILY -> Restriction(kind, family = target<ExerciseFamily>())
        RestrictionKind.FORBID_PATTERN -> Restriction(kind, pattern = target<Pattern>())
        RestrictionKind.FORBID_HANG -> Restriction(kind)
        RestrictionKind.LIMIT_REPS_PER_SET, RestrictionKind.LIMIT_TOTAL_PER_SESSION ->
            Restriction(
                kind,
                exercise = target<ExerciseCode>(),
                limit = requireNotNull(limitValue) { "${kind.code} bez limit_value" },
            )
    }

/** Ograničenje engine-a u red za upis; [activeFrom] je prvi dan važenja, [activeTo] null znači da još važi. */
fun Restriction.toEntity(
    activeFrom: LocalDate,
    createdAt: Instant,
    activeTo: LocalDate? = null,
    region: BodyRegion? = null,
    injuryStateId: Long? = null,
    note: String? = null,
): UserRestrictionEntity {
    val target: String? =
        when (kind) {
            RestrictionKind.FORBID_EXERCISE,
            RestrictionKind.LIMIT_REPS_PER_SET,
            RestrictionKind.LIMIT_TOTAL_PER_SESSION,
            -> requireNotNull(exercise) { "${kind.code} traži vežbu" }.code
            RestrictionKind.FORBID_FAMILY -> requireNotNull(family) { "${kind.code} traži porodicu" }.code
            RestrictionKind.FORBID_PATTERN -> requireNotNull(pattern) { "${kind.code} traži obrazac" }.code
            RestrictionKind.FORBID_HANG -> null
        }
    val isLimit =
        kind == RestrictionKind.LIMIT_REPS_PER_SET || kind == RestrictionKind.LIMIT_TOTAL_PER_SESSION
    return UserRestrictionEntity(
        kind = kind,
        targetCode = target,
        limitValue = if (isLimit) requireNotNull(limit) { "${kind.code} traži limit" } else null,
        region = region,
        injuryStateId = injuryStateId,
        activeFrom = activeFrom,
        activeTo = activeTo,
        note = note,
        createdAt = createdAt,
    )
}

/** Tolerisana doza (DB `tolerated_reference`) u tip engine-a; varijanta i izvor ostaju u redu. */
fun ToleratedReferenceEntity.toToleratedVolume(): ToleratedVolume =
    ToleratedVolume(
        exercise =
            requireNotNull(
                fromCode<ExerciseCode>(exerciseCode),
            ) { "Nepoznata vežba u tolerisanoj dozi: $exerciseCode" },
        repsPerSet = repsPerSet,
        totalPerSession = totalPerSession,
    )

/** Tip engine-a u važeći red (`current_marker = 1`); izmenu postojeće doze radi `ProfileDao.replaceToleratedReference`. */
fun ToleratedVolume.toEntity(
    source: ToleratedSource,
    observedOn: LocalDate,
    createdAt: Instant,
    variantCode: String = "std",
    sourceSessionId: Long? = null,
    injuryStateId: Long? = null,
    contextNote: String? = null,
): ToleratedReferenceEntity =
    ToleratedReferenceEntity(
        exerciseCode = exercise.code,
        variantCode = variantCode,
        repsPerSet = repsPerSet,
        totalPerSession = totalPerSession,
        source = source,
        sourceSessionId = sourceSessionId,
        injuryStateId = injuryStateId,
        observedOn = observedOn,
        contextNote = contextNote,
        createdAt = createdAt,
    )

private inline fun <reified E> UserRestrictionEntity.target(): E where E : Enum<E>, E : Coded {
    val code = requireNotNull(targetCode) { "${kind.code} bez target_code" }
    return requireNotNull(fromCode<E>(code)) { "Nepoznat kod u ograničenju ${kind.code}: $code" }
}
