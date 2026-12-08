package dev.trening.app.feature.trening

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.CycleEntity
import dev.trening.data.db.entity.MacrocycleEntity
import dev.trening.data.db.entity.MacrocycleRevisionEntity
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind
import java.time.Instant
import java.time.LocalDate

/**
 * Sacuvan plan jednog dana za testove ekrana Trening: ravne serije (zgib 3 x 5, sklek sa gumom i RIR-om),
 * TH/BH (2 serije x 2 dela), penalty (kaznena stavka), EMOM (3 kruga), ABS, rehab tekst i vremenska stavka.
 */
internal object TreningFixture {
    val date: LocalDate = LocalDate.of(2026, 11, 16)
    val restDate: LocalDate = date.plusDays(1)
    private val now = Instant.parse("2026-11-16T07:00:00Z")

    /** `(blok, stavka)` kljucevi iz fixture-a. */
    val pullups = ItemKey(0, 0)
    val pushups = ItemKey(0, 1)
    val holds = ItemKey(1, 0)
    val mainPenalty = ItemKey(2, 0)
    val penalty = ItemKey(2, 1)
    val emom = ItemKey(3, 0)
    val abs = ItemKey(4, 0)
    val wallSit = ItemKey(5, 0)
    const val REHAB_BLOCK = 6

    /** Potrebne serije dana: zgib 3, sklek 3, TH/BH 4, silazne 3, EMOM 3, ABS 2, zid 2 (kaznena se ne racuna). */
    const val REQUIRED_SETS = 20

    /** Stranice treninga (D237): zgib, sklek, TH/BH, penalty blok, EMOM blok, ABS, zid, rehab. */
    const val PAGES = 8

    data class Ids(
        val cycle: Long,
        val planDay: Long,
    )

    suspend fun insert(
        database: TreningDatabase,
        blocks: Boolean = true,
        planDayId: Long = 0,
    ): Ids {
        val rule = database.profileDao().insertRuleConfig(RuleConfigEntity(configHash = "fixture", createdAt = now))
        val macrocycles = database.macrocycleDao()
        val macro =
            macrocycles.insertMacrocycle(
                MacrocycleEntity(
                    horizonWeeks = 12,
                    startDate = date,
                    targetEndDate = date.plusWeeks(12),
                    createdAt = now,
                ),
            )
        val revision =
            macrocycles.insertMacrocycleRevision(
                MacrocycleRevisionEntity(
                    macrocycleId = macro,
                    revisionNo = 1,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    priorityMaxPct = 100,
                    priorityIzdrzljivostPct = 0,
                    priorityIzgledPct = 0,
                    horizonWeeks = 12,
                    plannedEndDate = date.plusWeeks(12),
                    plannedCyclesJson = "[]",
                    explanation = "Fixture",
                    engineVersion = "fixture",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val cycle =
            database.cycleDao().insertCycle(
                CycleEntity(
                    macrocycleId = macro,
                    macrocycleRevisionId = revision,
                    sequenceNo = 1,
                    goal = Goal.MAX,
                    templateId = TemplateId.ZIMSKI,
                    templateVersion = "fixture_v1",
                    status = CycleStatus.TRAINING,
                    activeMarker = 1,
                    developmentWeeks = 7,
                    plannedStartDate = date,
                    plannedEndDate = date.plusDays(6),
                    startDate = date,
                    createdAt = now,
                ),
            )
        val plan = database.planDao()
        val version =
            plan.insertPlanVersion(
                PlanVersionEntity(
                    cycleId = cycle,
                    revisionNo = 1,
                    kind = PlanVersionKind.BASELINE,
                    effectiveFrom = date,
                    reasonCode = ReasonCode.INITIAL_PLAN,
                    source = ChangeSource.ENGINE,
                    engineVersion = "fixture",
                    templateVersion = "fixture_v1",
                    ruleConfigId = rule,
                    inputsJson = "{}",
                    inputsHash = "a".repeat(64),
                    outputHash = "b".repeat(64),
                    basedOnVersion = 1,
                    proposedAt = now,
                ),
            )
        val week =
            plan.insertPlanWeek(
                PlanWeekEntity(
                    planVersionId = version,
                    cycleId = cycle,
                    weekIndex = 1,
                    weekKind = WeekKind.TRENING,
                    startDate = date,
                    endDate = date.plusDays(6),
                ),
            )
        val day =
            PlanDayEntity(
                cycleId = cycle,
                planVersionId = version,
                planWeekId = week,
                date = date,
                weekIndex = 1,
                dayType = DayType.UPPER,
                dayRole = TrainingDayRole.PERFORMANCE,
                title = "Gornji deo tela",
            )
        val dayId = plan.insertPlanDay(day.copy(id = planDayId))
        plan.insertPlanDay(
            day.copy(date = restDate, title = "Odmor", dayType = DayType.ODMOR, dayRole = TrainingDayRole.REST),
        )
        if (blocks) insertBlocks(database, dayId)
        plan.activateDaysOfVersion(version)
        plan.confirmPlanVersion(version, 1, now, ChangeSource.ENGINE)
        return Ids(cycle, dayId)
    }

    @Suppress("LongMethod")
    private suspend fun insertBlocks(
        database: TreningDatabase,
        day: Long,
    ) {
        val plan = database.planDao()

        suspend fun block(
            position: Int,
            kind: BlockKind,
            sets: Int?,
            restKind: RestKind = RestKind.FIKSNA,
            restSec: Int? = 90,
            label: String? = null,
            text: String? = null,
            meta: String = "{}",
        ): Long =
            plan.insertPlanBlock(
                PlanBlockEntity(
                    planDayId = day,
                    position = position,
                    kind = kind,
                    label = label,
                    sets = sets,
                    restKind = restKind,
                    restSec = restSec,
                    text = text,
                    metaJson = meta,
                    emomIntervalSec = if (kind == BlockKind.EMOM) 60 else null,
                ),
            )

        suspend fun item(
            block: Long,
            position: Int,
            code: String,
            reps: Int? = null,
            scheme: String? = null,
            duration: Int? = null,
            rir: Int? = null,
            band: String? = null,
            note: String? = null,
        ) = plan.insertPlanItem(
            PlanItemEntity(
                planBlockId = block,
                position = position,
                exerciseCode = code,
                reps = reps,
                repsSchemeJson = scheme,
                durationSec = duration,
                targetRir = rir,
                bandLabel = band,
                note = note,
            ),
        )

        val straight = block(0, BlockKind.RAVNE, 3)
        item(straight, 0, "zgib", reps = 5, rir = 2)
        item(straight, 1, "sklek", reps = 10, band = "plava", note = "Lagano spusti prsa do poda.")
        val thbh =
            block(
                1,
                BlockKind.TH_BH,
                2,
                meta = """{"holds":{"code":"TH","sec":5,"position":"gore"}}""",
            )
        item(thbh, 0, "zgib", scheme = "[4,3]")
        val penalty =
            block(
                2,
                BlockKind.PENALTY,
                3,
                label = "Penalty serije",
                meta = """{"penalty":{"position":1,"trigger":"secenje"}}""",
            )
        item(penalty, 0, "zgib", scheme = "[6,5,4]")
        item(penalty, 1, "sklek", reps = 23)
        val emom = block(3, BlockKind.EMOM, 3, RestKind.EMOM, null)
        item(emom, 0, "zgib", scheme = "[9,8,7]")
        val abs = block(4, BlockKind.ABS, 2, label = "ABS 1", meta = """{"level":1}""")
        item(abs, 0, "crunch", reps = 15)
        val timed = block(5, BlockKind.RAVNE, 2)
        item(timed, 0, "wall_sit", duration = 30)
        block(
            6,
            BlockKind.TEKST,
            null,
            RestKind.NEMA,
            null,
            text = "Rehab podlaktice",
            meta = """{"exerciseCode":"rehab_podlaktice"}""",
        )
    }
}

/**
 * Otvara stranicu vežbe [key] preko spiska "Sve vežbe" (D237): stranica jedne vežbe ako postoji,
 * inače stranica celog bloka (krug, EMOM, penalty, rehab).
 */
internal fun ComposeTestRule.goToPage(key: ItemKey) {
    openPages()
    val itemTag = treningPageTag(key.block, key.item)
    val tag = if (onAllNodesWithTag(itemTag).fetchSemanticsNodes().isNotEmpty()) itemTag else treningPageTag(key.block)
    onNodeWithTag(tag).performScrollTo().performClick()
    waitForIdle()
}

/** Otvara stranicu celog bloka [block] (npr. rehab). */
internal fun ComposeTestRule.goToBlockPage(block: Int) {
    openPages()
    onNodeWithTag(treningPageTag(block)).performScrollTo().performClick()
    waitForIdle()
}

private fun ComposeTestRule.openPages() {
    onNodeWithTag(TRENING_PAGES_TAG).performScrollTo().performClick()
    waitForIdle()
}
