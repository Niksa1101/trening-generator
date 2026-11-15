package dev.trening.engine.model

// Zajednicki ugovori blokova (D105): `BlockModifiers`, `IDENTITY_MODIFIERS`, `PctQuery`, `ExpandContext`.
// Raspored, lakat i ABS/HIIT importuju samo ove tipove, pa se mogu portovati pre samih blokova (T020).
// Implementacije (`expandBlock`, `slotModifiers`, `elbowBlockModifiers`) su u svojim paketima.

/** Upit za korak 6 (I plafon): jedna stavka bloka pre ceil-a. */
data class PctQuery(
    val blockKind: BlockKind,
    val exercise: ExerciseCode,
    val pattern: Pattern?,
    val base: TestCode?,
    val pct: Pct,
)

/** Upit za korake 7 i 9 (V, pauze): ceo blok. */
data class VolumeQuery(
    val blockKind: BlockKind,
    val patterns: List<Pattern>,
    val exercises: List<ExerciseCode>,
)

/** Upit za korak 10 (zamena): samo vrsta bloka. */
data class SubstituteQuery(
    val blockKind: BlockKind,
)

/** Stavka posle koraka 5-6, pre ceil-a. Zamena (korak 10) je menja. */
data class DraftItem(
    val exercise: ExerciseCode,
    val base: TestCode?,
    /** Iz sablona (pre plafona). */
    val plannedPct: Pct?,
    /** Posle plafona (i eventualnog faktora zamene). */
    val pct: Pct?,
    /** "x MAX". */
    val max: Boolean,
    val fixedReps: Int?,
    val durationSec: Int?,
    val perLeg: Boolean,
    /** Za seme: mnozi stepenike (1 = bez promene). */
    val schemeFactor: Double,
    val substitutedFrom: ExerciseCode?,
    val note: String?,
)

/** Hook-ovi za lakat rezim i pred-teski slot, svi popunjeni (identitet ako se ne menjaju). */
class BlockModifiers(
    /** Korak 6: I plafon -> min(%, plafon). */
    val capPct: (PctQuery) -> Pct = { it.pct },
    /** Korak 7: V -> broj serija / krugova / rundi. */
    val sets: (Int, VolumeQuery) -> Int = { n, _ -> n },
    /** Korak 7: V -> vrh piramide/lestvice (x sqrt(V)). */
    val peak: (Double, VolumeQuery) -> Double = { p, _ -> p },
    /** Korak 9: faktor pauze (i EMOM intervala). */
    val restFactor: (VolumeQuery) -> Double = { 1.0 },
    /** Korak 10: zamena vezbe (13.5) i P faza (13.6). */
    val substitute: (DraftItem, SubstituteQuery) -> DraftItem = { item, _ -> item },
)

/** Bez ikakvih izmena (TS `IDENTITY_MODIFIERS`). */
val IDENTITY_MODIFIERS: BlockModifiers = BlockModifiers()

/**
 * Delimicni modifikatori (TS `Partial<BlockModifiers>`): `null` = hook nije zadat. Raspored i lakat
 * daju delimicne skupove, a `compose` ih spaja (`schedule/`). Pri prosirenju bloka `resolve` popunjava
 * nezadate hook-ove identitetom.
 */
class PartialModifiers(
    val capPct: ((PctQuery) -> Pct)? = null,
    val sets: ((Int, VolumeQuery) -> Int)? = null,
    val peak: ((Double, VolumeQuery) -> Double)? = null,
    val restFactor: ((VolumeQuery) -> Double)? = null,
    val substitute: ((DraftItem, SubstituteQuery) -> DraftItem)? = null,
) {
    /** Zadati hook-ovi preko identiteta (TS `{ ...IDENTITY_MODIFIERS, ...partial }`). */
    fun resolve(): BlockModifiers =
        BlockModifiers(
            capPct = capPct ?: IDENTITY_MODIFIERS.capPct,
            sets = sets ?: IDENTITY_MODIFIERS.sets,
            peak = peak ?: IDENTITY_MODIFIERS.peak,
            restFactor = restFactor ?: IDENTITY_MODIFIERS.restFactor,
            substitute = substitute ?: IDENTITY_MODIFIERS.substitute,
        )

    companion object {
        /** `{}` iz TS-a: nijedan hook. */
        val NONE: PartialModifiers = PartialModifiers()
    }
}

/** Kontekst proširenja bloka (TS `ExpandContext`). */
data class ExpandContext(
    val template: TemplateId? = null,
    /** `plan_block.position`; podrazumevano 0. */
    val position: Int? = null,
    val modifiers: PartialModifiers = PartialModifiers.NONE,
)
