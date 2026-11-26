package dev.trening.data.repo

import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.mapper.provenance
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.data.db.mapper.toGeneratedWeek
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionInputs
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.Dose
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.Modification
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.WeekDraft
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.specialization.AccessoryProgress
import dev.trening.engine.specialization.LateralRaiseWeekInput
import dev.trening.engine.specialization.SpecializationInput
import dev.trening.engine.specialization.SpecializationTarget
import dev.trening.engine.specialization.applySpecialization
import dev.trening.engine.validation.validatePlan
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.time.LocalDate

/** Revizija polazi od trenutnog plana i zamenjuje samo dane koje T059 još sme da menja. */
internal class AccessoryPlanRevision(
    private val cycle: CycleEntity,
    private val current: PlanVersionEntity,
    val from: LocalDate,
    private val today: LocalDate,
    private val weeks: List<PlanWeekEntity>,
    private val trees: List<PlanDayWithBlocks>,
    val config: RuleConfig,
) {
    val ruleConfigId: Long get() = current.ruleConfigId

    fun range(exercise: ExerciseCode) =
        if (exercise ==
            ExerciseCode.ODRUCENJE_BUCICAMA
        ) {
            config.specialization.lateralRaise
        } else {
            config.specialization.decline
        }

    @Suppress("LongParameterList")
    fun retarget(
        muscle: MuscleGroup,
        target: SpecializationTarget?,
        equipment: List<EquipmentKind>,
        accessoryEquipment: AccessoryEquipment,
        prescriptions: List<AccessoryProgress>,
        safety: SafetyConstraints,
    ): RevisionDraft {
        val governed =
            when (muscle) {
                MuscleGroup.DELT_SIDE -> ExerciseCode.ODRUCENJE_BUCICAMA
                MuscleGroup.CHEST_UPPER -> ExerciseCode.DECLINE_SKLEK
                else -> null
            }
        val settings =
            SpecializationInput(
                goal = cycle.goal,
                targets = listOfNotNull(target),
                equipment = equipment,
                accessories = prescriptions,
                elbowMode = safety.elbowPhase != null || safety.dipsPhase != null,
                safety = safety,
                lateralRaise =
                    LateralRaiseWeekInput(
                        availableLoadsG = accessoryEquipment.loadsG,
                        offerCalibration = true,
                    ),
                supportHeightsCm = accessoryEquipment.supportHeightsCm,
            )
        val modifications = mutableListOf<Modification>()
        val planned =
            weeks.flatMap { week ->
                val rows = trees.filter { it.day.weekIndex == week.weekIndex }
                val days = rows.map { it.toGeneratedDay(week.weekKind) }
                if (week.weekKind != WeekKind.TRENING || governed == null || rows.isEmpty()) {
                    days
                } else if (target == null || target.priority == SpecPriority.MAINTAIN) {
                    days.map { day ->
                        day.copy(
                            blocks = day.blocks.filterNot { it.items.singleOrNull()?.isAccessory(governed) == true },
                        )
                    }
                } else {
                    val draftDays = rows.map { it.toDraftDay(week.weekKind) }
                    // Redukcije nastale u postojećoj specijalizaciji važe do sledeće potvrde i ne primenjuju se dvaput.
                    if (rows.any { it.provenance().any { change -> change.reason == ReasonCode.INCLINE_REDUCED } } &&
                        governed == ExerciseCode.DECLINE_SKLEK
                    ) {
                        days
                    } else {
                        val draft = WeekDraft(week.weekIndex, week.weekKind, week.templateWeek, draftDays)
                        val specialized = applySpecialization(draft, settings, config)
                        val byDate = specialized.draft.days.associateBy { it.date }
                        modifications += specialized.modifications
                        days.map { day ->
                            if (day.date <
                                from.toString()
                            ) {
                                day
                            } else {
                                day.copy(
                                    blocks =
                                        byDate[LocalDate.parse(day.date)]?.blocks ?: day.blocks,
                                )
                            }
                        }
                    }
                }
            }
        val input =
            buildJsonObject {
                put("muscle", muscle.code)
                put("priority", target?.priority?.code.orEmpty())
                put("specialization", EngineJson.encodeToJsonElement(SpecializationInput.serializer(), settings))
            }
        return draft(planned, modifications, ReasonCode.SPECIALIZATION_REBALANCE, ChangeSource.USER, input)
    }

    fun setsAllowed(
        key: AccessoryKey,
        safety: SafetyConstraints,
    ): Int {
        val maximum = range(key.exercise).setsMax
        val days = trees.filter { it.day.date >= from && it.day.weekIndex in trainingWeeks }
        return days
            .mapNotNull { day ->
                val blocks =
                    day.blocks.map { block ->
                        block.block.sets to
                            block.items.singleOrNull()?.let { item ->
                                item.exerciseCode == key.exercise.code && (item.variantCode ?: "std") == key.variant
                            }
                    }
                if (blocks.none { it.second == true }) {
                    null
                } else {
                    val other =
                        day.blocks.sumOf { block ->
                            if (block.items.any {
                                    it.role == ItemRole.ACCESSORY && it.exerciseCode != key.exercise.code
                                }
                            ) {
                                block.block.sets ?: 0
                            } else {
                                0
                            }
                        }
                    val isElbow = safety.elbowPhase != null || day.day.elbowPhase != null
                    val limit = if (isElbow) blocks.filter { it.second == true }.minOf { it.first ?: 0 } else maximum
                    minOf(maximum - other, limit).coerceAtLeast(0)
                }
            }.minOrNull() ?: 0
    }

    fun progress(
        key: AccessoryKey,
        next: AccessoryProgress,
        reason: ReasonCode,
        safety: SafetyConstraints,
    ): RevisionDraft? {
        val modifications = mutableListOf<Modification>()
        val planned =
            trees.map { tree ->
                val kind = weeks.firstOrNull { it.weekIndex == tree.day.weekIndex }?.weekKind ?: WeekKind.TRENING
                val day = tree.toGeneratedDay(kind)
                if (kind != WeekKind.TRENING || tree.day.date < from) {
                    day
                } else {
                    val blocks =
                        day.blocks.map { block ->
                            val item = block.items.singleOrNull()
                            if (item?.isAccessory(key.exercise) != true || (item.variantCode ?: "std") != key.variant) {
                                block
                            } else {
                                appliedBlock(tree, kind, block, item, next, reason, safety, modifications)
                            }
                        }
                    day.copy(blocks = blocks)
                }
            }
        if (modifications.isEmpty()) return null
        return draft(
            planned,
            modifications,
            reason,
            ChangeSource.ENGINE,
            buildJsonObject { put("accessory", EngineJson.encodeToJsonElement(AccessoryProgress.serializer(), next)) },
        )
    }

    @Suppress("LongParameterList")
    private fun appliedBlock(
        tree: PlanDayWithBlocks,
        kind: WeekKind,
        block: GeneratedBlock,
        item: GeneratedItem,
        next: AccessoryProgress,
        reason: ReasonCode,
        safety: SafetyConstraints,
        modifications: MutableList<Modification>,
    ): GeneratedBlock {
        if (safety.forbids(item.exerciseCode, block.kind)) return block
        val updated =
            item.copy(
                loadG = next.loadG,
                supportHeightCm = next.supportHeightCm,
                reps = next.targetReps,
                repRangeMin = next.targetReps,
                repRangeMax = next.reps,
            )
        val candidate = block.copy(sets = next.sets, items = listOf(updated))
        val validated =
            validatePlan(
                PlanDraft(listOf(tree.toDraftDay(kind).copy(blocks = listOf(candidate)))),
                safety.copy(
                    elbowPhase = tree.day.elbowPhase ?: safety.elbowPhase,
                    dipsPhase =
                        tree.day.dipsPhase ?: safety.dipsPhase,
                ),
                config,
            ).draft.days.single().blocks.singleOrNull()
        if (validated != candidate) return block
        modifications +=
            Modification(
                seq = 0,
                stage = PipelineStage.SPECIALIZATION,
                reason = reason,
                source = RuleRef(config.id, "specialization.${reason.code}"),
                target =
                    ItemRef(
                        tree.day.date,
                        tree.day.weekIndex,
                        block.position,
                        item.position,
                        exercise = item.exerciseCode,
                    ),
                before = item.dose(block.sets),
                after = updated.dose(candidate.sets),
                scope = Scope.CYCLE,
                action = AdjustmentAction.CHANGE_LOAD,
                requiresConfirmation = true,
            )
        return candidate
    }

    private fun draft(
        days: List<GeneratedDay>,
        modifications: List<Modification>,
        reason: ReasonCode,
        source: ChangeSource,
        parameters: JsonObject,
    ): RevisionDraft {
        val draftDays = days.filter { it.date >= from.toString() }
        val usedWeeks = draftDays.map { it.weekIndex }.toSet()
        val provenance =
            trees
                .filter { it.day.date >= from }
                .flatMap { tree ->
                    tree.provenance().filter {
                        it.reason !in REPLACED_OMISSIONS ||
                            modifications.none { change ->
                                change.reason in REPLACED_OMISSIONS && change.target.date == it.target.date &&
                                    change.target.exercise == it.target.exercise
                            }
                    }
                }.plus(modifications)
                .distinct()
                .mapIndexed { index, change -> change.copy(seq = index + 1) }
        val input =
            buildJsonObject {
                put("parent_plan_version", current.id)
                put("effective_from", from.toString())
                put("parameters", parameters)
            }
        val preimage = EngineStamps.inputsPreimage(input, config.id, EngineStamps.overridesOf(config), today)
        val hash = Canonical.inputsHash(preimage)
        return RevisionDraft(
            cycleId = cycle.id,
            plan =
                GeneratedPlan(
                    engineVersion = ENGINE_VERSION,
                    inputsHash = hash,
                    days = draftDays,
                    endDate = cycle.plannedEndDate.toString(),
                    trainingWeeks = cycle.developmentWeeks,
                    weeks = weeks.filter { it.weekIndex in usedWeeks }.map { it.toGeneratedWeek() },
                ),
            basedOnVersion = cycle.version,
            reason = reason,
            source = source,
            inputs =
                RevisionInputs(
                    EngineJson.encodeToString(JsonObject.serializer(), preimage),
                    hash,
                    current.templateVersion,
                    ruleConfigId,
                ),
            dayRoles = trees.associate { it.day.date.toString() to it.day.dayRole },
            modifications = provenance,
            trainingMaxes =
                trees
                    .flatMap { tree -> tree.blocks.flatMap { it.items } }
                    .mapNotNull { item ->
                        item.baseCode?.let { base -> item.trainingMaxRevisionId?.let { base to it } }
                    }.distinctBy { it.first }
                    .toMap(),
            recoveryPhaseByWeek =
                weeks
                    .mapNotNull { week ->
                        week.recoveryPhaseId?.let { week.weekIndex to it }
                    }.toMap(),
        )
    }

    private val trainingWeeks = weeks.filter { it.weekKind == WeekKind.TRENING }.map { it.weekIndex }.toSet()

    private fun GeneratedItem.isAccessory(exercise: ExerciseCode): Boolean =
        role == ItemRole.ACCESSORY && exerciseCode == exercise

    private fun GeneratedItem.dose(sets: Int?): Dose =
        Dose(
            sets = sets,
            reps = reps,
            rir = targetRir,
            loadG = loadG,
            exercise = exerciseCode,
            supportHeightCm = supportHeightCm,
        )

    private companion object {
        val REPLACED_OMISSIONS =
            setOf(ReasonCode.SPEC_NO_EQUIPMENT, ReasonCode.SPEC_NO_BUDGET, ReasonCode.ACCESSORY_OMITTED)
    }
}
