@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.settings

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.Restriction
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Dose
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.FixedItemSettings
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Posledice podešavanja treninga na sačuvan plan (PRD F11, T081). Polazi se od važećih dana od `effective_from`
// (kao reaktivni deload, D209): ništa se ne generiše ponovo, a završni validator samo pooštrava. Isti dani prolaze
// kroz validator sa podešavanjima pre i posle izmene; menjaju se samo dani u kojima se ta dva prolaza razlikuju, pa
// izmena ne povlači nepovezane razlike. Ono što bi plan učinilo blažim (skinuto ograničenje, veća tolerisana doza,
// nova oprema, ponovo uključen rehab) važi od sledećeg računanja plana.

/** Podešavanja koja utiču na buduće stavke. */
@Serializable
data class SettingsRules(
    /** Sva korisnička ograničenja koja važe posle izmene (`user_restriction`). */
    val restrictions: List<Restriction> = emptyList(),
    /** Tolerisane doze posle izmene; koriste se samo u lakat režimu (PRD F7.4). */
    val tolerated: List<ToleratedVolume> = emptyList(),
    /** Oprema koja je ovom izmenom uklonjena; vežbe koje je traže izlaze iz budućih dana. */
    val removedEquipment: List<EquipmentKind> = emptyList(),
    val fixedItems: FixedItemSettings = DEFAULT_FIXED_ITEMS,
)

@Serializable
data class SettingsRevisionInput(
    /** `effective_from` revizije (DB 5.4). */
    val from: LocalDate,
    /** Važeći dani plana; uzimaju se oni od [from]. */
    val days: List<GeneratedDay>,
    val elbowMode: Boolean,
    /** Podešavanja pre izmene (ono što sačuvan plan već poštuje). */
    val before: SettingsRules,
    val after: SettingsRules,
)

/**
 * [days] su svi dani od `from` (nepromenjeni tačno kao u ulazu), [changedDates] dani koje izmena menja.
 * [roleOverrides] daje ulogu odmora danu koji je ostao bez rada (ISO datum).
 */
data class SettingsRevision(
    val days: List<GeneratedDay>,
    val changedDates: List<LocalDate>,
    val modifications: List<Modification>,
    val roleOverrides: Map<String, TrainingDayRole>,
    val stamp: EngineStamp,
) {
    val changed: Boolean get() = changedDates.isNotEmpty()
}

/** Posledice podešavanja [input] na buduće dane (čisto; isti ulaz, pravila i datum daju isti izlaz). */
fun reviseForSettings(
    input: SettingsRevisionInput,
    config: RuleConfig,
    on: LocalDate,
): SettingsRevision {
    val original =
        input.days
            .filter { LocalDate.parse(it.date) >= input.from }
            .sortedBy { it.date }
    val drafts = original.map { it.toDraft() }
    val previous = applyRules(drafts, input.before, input.elbowMode, config)
    val next = applyRules(drafts, input.after, input.elbowMode, config)
    val result = next.capped.days.map { it.asRestIfEmpty() }
    val changed =
        drafts.indices
            .filter { index ->
                next.targeted.days[index] != previous.targeted.days[index] ||
                    result[index] != previous.capped.days[index].asRestIfEmpty()
            }.map { drafts[it].date }
            .toSet()
    val roles =
        result
            .zip(next.capped.days)
            .filter { (rest, raw) ->
                rest.date in changed && rest.role == TrainingDayRole.REST && raw.role != rest.role
            }.associate { (rest, _) -> rest.date.toString() to TrainingDayRole.REST }
    val days =
        original.zip(result).map { (stored, revised) ->
            if (revised.date in changed) revised.toGenerated(stored.weekKind) else stored
        }
    val known =
        previous.capped.modifications
            .map { it.copy(seq = 0) }
            .toSet()
    val modifications =
        next.capped.modifications
            .filter { (it.target.date == null || it.target.date in changed) && it.copy(seq = 0) !in known }
            .mapIndexed { index, change -> change.copy(seq = index + 1) }
    return SettingsRevision(
        days = days,
        changedDates = changed.sorted(),
        modifications = modifications,
        roleOverrides = roles.toSortedMap(),
        stamp = EngineStamps.create(SettingsRevisionInput.serializer(), input, config, on),
    )
}

private const val REST_TITLE = "Odmor"

private fun DraftDay.asRestIfEmpty(): DraftDay =
    if (blocks.isEmpty() && dayType != DayType.ODMOR && dayType != DayType.TEST) {
        copy(dayType = DayType.ODMOR, role = TrainingDayRole.REST, title = REST_TITLE)
    } else {
        this
    }

/** [targeted]: fiksne stavke i uklonjene zabranjene vežbe; [capped]: posle toga i plafoni (validator). */
private class Applied(
    val targeted: PlanDraft,
    val capped: PlanDraft,
)

/**
 * Zabrane (ograničenja i uklonjena oprema) se primenjuju direktno: stavka izlazi, a blok bez stavki ili kompleks sa
 * zabranjenom stavkom izlazi ceo, kao u završnom validatoru (T039). Validator se zove samo kad postoje plafoni
 * (tolerisana doza u lakat režimu, `limit_*`), jer sačuvan legacy dan nije uvek njegova fiksna tačka.
 */
private fun applyRules(
    drafts: List<DraftDay>,
    rules: SettingsRules,
    elbowMode: Boolean,
    config: RuleConfig,
): Applied {
    val changes = mutableListOf<Modification>()
    val missing = rules.removedEquipment.toSet()
    val forbidding = SafetyConstraints(restrictions = rules.restrictions.filter { it.kind in FORBIDS })
    val targeted =
        drafts.map { day ->
            val fixed = applyFixedItems(day, rules.fixedItems, config, changes)
            removeForbidden(fixed, config, changes) { code ->
                when {
                    getExercise(code).equipment.any { it in missing } -> ReasonCode.EQUIPMENT_CHANGE
                    forbidding.forbids(code) -> ReasonCode.USER_CHOICE
                    else -> null
                }
            }
        }
    val draft = PlanDraft(targeted, changes.mapIndexed { index, change -> change.copy(seq = index + 1) })
    val limits = rules.restrictions.filter { it.kind !in FORBIDS }
    val tolerated = if (elbowMode) rules.tolerated else emptyList()
    if (limits.isEmpty() && tolerated.isEmpty()) return Applied(draft, draft)
    // Faze lakta su već u sačuvanom planu; ovde se dodaju samo korisnički plafoni.
    val capped =
        validatePlan(draft, config, PlanDraft(targeted)) {
            SafetyConstraints(restrictions = limits, tolerated = tolerated)
        }.draft
    return Applied(draft, capped)
}

private val FORBIDS =
    setOf(
        RestrictionKind.FORBID_EXERCISE,
        RestrictionKind.FORBID_FAMILY,
        RestrictionKind.FORBID_PATTERN,
        RestrictionKind.FORBID_HANG,
    )

private fun removeForbidden(
    day: DraftDay,
    config: RuleConfig,
    changes: MutableList<Modification>,
    reasonFor: (ExerciseCode) -> ReasonCode?,
): DraftDay {
    val blocks =
        day.blocks.mapNotNull { block ->
            if (block.items.isEmpty()) return@mapNotNull block
            val forbidden = block.items.mapNotNull { item -> reasonFor(item.exerciseCode)?.let { item to it } }
            if (forbidden.isEmpty()) return@mapNotNull block
            val kept = block.items.filterNot { item -> forbidden.any { it.first == item } }
            if (kept.isEmpty() || block.kind == BlockKind.KOMPLEKS) {
                changes += removal(config, day, block, null, forbidden.first().second, AdjustmentAction.REMOVE_BLOCK)
                null
            } else {
                forbidden.forEach { (item, reason) ->
                    changes += removal(config, day, block, item, reason, AdjustmentAction.REMOVE_ITEM)
                }
                block.copy(items = kept)
            }
        }
    return if (blocks == day.blocks) day else day.copy(blocks = blocks)
}

private fun removal(
    config: RuleConfig,
    day: DraftDay,
    block: GeneratedBlock,
    item: GeneratedItem?,
    reason: ReasonCode,
    action: AdjustmentAction,
) = Modification(
    seq = 0,
    stage = PipelineStage.INJURY,
    reason = reason,
    source = RuleRef(config.id, "settings.${reason.code}"),
    target = ItemRef(day.date, day.weekIndex, block.position, item?.position, exercise = item?.exerciseCode),
    before = Dose(sets = block.sets, reps = item?.reps, exercise = item?.exerciseCode),
    after = null,
    scope = Scope.CYCLE,
    requiresConfirmation = true,
    action = action,
    changeSource = ChangeSource.USER,
)

/** Rehab i prehab (PRD F9): isključen se uklanja iz budućih dana, izmenjen tekst se prepisuje. */
private fun applyFixedItems(
    day: DraftDay,
    settings: FixedItemSettings,
    config: RuleConfig,
    changes: MutableList<Modification>,
): DraftDay {
    val blocks =
        day.blocks.mapNotNull { block ->
            val fixed = fixedKind(block) ?: return@mapNotNull block
            val (enabled, text) =
                when (fixed) {
                    ExerciseCode.REHAB_PODLAKTICE -> settings.rehabEnabled to settings.rehabText
                    else -> settings.prehabEnabled to settings.prehabText
                }
            if (!enabled) {
                changes +=
                    Modification(
                        seq = 0,
                        stage = PipelineStage.LEGACY_TEMPLATE,
                        reason = ReasonCode.USER_CHOICE,
                        source = RuleRef(config.id, "settings.fixedItems"),
                        target = ItemRef(day.date, day.weekIndex, block.position, exercise = fixed),
                        before = Dose(),
                        after = null,
                        scope = Scope.CYCLE,
                        requiresConfirmation = true,
                        action = AdjustmentAction.REMOVE_BLOCK,
                        changeSource = ChangeSource.USER,
                    )
                null
            } else if (block.text != text) {
                block.copy(text = text)
            } else {
                block
            }
        }
    return if (blocks == day.blocks) day else day.copy(blocks = blocks)
}

private fun fixedKind(block: GeneratedBlock): ExerciseCode? {
    if (block.kind != BlockKind.TEKST) return null
    return when (block.meta.stringOrNull(MetaKeys.EXERCISE_CODE)) {
        ExerciseCode.REHAB_PODLAKTICE.code -> ExerciseCode.REHAB_PODLAKTICE
        ExerciseCode.PREHAB_RAMENA.code -> ExerciseCode.PREHAB_RAMENA
        else -> null
    }
}

private fun GeneratedDay.toDraft(): DraftDay =
    DraftDay(
        date = LocalDate.parse(date),
        weekIndex = weekIndex,
        weekKind = weekKind,
        dayType = dayType,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        blocks = blocks,
        title = title,
        notes = notes,
    )

private fun DraftDay.toGenerated(kind: WeekKind): GeneratedDay =
    GeneratedDay(
        date = date.toString(),
        weekIndex = weekIndex,
        weekKind = kind,
        templateWeek = templateWeek,
        templateDay = templateDay,
        dayType = dayType,
        title = title.orEmpty(),
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        notes = notes,
        blocks = blocks,
    )
