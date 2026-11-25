package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import dev.trening.data.db.entity.PlanBlockEntity
import dev.trening.data.db.entity.PlanDayEntity
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.PlanVersionEntity
import dev.trening.data.db.entity.PlanVersionTrainingMaxEntity
import dev.trening.data.db.entity.PlanWeekEntity
import dev.trening.data.db.mapper.DayModifications
import dev.trening.data.db.mapper.DayPlacement
import dev.trening.data.db.mapper.toEntity
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import java.time.Instant
import java.time.LocalDate

// T032 (DB 3.5): plan u tri nivoa (D91). Dodaje se samo na kraj (README 5).
@Dao
interface PlanDao {
    @Insert
    suspend fun insertPlanVersion(entity: PlanVersionEntity): Long

    @Insert
    suspend fun insertPlanVersionTrainingMax(entity: PlanVersionTrainingMaxEntity)

    @Insert
    suspend fun insertPlanWeek(entity: PlanWeekEntity): Long

    @Insert
    suspend fun insertPlanDay(entity: PlanDayEntity): Long

    @Insert
    suspend fun insertPlanBlock(entity: PlanBlockEntity): Long

    @Insert
    suspend fun insertPlanItem(entity: PlanItemEntity): Long

    // --- verzije ---

    @Query("SELECT * FROM plan_version WHERE id = :id")
    suspend fun planVersion(id: Long): PlanVersionEntity?

    @Query("SELECT * FROM plan_version WHERE cycle_id = :cycleId ORDER BY revision_no")
    suspend fun planVersionsOfCycle(cycleId: Long): List<PlanVersionEntity>

    /** Baseline ciklusa (revizija 1). */
    @Query("SELECT * FROM plan_version WHERE cycle_id = :cycleId AND kind = 'baseline'")
    suspend fun baseline(cycleId: Long): PlanVersionEntity?

    /** Jedini otvoren predlog ciklusa (`open_marker = 1`). */
    @Query("SELECT * FROM plan_version WHERE cycle_id = :cycleId AND open_marker = 1")
    suspend fun openProposal(cycleId: Long): PlanVersionEntity?

    @Query("SELECT * FROM plan_version_training_max WHERE plan_version_id = :planVersionId ORDER BY base_code")
    suspend fun trainingMaxesOfVersion(planVersionId: Long): List<PlanVersionTrainingMaxEntity>

    // --- nedelje i dani ---

    /** Nedelje jedne verzije plana. */
    @Query("SELECT * FROM plan_week WHERE plan_version_id = :planVersionId ORDER BY week_index")
    suspend fun planWeeks(planVersionId: Long): List<PlanWeekEntity>

    /**
     * Nedelja ciklusa kako važi danas: red najnovije verzije koja ima važeći dan u toj nedelji (revizija od sredine
     * nedelje ima svoj red, DB 3.5). `null` ako nedelja nema važećih dana.
     */
    @Query(
        "SELECT w.* FROM plan_week w WHERE w.cycle_id = :cycleId AND w.week_index = :weekIndex " +
            "AND w.id IN (SELECT d.plan_week_id FROM plan_day d WHERE d.cycle_id = :cycleId " +
            "AND d.layer = 'plan' AND d.current_marker = 1 AND d.week_index = :weekIndex) " +
            "ORDER BY w.plan_version_id DESC LIMIT 1",
    )
    suspend fun currentPlanWeek(
        cycleId: Long,
        weekIndex: Int,
    ): PlanWeekEntity?

    /** Važeći dani nedelje ciklusa, po datumu (grupisanje po `week_index`, DB 3.5). */
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 " +
            "AND week_index = :weekIndex ORDER BY date",
    )
    suspend fun currentWeekDays(
        cycleId: Long,
        weekIndex: Int,
    ): List<PlanDayEntity>

    /** Važeći dan ciklusa za datum (`layer = plan`, `current_marker = 1`). */
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND date = :date AND layer = 'plan' AND current_marker = 1",
    )
    suspend fun currentPlanDay(
        cycleId: Long,
        date: LocalDate,
    ): PlanDayEntity?

    /** Važeći dan za datum bez obzira na ciklus (ekran "Danas": aktivan je jedan ciklus). */
    @Query(
        "SELECT * FROM plan_day WHERE date = :date AND layer = 'plan' AND current_marker = 1 ORDER BY cycle_id DESC LIMIT 1",
    )
    suspend fun currentPlanDayOn(date: LocalDate): PlanDayEntity?

    /** Važeći dani ciklusa u opsegu datuma (uključivo), po datumu. */
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 " +
            "AND date BETWEEN :from AND :to ORDER BY date",
    )
    suspend fun currentPlanDays(
        cycleId: Long,
        from: LocalDate,
        to: LocalDate,
    ): List<PlanDayEntity>

    @Query("SELECT * FROM plan_day WHERE id = :id")
    suspend fun planDay(id: Long): PlanDayEntity?

    /** Dani jedne verzije plana (`layer = plan`), po datumu. */
    @Query("SELECT * FROM plan_day WHERE plan_version_id = :planVersionId AND layer = 'plan' ORDER BY date")
    suspend fun daysOfVersion(planVersionId: Long): List<PlanDayEntity>

    @Transaction
    @Query("SELECT * FROM plan_day WHERE id = :id")
    suspend fun planDayTree(id: Long): PlanDayWithBlocks?

    /** Važeći dan za datum sa blokovima i stavkama. */
    @Transaction
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND date = :date AND layer = 'plan' AND current_marker = 1",
    )
    suspend fun currentPlanDayTree(
        cycleId: Long,
        date: LocalDate,
    ): PlanDayWithBlocks?

    @Query("SELECT * FROM plan_block WHERE plan_day_id = :planDayId ORDER BY position")
    suspend fun blocksOfDay(planDayId: Long): List<PlanBlockEntity>

    @Query("SELECT * FROM plan_item WHERE plan_block_id = :planBlockId ORDER BY position")
    suspend fun itemsOfBlock(planBlockId: Long): List<PlanItemEntity>

    /** Sve stavke dana, po bloku pa po poziciji. */
    @Query(
        "SELECT i.* FROM plan_item i JOIN plan_block b ON b.id = i.plan_block_id " +
            "WHERE b.plan_day_id = :planDayId ORDER BY b.position, i.position",
    )
    suspend fun itemsOfDay(planDayId: Long): List<PlanItemEntity>

    // --- potvrda revizije (DB 5.4, koraci 4-6); komandu (guard-ovi, audit) sklapa T034 ---

    /** Korak 4: važeći dani `>= from` prestaju da važe (zamenjuje ih nova revizija). */
    @Query(
        "UPDATE plan_day SET current_marker = NULL, superseded_at = :now, superseded_by_version_id = :planVersionId " +
            "WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 AND date >= :from",
    )
    suspend fun supersedeCurrentDays(
        cycleId: Long,
        from: LocalDate,
        now: Instant,
        planVersionId: Long,
    ): Int

    /** Korak 5: dani nove revizije postaju važeći. */
    @Query("UPDATE plan_day SET current_marker = 1 WHERE plan_version_id = :planVersionId AND layer = 'plan'")
    suspend fun activateDaysOfVersion(planVersionId: Long): Int

    /** Korak 6: optimistic concurrency; 0 redova = `stale`. */
    @Query(
        "UPDATE plan_version SET status = 'confirmed', open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion",
    )
    suspend fun confirmPlanVersion(
        id: Long,
        expectedVersion: Int,
        now: Instant,
        by: ChangeSource,
    ): Int

    /** Retencija (DB 7.1): dani odbijene ili zastarele revizije se brišu (kaskadno blokovi i stavke). */
    @Query("DELETE FROM plan_day WHERE plan_version_id = :planVersionId AND layer = 'plan'")
    suspend fun deleteDaysOfVersion(planVersionId: Long): Int

    /**
     * Revizije za retenciju (DB 7.1, T069): odbijene, istekle ili zastarele, odlučene najkasnije u [cutoff], čiji dani
     * još nisu obrisani. Potvrđene i otvorene se nikad ne biraju.
     */
    @Query(
        "SELECT id FROM plan_version WHERE status IN ('rejected', 'expired', 'obsolete') AND pruned_at IS NULL " +
            "AND COALESCE(decided_at, proposed_at) <= :cutoff ORDER BY id",
    )
    suspend fun prunablePlanVersionIds(cutoff: Instant): List<Long>

    /** Posle brisanja dana: nedelje revizije bez ijednog dana (zaglavlje ostaje, DB 7.1). */
    @Query(
        "DELETE FROM plan_week WHERE plan_version_id = :planVersionId " +
            "AND NOT EXISTS (SELECT 1 FROM plan_day d WHERE d.plan_week_id = plan_week.id)",
    )
    suspend fun deleteEmptyWeeksOfVersion(planVersionId: Long): Int

    @Query("UPDATE plan_version SET pruned_at = :now WHERE id = :id")
    suspend fun markPlanVersionPruned(
        id: Long,
        now: Instant,
    ): Int

    // --- upis celog dana i plana iz engine izlaza ---

    /**
     * Upisuje jedan dan sa blokovima i stavkama (`plan` sloj ili snapshot sesije, prema [placement]).
     * [source] je odobren dan iz kog se snapshot kopira: blokovi i stavke dobijaju `source_*_id` po poziciji.
     * [modifications] se razvrstavaju u `provenance_json` dana, bloka i stavke ([DayModifications]).
     */
    @Transaction
    suspend fun insertDayTree(
        day: GeneratedDay,
        placement: DayPlacement,
        dayRole: TrainingDayRole? = null,
        modifications: List<Modification> = emptyList(),
        source: PlanDayWithBlocks? = null,
        trainingMaxRevisions: Map<TestCode, Long> = emptyMap(),
    ): Long {
        val layout = day.blocks.associate { block -> block.position to block.items.map { it.position }.toSet() }
        val provenance = DayModifications.of(modifications, LocalDateIso.parse(day.date), layout)
        val dayId = insertPlanDay(day.toEntity(placement, dayRole, provenance.day))
        for (block in day.blocks) {
            val sourceBlock = source?.blocks?.firstOrNull { it.block.position == block.position }
            val blockId =
                insertPlanBlock(block.toEntity(dayId, provenance.forBlock(block.position), sourceBlock?.block?.id))
            for (item in block.items) {
                val sourceItem = sourceBlock?.items?.firstOrNull { it.position == item.position }
                insertPlanItem(
                    item.toEntity(
                        planBlockId = blockId,
                        trainingMaxRevisionId = item.baseCode?.let { trainingMaxRevisions[it] },
                        provenance = provenance.forItem(block.position, item.position),
                        sourceItemId = sourceItem?.id,
                    ),
                )
            }
        }
        return dayId
    }

    /**
     * Upisuje nedelje i dane engine izlaza ([plan]) u verziju [planVersionId]; vraća id-jeve dana redom plana.
     * Dani ostaju bez `current_marker` (važeći postaju potvrdom, `activateDaysOfVersion`). [roles] su uloge dana po
     * datumu (T029); dan bez uloge dobija `fallbackDayRole`.
     */
    @Transaction
    suspend fun insertGeneratedPlan(
        plan: GeneratedPlan,
        planVersionId: Long,
        cycleId: Long,
        roles: Map<String, TrainingDayRole> = emptyMap(),
        modifications: List<Modification> = emptyList(),
        trainingMaxRevisions: Map<TestCode, Long> = emptyMap(),
        recoveryPhases: Map<Int, Long> = emptyMap(),
    ): List<Long> {
        val weekIds =
            plan.weeks.associate {
                it.weekIndex to insertPlanWeek(it.toEntity(planVersionId, cycleId, recoveryPhases[it.weekIndex]))
            }
        return plan.days.map { day ->
            val weekId =
                requireNotNull(weekIds[day.weekIndex]) { "Plan nema nedelju ${day.weekIndex} za dan ${day.date}" }
            insertDayTree(
                day,
                DayPlacement(cycleId, planVersionId, weekId),
                roles[day.date],
                modifications,
                trainingMaxRevisions = trainingMaxRevisions,
            )
        }
    }

    /** Jedan red za svaku nedelju koja ima važeće dane, uključujući reviziju od sredine nedelje. */
    @Query(
        "SELECT w.* FROM plan_week w WHERE w.cycle_id = :cycleId AND w.id = (" +
            "SELECT d.plan_week_id FROM plan_day d JOIN plan_version v ON v.id = d.plan_version_id " +
            "WHERE d.cycle_id = :cycleId AND d.week_index = w.week_index AND d.layer = 'plan' " +
            "AND d.current_marker = 1 ORDER BY v.revision_no DESC LIMIT 1) ORDER BY w.week_index",
    )
    suspend fun currentPlanWeeks(cycleId: Long): List<PlanWeekEntity>

    /** Sačuvani dan iz konkretne revizije, uključujući baseline koji više ne važi. */
    @Transaction
    @Query("SELECT * FROM plan_day WHERE plan_version_id = :versionId AND date = :date AND layer = 'plan'")
    suspend fun planDayTreeOfVersion(
        versionId: Long,
        date: LocalDate,
    ): PlanDayWithBlocks?

    // --- predlog i potvrda revizije (T059, DB 5.4) ---

    /** Najveći `revision_no` ciklusa (0 = ciklus nema ni baseline). Nova revizija je `max + 1`. */
    @Query("SELECT COALESCE(MAX(revision_no), 0) FROM plan_version WHERE cycle_id = :cycleId")
    suspend fun maxRevisionNo(cycleId: Long): Int

    /** Važeći dani ciklusa od datuma (uključivo) sa blokovima i stavkama, po datumu. */
    @Transaction
    @Query(
        "SELECT * FROM plan_day WHERE cycle_id = :cycleId AND layer = 'plan' AND current_marker = 1 " +
            "AND date >= :from ORDER BY date",
    )
    suspend fun currentPlanDayTreesFrom(
        cycleId: Long,
        from: LocalDate,
    ): List<PlanDayWithBlocks>

    /**
     * Odluka o predlogu revizije koja nije potvrda (`rejected`, `obsolete`, `expired`): status, marker i trenutak
     * odluke u jednom upisu, samo dok je predlog otvoren. Vraća 0 kad je `version` zastareo ili predlog nije otvoren.
     */
    @Query(
        "UPDATE plan_version SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "version = version + 1 WHERE id = :id AND version = :expectedVersion AND status = 'proposed'",
    )
    suspend fun decideOpenPlanVersion(
        id: Long,
        expectedVersion: Int,
        status: DecisionStatus,
        now: Instant,
        by: ChangeSource,
    ): Int

    /** Dani jedne revizije iz sloja `plan` sa blokovima i stavkama, po datumu. */
    @Transaction
    @Query("SELECT * FROM plan_day WHERE plan_version_id = :planVersionId AND layer = 'plan' ORDER BY date")
    suspend fun dayTreesOfVersion(planVersionId: Long): List<PlanDayWithBlocks>
}
