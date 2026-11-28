package dev.trening.app.feature.trening

import dev.trening.app.format.Labels
import dev.trening.app.format.Notation
import dev.trening.app.format.ReasonText
import dev.trening.app.format.text
import dev.trening.app.timer.logic.RestBlock
import dev.trening.app.timer.logic.RestItem
import dev.trening.data.db.entity.RehabLogEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.mapper.PlanJson
import dev.trening.data.db.mapper.provenance
import dev.trening.data.db.mapper.toGeneratedBlock
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.data.repo.AccessoryEquipment
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.fromCode
import dev.trening.engine.session.DayProgress
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionDay
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.SetMark
import dev.trening.engine.session.dayProgress
import dev.trening.engine.session.isOptionalItem
import dev.trening.engine.session.itemSetCount
import dev.trening.engine.session.setGroups
import dev.trening.engine.session.setTarget
import java.time.LocalDate

// Prikazni model ekrana Trening (T054): sacuvan plan ili snapshot sesije + `set_log` + `rehab_log`.
// Brojevi serija i status dana dolaze iz engine-a (`session/`, T025); ovde se samo slazu u oblik za ekran.

/** Stanje jednog kvadratica serije (`Active` se racuna tek pri prikazu: prva neurađena serija). */
internal enum class SquareStatus { PENDING, DONE, SKIPPED, CANCELLED }

internal data class SquareModel(
    val index: Int,
    /** Redni broj serije (1-based) kako ga cita TalkBack; za JR/ladder/TH-BH je broj grupe. */
    val setNumber: Int,
    /** Redni broj dela unutar grupe, ili `null` kad serija nema delove. */
    val partNumber: Int?,
    val label: String,
    val status: SquareStatus,
    val targetReps: Int?,
    val targetDurationSec: Int?,
    val actualReps: Int?,
    val actualDurationSec: Int?,
    val skipReason: SkipReason?,
    val accessorySet: AccessorySet? = null,
) {
    val isDurationBased: Boolean get() = targetDurationSec != null && targetReps == null

    /** Tap ne menja cekiranu ni prekinutu seriju. */
    val isLocked: Boolean get() = status == SquareStatus.DONE || status == SquareStatus.CANCELLED
}

/** Naslov grupe kvadratica po vrsti bloka. */
internal enum class SetsCaption { SETS, ROUNDS, INTERVALS }

/** Stabilan kljuc stavke (isti za plan i snapshot, za razliku od ID-ja reda). */
internal data class ItemKey(
    val block: Int,
    val item: Int,
)

internal data class ItemModel(
    /** ID stavke za upis: plan stavka dok snapshot ne postoji, posle toga snapshot stavka. */
    val id: Long,
    val blockPosition: Int,
    val position: Int,
    val name: String,
    val dose: String,
    /** Zamena, napomena, guma, tempo, kaznena serija: kratko uputstvo ispod doze. */
    val notes: List<String>,
    val targetRir: Int?,
    val band: String?,
    val tempo: String?,
    val caption: SetsCaption,
    val groups: List<List<SquareModel>>,
    /** Kaznena serija se broji brojacem, ne kvadraticima (F5.3, D70). */
    val penalty: Boolean,
    val cancelledCount: Int,
    /** Podaci stavke koje cita tajmer (T062): sema ponavljanja i da li je kaznena. */
    val restItem: RestItem = RestItem(),
    val accessory: TreningAccessory? = null,
) {
    val key: ItemKey get() = ItemKey(blockPosition, position)
    val squares: List<SquareModel> get() = groups.flatten()
    val doneCount: Int get() = squares.count { it.status == SquareStatus.DONE }
    val nextPending: SquareModel? get() = squares.firstOrNull { it.status == SquareStatus.PENDING }
    val setCount: Int get() = squares.size
}

internal data class RehabModel(
    val kind: RehabKind,
    val done: Boolean,
    val minutes: Int?,
    val doseNote: String?,
)

internal data class BlockModel(
    val position: Int,
    val kind: BlockKind,
    val title: String,
    val rest: String?,
    /** Oznake lakta/rasporeda i ostala kratka uputstva bloka. */
    val hints: List<String>,
    /** Tekst bloka (npr. rehab ili uputstvo penalty bloka). */
    val text: String?,
    val rehab: RehabModel?,
    val items: List<ItemModel>,
    /** Podaci bloka koje cita tajmer (T062): vrsta i trajanje pauze, EMOM interval, `meta`. */
    val restBlock: RestBlock,
    /** Beep test blok (`test` sa protokolom `beep`): kod testa, ili `null`. */
    val beepTest: TestCode? = null,
)

internal data class DayModel(
    val date: LocalDate,
    val title: String,
    val dayType: DayType,
    val cycleId: Long,
    val planDayId: Long,
    val notes: List<String>,
    /** `null` dok za dan nema reda `session` (dan je `planned`). */
    val sessionId: Long?,
    val sessionVersion: Int,
    val status: SessionStatus,
    val skipReason: SkipReason?,
    val readiness: ReadinessStatus?,
    /** `true` kad se prikazuje snapshot sesije (stavke imaju snapshot ID-jeve). */
    val fromSnapshot: Boolean,
    val blocks: List<BlockModel>,
    val progress: DayProgress,
) {
    val closed: Boolean
        get() = status == SessionStatus.COMPLETED || status == SessionStatus.PARTIAL || status == SessionStatus.SKIPPED
    val hasSets: Boolean get() = progress.total > 0

    /** Prva stavka sa neuradjenom serijom: njena prva neuradjena serija je "aktivna" (sledeci korak). */
    val activeItem: ItemKey?
        get() =
            if (closed) {
                null
            } else {
                blocks
                    .asSequence()
                    .flatMap { it.items.asSequence() }
                    .firstOrNull {
                        !it.penalty &&
                            it.nextPending != null
                    }?.key
            }

    fun item(key: ItemKey): ItemModel? =
        blocks.asSequence().flatMap { it.items.asSequence() }.firstOrNull { it.key == key }
}

/** Slaze [DayModel] iz entiteta; bez pristupa bazi, pa se proverava na golim entitetima. */
internal object TreningMapper {
    private val rehabCodes =
        mapOf(
            ExerciseCode.REHAB_PODLAKTICE.code to RehabKind.REHAB,
            ExerciseCode.PREHAB_RAMENA.code to RehabKind.PREHAB,
        )

    fun day(
        tree: PlanDayWithBlocks,
        session: SessionEntity?,
        fromSnapshot: Boolean,
        logs: List<SetLogEntity>,
        rehab: List<RehabLogEntity>,
        accessoryEquipment: AccessoryEquipment = AccessoryEquipment(),
        confirmedAccessories: Set<Pair<String, String>> = emptySet(),
    ): DayModel {
        val byKey = logs.associateBy { it.planItemId to it.setIndex }
        val rehabByKind = rehab.associateBy { it.kind }
        val sessionBlocks = mutableListOf<SessionBlock>()
        val positions = mutableMapOf<Long, Pair<Int, Int>>()
        val blocks =
            tree.blocks.sortedBy { it.block.position }.map { entry ->
                val generated = entry.toGeneratedBlock()
                val rows = entry.items.sortedBy { it.position }
                val sessionItems =
                    rows.map {
                        SessionItem(
                            it.position,
                            it.reps,
                            it.repsSchemeJson?.let(PlanJson::decodeInts),
                            it.durationSec,
                            it.cancelledFromSet,
                        )
                    }
                val sessionBlock =
                    SessionBlock(entry.block.position, entry.block.kind, entry.block.sets, generated.meta, sessionItems)
                sessionBlocks += sessionBlock
                val items =
                    rows.indices.map { i ->
                        positions[rows[i].id] = entry.block.position to rows[i].position
                        val item = generated.items[i]
                        val variant = item.variantCode ?: "std"
                        itemModel(rows[i].id, generated, item, sessionBlock, sessionItems[i], byKey).copy(
                            accessory =
                                item.accessory(
                                    accessoryEquipment,
                                    (item.exerciseCode.code to variant) in confirmedAccessories,
                                ),
                        )
                    }
                blockModel(entry.block.position, generated, items, rehabByKind)
            }
        val marks =
            logs.filter { it.done }.mapNotNull { log ->
                positions[log.planItemId]?.let { (block, item) -> SetMark(block, item, log.setIndex, true) }
            }
        val day = tree.day
        return DayModel(
            date = day.date,
            title = day.title,
            dayType = day.dayType,
            cycleId = day.cycleId,
            planDayId = if (fromSnapshot) session?.planDayId ?: day.id else day.id,
            notes =
                Notation.dayNotes(day.notes) +
                    tree
                        .provenance()
                        .filter {
                            it.reason in ACCESSORY_OMISSIONS
                        }.map { change ->
                            listOfNotNull(
                                change.target.exercise?.let(Labels::exercise),
                                ReasonText.of(change),
                            ).joinToString(" · ")
                        }.distinct(),
            sessionId = session?.id,
            sessionVersion = session?.version ?: 0,
            status = session?.status ?: SessionStatus.PLANNED,
            skipReason = session?.skipReason,
            readiness = session?.readinessStatus,
            fromSnapshot = fromSnapshot,
            blocks = blocks,
            progress = dayProgress(SessionDay(sessionBlocks), marks),
        )
    }

    private fun blockModel(
        position: Int,
        block: GeneratedBlock,
        items: List<ItemModel>,
        rehab: Map<RehabKind, RehabLogEntity>,
    ): BlockModel {
        val kind = rehabKind(block)
        val log = kind?.let(rehab::get)
        return BlockModel(
            position = position,
            kind = block.kind,
            title = kind?.let { block.text } ?: Notation.blockTitle(block),
            rest = Notation.rest(block),
            hints = Notation.blockHints(block) + Notation.restDetails(block),
            text = if (kind == null) block.text else null,
            rehab = kind?.let { RehabModel(it, log?.done == true, log?.minutes, log?.doseNote) },
            items = items,
            restBlock =
                RestBlock(
                    kind = block.kind,
                    restKind = block.restKind,
                    restSec = block.restSec,
                    restPerRepSec = block.restPerRepSec,
                    emomIntervalSec = block.emomIntervalSec,
                    sets = block.sets,
                    meta = block.meta,
                ),
            beepTest = beepCode(block),
        )
    }

    private fun beepCode(block: GeneratedBlock): TestCode? =
        if (block.kind == BlockKind.TEST && block.meta.text(MetaKeys.PROTOCOL) == TestProtocol.BEEP.code) {
            block.meta.text(MetaKeys.TEST_CODE)?.let { fromCode<TestCode>(it) }
        } else {
            null
        }

    private fun rehabKind(block: GeneratedBlock): RehabKind? =
        if (block.kind == BlockKind.TEKST) block.meta.text(MetaKeys.EXERCISE_CODE)?.let(rehabCodes::get) else null

    private fun itemModel(
        id: Long,
        block: GeneratedBlock,
        item: GeneratedItem,
        sessionBlock: SessionBlock,
        sessionItem: SessionItem,
        logs: Map<Pair<Long, Int>, SetLogEntity>,
    ): ItemModel {
        val count = itemSetCount(sessionBlock, sessionItem, sessionBlock.items.size)
        val scheme = sessionItem.repsScheme
        val groupLists = setGroups(sessionBlock.kind, count, scheme)
        val groupSize = if (groupLists.size > 1) scheme?.size else null
        val cancelFrom = sessionItem.cancelledFromSet
        val squares =
            List(count) { index ->
                val target = setTarget(sessionItem, index)
                val log = logs[id to index]
                val status =
                    when {
                        log?.done == true -> SquareStatus.DONE
                        log != null -> SquareStatus.SKIPPED
                        cancelFrom != null && index >= cancelFrom -> SquareStatus.CANCELLED
                        else -> SquareStatus.PENDING
                    }
                val checked = log?.takeIf { it.done }
                val targetReps = checked?.targetReps ?: target.reps
                val targetDuration = checked?.targetDurationSec ?: target.durationSec
                val reps = log?.takeIf { it.done }?.actualReps ?: targetReps
                val seconds = log?.takeIf { it.done }?.actualDurationSec ?: targetDuration
                SquareModel(
                    index = index,
                    setNumber = if (groupSize != null) index / groupSize + 1 else index + 1,
                    partNumber = groupSize?.let { index % it + 1 },
                    label = reps?.toString() ?: seconds?.let { "${it}s" } ?: (index + 1).toString(),
                    status = status,
                    targetReps = targetReps,
                    targetDurationSec = targetDuration,
                    actualReps = log?.actualReps,
                    actualDurationSec = log?.actualDurationSec,
                    skipReason = log?.takeIf { !it.done }?.skipReason,
                    accessorySet = log?.takeIf { it.done }?.toAccessorySet(),
                )
            }
        val penalty = isOptionalItem(sessionBlock, sessionItem)
        val notes =
            listOfNotNull(
                Notation.substitutionText(item),
                Notation.itemNote(item, block),
                if (penalty) Notation.penaltyLine(block, item) else null,
            )
        return ItemModel(
            id = id,
            blockPosition = sessionBlock.position,
            position = item.position,
            name = Labels.exercise(item.exerciseCode),
            dose = Notation.itemDose(block, item),
            notes = notes,
            targetRir = item.targetRir,
            band = item.band,
            tempo = item.tempo,
            caption = caption(block.kind),
            groups = groupLists.map { group -> group.map(squares::get) },
            penalty = penalty,
            cancelledCount = squares.count { it.status == SquareStatus.CANCELLED },
            restItem = RestItem(repsScheme = scheme, optional = penalty),
        )
    }

    private fun GeneratedItem.accessory(
        equipment: AccessoryEquipment,
        confirmed: Boolean,
    ): TreningAccessory? {
        if (role != ItemRole.ACCESSORY) return null
        val options =
            when (exerciseCode) {
                ExerciseCode.ODRUCENJE_BUCICAMA -> equipment.loadsG
                ExerciseCode.DECLINE_SKLEK -> equipment.supportHeightsCm
                else -> return null
            }
        return TreningAccessory(
            usesWeight = exerciseCode == ExerciseCode.ODRUCENJE_BUCICAMA,
            variantCode = variantCode ?: "std",
            options = options,
            parameter = loadG ?: supportHeightCm,
            calibrating = !confirmed,
        )
    }

    private fun SetLogEntity.toAccessorySet(): AccessorySet =
        AccessorySet(actualReps ?: targetReps ?: 0, rir, loadG ?: supportHeightCm, techniqueOk)

    private val ACCESSORY_OMISSIONS =
        setOf(ReasonCode.SPEC_NO_EQUIPMENT, ReasonCode.SPEC_NO_BUDGET, ReasonCode.ACCESSORY_OMITTED)

    private fun caption(kind: BlockKind): SetsCaption =
        when (kind) {
            BlockKind.EMOM, BlockKind.KRUZNI -> SetsCaption.ROUNDS
            BlockKind.HIIT -> SetsCaption.INTERVALS
            else -> SetsCaption.SETS
        }
}
