package dev.trening.data.repo

import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.db.mapper.GoalPriorities
import dev.trening.data.db.mapper.TrainingProfile
import dev.trening.data.revision.RevisionDiff
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.settings.SettingsRules
import java.time.LocalDate

// Podešavanja treninga (T081, PRD F11): šta je sačuvano, šta korisnik menja i kakve su posledice po plan.

/** Sve što ekrani podešavanja treninga prikazuju; `null` iz [TrainingSettingsRepository.load] znači da profila nema. */
data class TrainingSettings(
    val profile: TrainingProfile,
    /** `training_profile.version` u trenutku čitanja. */
    val profileVersion: Int,
    /** Dostupna oprema (nije izbačena). */
    val equipment: List<EquipmentItemEntity>,
    /** Ograničenja koja važe danas, i ona iz povrede. */
    val restrictions: List<UserRestrictionEntity>,
    /** Važeće tolerisane doze (varijanta `std`). */
    val tolerated: List<ToleratedVolume>,
    val elbowMode: Boolean,
    /** Planiran kraj aktivnog ciklusa (raspored i prioriteti važe posle njega). */
    val activeCycleEnd: LocalDate?,
)

/** Jedan red `equipment_item` posle izmene (kolone iz DB 3.1). */
data class EquipmentSpec(
    val kind: EquipmentKind,
    val label: String? = null,
    val loadG: Int? = null,
    val quantity: Int = 1,
    val heightCm: Int? = null,
    val resistanceRank: Int? = null,
)

/** Jedna izmena sa jednog ekrana podešavanja. */
sealed interface SettingsChange {
    /** Važi za sledeći ciklus; aktivni ciklus zadržava svoj raspored (PRD F11). */
    data class Raspored(
        val schedule: Schedule,
    ) : SettingsChange

    /** Važi za izbor sledećih ciklusa makrociklusa. */
    data class Prioriteti(
        val priorities: GoalPriorities,
    ) : SettingsChange

    data class Oprema(
        val items: List<EquipmentSpec>,
    ) : SettingsChange

    /**
     * Korisnička ograničenja (bez onih iz povrede, koja ostaju) i kontekst zdravlja. Hashimoto je samo kontekst
     * (PRD F13.3) i ne ulazi u račun.
     */
    data class Stanje(
        val restrictions: List<Restriction>,
        val medicalRestriction: Boolean,
        val hashimoto: Boolean,
        val thyroidStatus: ThyroidStatus?,
    ) : SettingsChange

    /** Doze za vežbe iz [managed]; vežba iz [managed] bez doze se briše (postaje zamenjena). */
    data class Tolerisano(
        val managed: Set<ExerciseCode>,
        val volumes: List<ToleratedVolume>,
    ) : SettingsChange

    data class RehabPrehab(
        val settings: FixedItemSettings,
    ) : SettingsChange

    /** Pragovi heuristika; [overrides] su već provereni u opsegu (`RuleOverrides.of`). */
    data class Pragovi(
        val overrides: RuleOverrides,
    ) : SettingsChange
}

/** Šta izmena znači za plan (pregled posledica, PRD F11). */
sealed interface SettingsConsequence {
    /** Raspored ili prioriteti: tekući ciklus se ne menja, važi od sledećeg ciklusa. */
    data class NextCycle(
        val activeCycleEnd: LocalDate?,
    ) : SettingsConsequence

    /** Pragovi: važe za sledeće procene (check-in, trend, sledeći plan); sačuvan plan se ne menja. */
    data object FutureEvaluations : SettingsConsequence

    /** Nema plana koji bi se menjao (nema ciklusa u treningu, osnovnog plana ili dana koji smeju da se menjaju). */
    data object NoPlan : SettingsConsequence

    /** Plan ostaje isti: izmena ne pogađa buduće stavke ili ih čini blažim (važi od sledećeg računanja plana). */
    data object NoPlanChange : SettingsConsequence

    /** Budući dani od [from] se menjaju; potvrda pravi reviziju plana (T059). */
    data class Revision(
        val from: LocalDate,
        val changedDates: List<LocalDate>,
        val diff: RevisionDiff,
        val removedItems: Int,
    ) : SettingsConsequence
}

/** Pregled jedne izmene; [before] su podešavanja koja sačuvan plan već poštuje (ponovno računanje ih koristi). */
data class SettingsPreview(
    val change: SettingsChange,
    val before: SettingsRules,
    val consequence: SettingsConsequence,
    /** Vrste opreme koje izmena uklanja (računa se pre upisa, pa važi i za ponovno računanje). */
    val removedEquipment: List<EquipmentKind> = emptyList(),
    internal val profileVersion: Int? = null,
    internal val equipment: List<EquipmentItemEntity> = emptyList(),
    internal val cycleVersion: Int? = null,
    internal val revisionInputsHash: String? = null,
)

sealed interface SettingsApplyResult {
    /** Sačuvano; plan se ne menja. */
    data object Saved : SettingsApplyResult

    /** Podešavanje i potvrđena revizija su sačuvani zajedno. */
    data class Revised(
        val planVersionId: Long,
        val from: LocalDate,
    ) : SettingsApplyResult

    /** Profil ili ciklus se u međuvremenu promenio; ništa nije upisano. */
    data object Stale : SettingsApplyResult

    /** Vrednost ne prolazi proveru (raspored, prioriteti, tekst); ništa nije upisano. */
    data class Invalid(
        val reason: String,
    ) : SettingsApplyResult
}
