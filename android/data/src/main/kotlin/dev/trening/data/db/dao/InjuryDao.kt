package dev.trening.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import dev.trening.data.db.entity.AccessoryProgressEntity
import dev.trening.data.db.entity.InjuryStateEntity
import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.PhaseDecisionEntity
import dev.trening.data.db.entity.RecoveryPhaseEntity
import dev.trening.data.db.entity.SafetyEventEntity
import dev.trening.data.db.entity.SpecializationTargetEntity
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.Side
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate

// T033 (DB 3.7-3.9). Dodaje se samo na kraj (README 5). Statusi i markeri se menjaju u istoj transakciji kao
// zavisni redovi (DB 5.5, 5.7); ovde su samo pojedinačni upisi i upiti, kompoziciju radi `tx/`.
@Dao
interface InjuryDao {
    @Insert
    suspend fun insertInjuryState(entity: InjuryStateEntity): Long

    @Insert
    suspend fun insertPhaseDecision(entity: PhaseDecisionEntity): Long

    @Insert
    suspend fun insertPainLog(entity: PainLogEntity): Long

    @Insert
    suspend fun insertSafetyEvent(entity: SafetyEventEntity): Long

    @Insert
    suspend fun insertRecoveryPhase(entity: RecoveryPhaseEntity): Long

    @Insert
    suspend fun insertSpecializationTarget(entity: SpecializationTargetEntity): Long

    @Insert
    suspend fun insertAccessoryProgress(entity: AccessoryProgressEntity): Long

    // --- injury_state ---

    @Update
    suspend fun updateInjuryState(entity: InjuryStateEntity): Int

    @Query("SELECT * FROM injury_state WHERE id = :id")
    suspend fun injuryState(id: Long): InjuryStateEntity?

    /** Aktivna epizoda regije (status nije `resolved`); najviše jedna (DB 1.6). */
    @Query("SELECT * FROM injury_state WHERE region = :region AND active_marker = 1")
    suspend fun activeInjury(region: BodyRegion): InjuryStateEntity?

    @Query("SELECT * FROM injury_state WHERE region = :region AND active_marker = 1")
    fun observeActiveInjury(region: BodyRegion): Flow<InjuryStateEntity?>

    /** Sve epizode regije, najnovija prva (istorija i prenos faze iz prethodne epizode). */
    @Query("SELECT * FROM injury_state WHERE region = :region ORDER BY activated_at DESC, id DESC")
    suspend fun injuryHistory(region: BodyRegion): List<InjuryStateEntity>

    // --- phase_decision ---

    @Update
    suspend fun updatePhaseDecision(entity: PhaseDecisionEntity): Int

    @Query("SELECT * FROM phase_decision WHERE id = :id")
    suspend fun phaseDecision(id: Long): PhaseDecisionEntity?

    /** Otvorene (`proposed`) odluke epizode, najviše po jedna za L i P. */
    @Query(
        "SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId AND open_marker = 1 " +
            "ORDER BY phase_kind",
    )
    suspend fun openPhaseDecisions(injuryStateId: Long): List<PhaseDecisionEntity>

    @Query(
        "SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId AND open_marker = 1 " +
            "ORDER BY phase_kind",
    )
    fun observeOpenPhaseDecisions(injuryStateId: Long): Flow<List<PhaseDecisionEntity>>

    @Query(
        "SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId AND phase_kind = :kind " +
            "AND open_marker = 1",
    )
    suspend fun openPhaseDecision(
        injuryStateId: Long,
        kind: PhaseKind,
    ): PhaseDecisionEntity?

    /** Potvrđene odluke epizode, od najstarije (istorija faza za engine). */
    @Query(
        "SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId AND status = 'confirmed' " +
            "ORDER BY decided_at, id",
    )
    suspend fun confirmedPhaseDecisions(injuryStateId: Long): List<PhaseDecisionEntity>

    /** Poslednja potvrđena odluka vrste faze: njen `to_phase` mora da je jednak kešu `injury_state.current_*_phase`. */
    @Query(
        "SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId AND phase_kind = :kind " +
            "AND status = 'confirmed' ORDER BY decided_at DESC, id DESC LIMIT 1",
    )
    suspend fun lastConfirmedPhaseDecision(
        injuryStateId: Long,
        kind: PhaseKind,
    ): PhaseDecisionEntity?

    // --- pain_log ---

    @Query("SELECT * FROM pain_log WHERE id = :id")
    suspend fun painLog(id: Long): PainLogEntity?

    /** Unos po prirodnom ključu `(reference_date, moment, region, side, location)`. */
    @Query(
        "SELECT * FROM pain_log WHERE reference_date = :referenceDate AND moment = :moment " +
            "AND region = :region AND side = :side AND location = :location",
    )
    suspend fun painLogByKey(
        referenceDate: LocalDate,
        moment: PainMoment,
        region: BodyRegion,
        side: Side,
        location: PainLocation,
    ): PainLogEntity?

    /**
     * Idempotentan upis po prirodnom ključu: novi red, ili izmena postojećeg koja čuva `id` i `logged_at`
     * (prvi unos, D45) a pomera `updated_at`. Posle poziva red se čita sa [painLogByKey].
     */
    @Suppress("LongParameterList")
    @Query(
        "INSERT INTO pain_log (reference_date, moment, region, side, location, score, rom, function_loss, " +
            "session_id, readiness_log_id, injury_state_id, exercise_code, note, logged_at, updated_at) " +
            "VALUES (:referenceDate, :moment, :region, :side, :location, :score, :rom, :functionLoss, " +
            ":sessionId, :readinessLogId, :injuryStateId, :exerciseCode, :note, :now, :now) " +
            "ON CONFLICT (reference_date, moment, region, side, location) DO UPDATE SET " +
            "score = excluded.score, rom = excluded.rom, function_loss = excluded.function_loss, " +
            "session_id = excluded.session_id, readiness_log_id = excluded.readiness_log_id, " +
            "injury_state_id = excluded.injury_state_id, exercise_code = excluded.exercise_code, " +
            "note = excluded.note, updated_at = excluded.updated_at",
    )
    suspend fun upsertPainLogByKey(
        referenceDate: LocalDate,
        moment: PainMoment,
        region: BodyRegion,
        side: Side,
        location: PainLocation,
        score: Int,
        rom: RomStatus?,
        functionLoss: FunctionLoss?,
        sessionId: Long?,
        readinessLogId: Long?,
        injuryStateId: Long?,
        exerciseCode: String?,
        note: String?,
        now: Instant,
    )

    /** Bol jednog dana treninga (svi momenti, strane i lokacije). */
    @Query("SELECT * FROM pain_log WHERE reference_date = :referenceDate ORDER BY moment, side, location")
    suspend fun painLogsForDate(referenceDate: LocalDate): List<PainLogEntity>

    /** Bol regije u zatvorenom opsegu datuma, hronološki (prozor pravila bola, F17). */
    @Query(
        "SELECT * FROM pain_log WHERE region = :region AND reference_date BETWEEN :from AND :to " +
            "ORDER BY reference_date, moment, side, location",
    )
    suspend fun painLogsBetween(
        region: BodyRegion,
        from: LocalDate,
        to: LocalDate,
    ): List<PainLogEntity>

    @Query(
        "SELECT * FROM pain_log WHERE region = :region AND reference_date BETWEEN :from AND :to " +
            "ORDER BY reference_date, moment, side, location",
    )
    fun observePainLogsBetween(
        region: BodyRegion,
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<PainLogEntity>>

    @Query("SELECT * FROM pain_log WHERE injury_state_id = :injuryStateId ORDER BY reference_date, moment, id")
    suspend fun painLogsForInjury(injuryStateId: Long): List<PainLogEntity>

    @Query("SELECT * FROM pain_log WHERE session_id = :sessionId ORDER BY moment, side, location")
    suspend fun painLogsForSession(sessionId: Long): List<PainLogEntity>

    // --- safety_event ---

    @Update
    suspend fun updateSafetyEvent(entity: SafetyEventEntity): Int

    @Query("SELECT * FROM safety_event WHERE id = :id")
    suspend fun safetyEvent(id: Long): SafetyEventEntity?

    /** Nerešeni događaji (blokiraju intenzivan rad i testove, DB 5.1), najstariji prvi. */
    @Query("SELECT * FROM safety_event WHERE resolved_at IS NULL ORDER BY occurred_at, id")
    suspend fun unresolvedSafetyEvents(): List<SafetyEventEntity>

    @Query("SELECT * FROM safety_event WHERE resolved_at IS NULL ORDER BY occurred_at, id")
    fun observeUnresolvedSafetyEvents(): Flow<List<SafetyEventEntity>>

    @Query("SELECT COUNT(*) FROM safety_event WHERE resolved_at IS NULL")
    suspend fun unresolvedSafetyEventCount(): Int

    // --- recovery_phase ---

    @Update
    suspend fun updateRecoveryPhase(entity: RecoveryPhaseEntity): Int

    @Query("SELECT * FROM recovery_phase WHERE id = :id")
    suspend fun recoveryPhase(id: Long): RecoveryPhaseEntity?

    /** Sve faze ciklusa po početku, uključujući spojene i odbijene. */
    @Query("SELECT * FROM recovery_phase WHERE cycle_id = :cycleId ORDER BY planned_start_date, id")
    suspend fun recoveryPhasesForCycle(cycleId: Long): List<RecoveryPhaseEntity>

    @Query("SELECT * FROM recovery_phase WHERE cycle_id = :cycleId ORDER BY planned_start_date, id")
    fun observeRecoveryPhasesForCycle(cycleId: Long): Flow<List<RecoveryPhaseEntity>>

    /** Faze koje važe (`scheduled`, `active`) po početku. */
    @Query(
        "SELECT * FROM recovery_phase WHERE cycle_id = :cycleId AND status IN ('scheduled','active') " +
            "ORDER BY planned_start_date, id",
    )
    suspend fun effectiveRecoveryPhases(cycleId: Long): List<RecoveryPhaseEntity>

    /** Otvoren (`proposed`) predlog faze ciklusa; najviše jedan (DB 1.6). */
    @Query("SELECT * FROM recovery_phase WHERE cycle_id = :cycleId AND open_marker = 1")
    suspend fun openRecoveryPhase(cycleId: Long): RecoveryPhaseEntity?

    /**
     * Guard iz DB 5.7: broj parova faza istog ciklusa u stanju `scheduled`/`active` sa preklopljenim datumima.
     * Mora biti 0 pre commit-a spajanja (spojena faza dobija `merged`, pa ne ulazi u par).
     */
    @Query(
        "SELECT COUNT(*) FROM recovery_phase a JOIN recovery_phase b " +
            "ON a.cycle_id = b.cycle_id AND a.id < b.id " +
            "WHERE a.cycle_id = :cycleId AND a.status IN ('scheduled','active') " +
            "AND b.status IN ('scheduled','active') " +
            "AND a.planned_start_date <= b.planned_end_date AND b.planned_start_date <= a.planned_end_date",
    )
    suspend fun overlappingRecoveryPhasePairs(cycleId: Long): Int

    // --- specialization_target ---

    @Query("SELECT * FROM specialization_target WHERE id = :id")
    suspend fun specializationTarget(id: Long): SpecializationTargetEntity?

    /** Aktivni prioriteti, po grupi (najviše jedan po grupi, DB 1.6). */
    @Query("SELECT * FROM specialization_target WHERE active_marker = 1 ORDER BY muscle_group")
    suspend fun activeSpecializationTargets(): List<SpecializationTargetEntity>

    @Query("SELECT * FROM specialization_target WHERE active_marker = 1 ORDER BY muscle_group")
    fun observeActiveSpecializationTargets(): Flow<List<SpecializationTargetEntity>>

    /** Istorija prioriteta jedne grupe, najnoviji prvi (promena = nov red, stari se deaktivira). */
    @Query("SELECT * FROM specialization_target WHERE muscle_group = :muscleGroup ORDER BY activated_at DESC, id DESC")
    suspend fun specializationHistory(muscleGroup: MuscleGroup): List<SpecializationTargetEntity>

    /** Deaktivira red (skida marker): pre upisa novog reda iste grupe, u istoj transakciji. */
    @Query(
        "UPDATE specialization_target SET active_marker = NULL, deactivated_at = :at, version = version + 1 " +
            "WHERE id = :id AND active_marker = 1",
    )
    suspend fun deactivateSpecializationTarget(
        id: Long,
        at: Instant,
    ): Int

    // --- accessory_progress ---

    @Update
    suspend fun updateAccessoryProgress(entity: AccessoryProgressEntity): Int

    @Query("SELECT * FROM accessory_progress WHERE id = :id")
    suspend fun accessoryProgress(id: Long): AccessoryProgressEntity?

    /** Otvoreni (`proposed`) predlozi dodatnih vežbi, po vežbi i varijanti. */
    @Query("SELECT * FROM accessory_progress WHERE open_marker = 1 ORDER BY exercise_code, variant_code")
    suspend fun openAccessoryProposals(): List<AccessoryProgressEntity>

    @Query("SELECT * FROM accessory_progress WHERE open_marker = 1 ORDER BY exercise_code, variant_code")
    fun observeOpenAccessoryProposals(): Flow<List<AccessoryProgressEntity>>

    @Query(
        "SELECT * FROM accessory_progress WHERE exercise_code = :exerciseCode AND variant_code = :variantCode " +
            "AND open_marker = 1",
    )
    suspend fun openAccessoryProposal(
        exerciseCode: String,
        variantCode: String,
    ): AccessoryProgressEntity?

    /** Važeća (poslednja potvrđena) preskripcija po vežbi i varijanti; `effective_from` ne sme biti posle [on]. */
    @Query(
        "SELECT * FROM accessory_progress WHERE exercise_code = :exerciseCode AND variant_code = :variantCode " +
            "AND status = 'confirmed' AND effective_from <= :on " +
            "ORDER BY effective_from DESC, id DESC LIMIT 1",
    )
    suspend fun currentAccessory(
        exerciseCode: String,
        variantCode: String,
        on: LocalDate,
    ): AccessoryProgressEntity?

    /** Sve važeće preskripcije: za svaku vežbu i varijantu najnovija potvrđena do datuma [on]. */
    @Query(
        "SELECT a.* FROM accessory_progress a WHERE a.status = 'confirmed' AND a.effective_from <= :on " +
            "AND a.id = (SELECT b.id FROM accessory_progress b WHERE b.exercise_code = a.exercise_code " +
            "AND b.variant_code = a.variant_code AND b.status = 'confirmed' AND b.effective_from <= :on " +
            "ORDER BY b.effective_from DESC, b.id DESC LIMIT 1) " +
            "ORDER BY a.exercise_code, a.variant_code",
    )
    suspend fun currentAccessories(on: LocalDate): List<AccessoryProgressEntity>

    /** Revizije jedne vežbe i varijante, najnovija prva (istorija progresije). */
    @Query(
        "SELECT * FROM accessory_progress WHERE exercise_code = :exerciseCode AND variant_code = :variantCode " +
            "ORDER BY effective_from DESC, id DESC",
    )
    suspend fun accessoryHistory(
        exerciseCode: String,
        variantCode: String,
    ): List<AccessoryProgressEntity>

    // --- uzrok revizije plana (T059, DB 5.4 korak 9) ---

    /** Predlog faze pokazuje na reviziju plana koja ga sprovodi; samo dok je otvoren. */
    @Query("UPDATE phase_decision SET plan_version_id = :planVersionId WHERE id = :id AND status = 'proposed'")
    suspend fun linkPhaseDecisionToPlan(
        id: Long,
        planVersionId: Long,
    ): Int

    /**
     * Odluka o predlogu faze (potvrda, odbijanje, zastarelost): status, marker, trenutak, ko, reviziju plana i
     * `effective_from` (ostaje ako je već zadat) u jednom upisu; 0 = `stale`.
     */
    @Query(
        "UPDATE phase_decision SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "plan_version_id = COALESCE(:planVersionId, plan_version_id), " +
            "effective_from = COALESCE(effective_from, :effectiveFrom), version = version + 1 " +
            "WHERE id = :id AND version = :expectedVersion AND status = 'proposed'",
    )
    suspend fun decidePhaseDecision(
        id: Long,
        expectedVersion: Int,
        status: DecisionStatus,
        now: Instant,
        by: ChangeSource,
        planVersionId: Long?,
        effectiveFrom: LocalDate?,
    ): Int

    /** Predlog prelazne faze pokazuje na reviziju plana koja ga sprovodi; samo dok je otvoren. */
    @Query("UPDATE recovery_phase SET plan_version_id = :planVersionId WHERE id = :id AND status = 'proposed'")
    suspend fun linkRecoveryPhaseToPlan(
        id: Long,
        planVersionId: Long,
    ): Int

    /** Odluka o predlogu prelazne faze (`scheduled`, `rejected`, `cancelled`); 0 = `stale`. */
    @Query(
        "UPDATE recovery_phase SET status = :status, open_marker = NULL, decided_at = :now, decided_by = :by, " +
            "plan_version_id = COALESCE(:planVersionId, plan_version_id), version = version + 1 " +
            "WHERE id = :id AND version = :expectedVersion AND status = 'proposed'",
    )
    suspend fun decideRecoveryPhase(
        id: Long,
        expectedVersion: Int,
        status: RecoveryStatus,
        now: Instant,
        by: ChangeSource,
        planVersionId: Long?,
    ): Int

    /** Predlozi faze vezani za reviziju plana (uzrok revizije, DB 5.4 korak 9). */
    @Query("SELECT * FROM phase_decision WHERE plan_version_id = :planVersionId ORDER BY id")
    suspend fun phaseDecisionsOfPlan(planVersionId: Long): List<PhaseDecisionEntity>

    /** Prelazne faze vezane za reviziju plana (uzrok revizije, DB 5.4 korak 9). */
    @Query("SELECT * FROM recovery_phase WHERE plan_version_id = :planVersionId ORDER BY id")
    suspend fun recoveryPhasesOfPlan(planVersionId: Long): List<RecoveryPhaseEntity>

    // --- bol log, Lakat i odluke o fazi (T080, DB 3.7) ---

    /** Sve odluke epizode (svi statusi), od najstarije; za istoriju i dokaz koji je već iskorišćen. */
    @Query("SELECT * FROM phase_decision WHERE injury_state_id = :injuryStateId ORDER BY proposed_at, id")
    suspend fun phaseDecisionsOfInjury(injuryStateId: Long): List<PhaseDecisionEntity>

    /** Keš L faze (DB 3.7 invarijanta) u istoj transakciji kao potvrda odluke; pomera verziju epizode. */
    @Query(
        "UPDATE injury_state SET current_l_phase = :phase, l_phase_since = :since, updated_at = :now, " +
            "version = version + 1 WHERE id = :id",
    )
    suspend fun applyElbowPhase(
        id: Long,
        phase: ElbowPhase,
        since: LocalDate,
        now: Instant,
    ): Int

    /** Keš P faze (DB 3.7 invarijanta) u istoj transakciji kao potvrda odluke; pomera verziju epizode. */
    @Query(
        "UPDATE injury_state SET current_p_phase = :phase, p_phase_since = :since, updated_at = :now, " +
            "version = version + 1 WHERE id = :id",
    )
    suspend fun applyDipsPhase(
        id: Long,
        phase: DipsPhase,
        since: LocalDate,
        now: Instant,
    ): Int

    /** Isključivanje režima (`resolved`, PRD F7.1): marker se skida; 0 = zastarela verzija. */
    @Query(
        "UPDATE injury_state SET status = 'resolved', active_marker = NULL, resolved_on = :on, resolved_at = :now, " +
            "updated_at = :now, version = version + 1 WHERE id = :id AND version = :expectedVersion " +
            "AND status <> 'resolved'",
    )
    suspend fun resolveInjuryState(
        id: Long,
        expectedVersion: Int,
        on: LocalDate,
        now: Instant,
    ): Int
}
