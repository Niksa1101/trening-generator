package dev.trening.app.feature.podesavanja.trening

import dev.trening.app.feature.wizard.DumbbellEntry
import dev.trening.app.feature.wizard.EquipmentAnswers
import dev.trening.app.feature.wizard.EquipmentLimits
import dev.trening.app.feature.wizard.GoalsAnswers
import dev.trening.app.feature.wizard.Limitation
import dev.trening.app.feature.wizard.ScheduleCheck
import dev.trening.app.feature.wizard.StateAnswers
import dev.trening.app.feature.wizard.ToleratedEntry
import dev.trening.app.feature.wizard.ToleratedExercises
import dev.trening.app.feature.wizard.WizardPayload
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.mapper.GoalPriorities
import dev.trening.data.db.mapper.toRestriction
import dev.trening.data.repo.EquipmentSpec
import dev.trening.data.repo.SettingsChange
import dev.trening.data.repo.TrainingSettings
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import dev.trening.engine.rules.RuleOverrides

// Podešavanja treninga (T081, PRD F11): sačuvano stanje → nacrt ekrana → izmena za `TrainingSettingsRepository`.
// Ekrani koriste iste korake kao wizard (D188, D181), pa je nacrt `WizardPayload`; ništa se ne upisuje pre potvrde.

/** Podekran podešavanja treninga. */
internal enum class TrainingSettingsKind {
    RASPORED,
    OPREMA,
    PRIORITETI,
    STANJE,
    TOLERISANO,
    REHAB,
    NAPREDNO,
}

/** Sve vrednosti koje ekrani menjaju; [others] su korisnička ograničenja koja ekran ne prikazuje (ostaju). */
internal data class TrainingSettingsDraft(
    val payload: WizardPayload = WizardPayload(),
    val fixed: FixedItemSettings = DEFAULT_FIXED_ITEMS,
    val overrides: Map<RuleOverrideKey, Double> = emptyMap(),
    val others: List<Restriction> = emptyList(),
)

internal object TrainingSettingsDrafts {
    /** Nacrt iz sačuvanih podešavanja. */
    fun from(
        settings: TrainingSettings,
        config: RuleConfig = RuleConfigs.current,
    ): TrainingSettingsDraft {
        val profile = settings.profile
        val managed =
            settings.restrictions
                .filter { it.injuryStateId == null }
                .mapNotNull { runCatching { it.toRestriction() }.getOrNull() }
        val limitations = Limitation.entries.filter { it.toRestriction() in managed }.toSet()
        val others = managed.filter { restriction -> limitations.none { it.toRestriction() == restriction } }
        val state =
            StateAnswers(
                limitations = limitations,
                medicalRestriction = profile.medicalTrainingRestriction,
                elbowInjury = settings.elbowMode,
                hashimoto = profile.hashimoto,
                thyroidStatus = profile.thyroidStatus,
            )
        val tolerated =
            ToleratedExercises.all.mapNotNull { code ->
                settings.tolerated.firstOrNull { it.exercise == code }?.let {
                    ToleratedEntry(code, it.repsPerSet ?: 0, it.totalPerSession ?: 0)
                }
            }
        val priorities =
            mapOf(
                Goal.MAX to profile.priorities.maxPct,
                Goal.IZDRZLJIVOST to profile.priorities.izdrzljivostPct,
                Goal.IZGLED to profile.priorities.izgledPct,
            )
        val goals =
            GoalsAnswers(
                answers =
                    mapOf(
                        Goal.MAX to profile.goalAnswers.max,
                        Goal.IZDRZLJIVOST to profile.goalAnswers.izdrzljivost,
                        Goal.IZGLED to profile.goalAnswers.izgled,
                    ),
                mostImportant = profile.priorityTiebreakGoal,
            )
        val effective = runCatching { profile.ruleOverrides.applyTo(config) }.getOrDefault(config)
        return TrainingSettingsDraft(
            payload =
                WizardPayload(
                    goals = goals,
                    priorityEdits = priorities,
                    state = state,
                    tolerated = tolerated,
                    equipment = equipment(settings.equipment),
                    schedule = profile.schedule,
                ),
            fixed =
                FixedItemSettings(profile.rehabEnabled, profile.rehabText, profile.prehabEnabled, profile.prehabText),
            overrides = RuleOverrideKey.entries.associateWith { it.valueIn(effective) },
            others = others,
        )
    }

    /** Dostupna oprema u odgovore koraka opreme (D188). */
    fun equipment(items: List<EquipmentItemEntity>): EquipmentAnswers =
        EquipmentAnswers(
            pullupBar = items.any { it.kind == EquipmentKind.PULLUP_BAR },
            dipBars = items.any { it.kind == EquipmentKind.DIP_BARS },
            lowBarHeightCm =
                items
                    .firstOrNull { it.kind == EquipmentKind.LOW_BAR }
                    ?.let { it.heightCm ?: EquipmentLimits.LOW_BAR_DEFAULT_CM },
            dumbbells =
                items
                    .filter { it.kind == EquipmentKind.DUMBBELL }
                    .mapNotNull { item -> item.loadG?.let { DumbbellEntry(it, item.quantity) } }
                    .distinctBy { it.loadGrams }
                    .sortedBy { it.loadGrams },
            bands =
                items
                    .filter { it.kind == EquipmentKind.BAND }
                    .sortedWith(compareBy({ it.resistanceRank ?: Int.MAX_VALUE }, { it.id }))
                    .mapIndexed { index, item -> item.label ?: "Guma ${index + 1}" },
            supportHeightsCm =
                items
                    .filter { it.kind == EquipmentKind.SUPPORT }
                    .mapNotNull { it.heightCm }
                    .distinct()
                    .sorted(),
        )

    /** Izmena za [kind]; `null` kad nacrt nije ispravan (npr. raspored ima problem, pragovi van opsega). */
    fun change(
        kind: TrainingSettingsKind,
        draft: TrainingSettingsDraft,
        config: RuleConfig = RuleConfigs.current,
    ): SettingsChange? {
        val payload = draft.payload
        return when (kind) {
            TrainingSettingsKind.RASPORED ->
                SettingsChange
                    .Raspored(payload.resolvedSchedule)
                    .takeIf { ScheduleCheck.problems(payload.schedule, payload.state.elbowInjury).isEmpty() }
            TrainingSettingsKind.OPREMA ->
                SettingsChange.Oprema(
                    payload.equipmentItems.map {
                        EquipmentSpec(it.kind, it.label, it.loadG, it.quantity, it.heightCm, it.resistanceRank)
                    },
                )
            TrainingSettingsKind.PRIORITETI -> {
                val p = payload.priorities
                SettingsChange.Prioriteti(
                    GoalPriorities(p[Goal.MAX] ?: 0, p[Goal.IZDRZLJIVOST] ?: 0, p[Goal.IZGLED] ?: 0),
                )
            }
            TrainingSettingsKind.STANJE ->
                SettingsChange.Stanje(
                    restrictions =
                        payload.state.limitations
                            .sortedBy { it.ordinal }
                            .map { it.toRestriction() } + draft.others,
                    medicalRestriction = payload.state.medicalRestriction,
                    hashimoto = payload.state.hashimoto,
                    thyroidStatus = payload.state.thyroidStatus.takeIf { payload.state.hashimoto },
                )
            TrainingSettingsKind.TOLERISANO -> {
                val managed = ToleratedExercises.available(payload.state).toSet()
                SettingsChange.Tolerisano(
                    managed = managed,
                    volumes =
                        payload.tolerated
                            .filter { it.exercise in managed && (it.repsPerSet > 0 || it.totalPerSession > 0) }
                            .map {
                                ToleratedVolume(
                                    it.exercise,
                                    it.repsPerSet.takeIf { reps -> reps > 0 },
                                    it.totalPerSession.takeIf { total -> total > 0 },
                                )
                            },
                )
            }
            TrainingSettingsKind.REHAB ->
                draft.fixed
                    .let { it.copy(rehabText = it.rehabText.trim(), prehabText = it.prehabText.trim()) }
                    .takeIf { textValid(it.rehabText) && textValid(it.prehabText) }
                    ?.let { SettingsChange.RehabPrehab(it) }
            TrainingSettingsKind.NAPREDNO -> overrides(draft.overrides, config)?.let { SettingsChange.Pragovi(it) }
        }
    }

    /** Pragovi kroz `RuleOverrides.of`: van opsega ili min > max daje `null` (AT11: hard stop nema ključ). */
    fun overrides(
        values: Map<RuleOverrideKey, Double>,
        config: RuleConfig = RuleConfigs.current,
    ): RuleOverrides? =
        try {
            RuleOverrides.of(values.mapKeys { it.key.code }, config)
        } catch (invalid: EngineException) {
            null
        }

    fun textValid(text: String): Boolean = text.trim().length in 1..TEXT_MAX

    const val TEXT_MAX = 200
}

/** Objašnjenje uz predlog revizije (`plan_version.explanation`, srpski). */
internal object TrainingSettingsText {
    fun explanation(change: SettingsChange): String? =
        when (change) {
            is SettingsChange.Oprema ->
                "Promenjena je oprema u podešavanjima: vežbe za koje više nema opreme izlaze iz budućih treninga."
            is SettingsChange.Stanje ->
                "Promenjena su ograničenja u podešavanjima: zabranjene vežbe izlaze iz budućih treninga."
            is SettingsChange.Tolerisano ->
                "Promenjena je tolerisana doza u podešavanjima: buduće doze ne prelaze novu referencu."
            is SettingsChange.RehabPrehab ->
                "Promenjen je rehab ili prehab u podešavanjima: budući treninzi dobijaju novi tekst."
            is SettingsChange.Raspored, is SettingsChange.Prioriteti, is SettingsChange.Pragovi -> null
        }
}
