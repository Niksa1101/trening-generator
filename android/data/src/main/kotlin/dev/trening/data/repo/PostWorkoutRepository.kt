package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.PlanItemEntity
import dev.trening.data.db.entity.SessionEntity
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.data.db.relation.PlanBlockWithItems
import dev.trening.data.db.relation.PlanDayWithBlocks
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.fromCode
import dev.trening.engine.session.setTarget
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

/**
 * Unos posle treninga (T076, PRD F5.5, F16.1): session RPE, trajanje, RIR poslednje relevantne radne serije po
 * glavnoj vežbi, EMOM tehnika, bol posle treninga i razlog za nezabeležene serije. Upis je jedna Room transakcija
 * i prirodno idempotentan (isti odgovori daju isto stanje, bez novih redova i bez novog `version` kad se ništa ne
 * menja). Posle upisa se trend procenjuje ([ReactiveDeloadRepository]); neuspeh procene nikad ne poništava unos.
 *
 * Nema sata: [now] i datumi dolaze od pozivaoca (`AppClock`). Zdravstveni podaci se ne loguju.
 */
class PostWorkoutRepository(
    private val db: TreningDatabase,
    private val checkIns: CheckInRepository,
    private val reactive: ReactiveDeloadRepository,
) {
    private val sessions get() = db.sessionDao()
    private val injuries get() = db.injuryDao()
    private val tolerances = SessionTolerances(db)

    /** Šta se pita za sesiju na [date] i šta je već sačuvano (samo čitanje). */
    suspend fun setup(date: LocalDate): PostWorkoutSetup {
        val pain = checkIns.painSpecs(date)
        return db.withTransaction { readSetup(date, pain) }
    }

    /**
     * Upis odgovora za [date]. Sesija mora biti `completed` ili `partial`; inače se ništa ne upisuje. [today] je
     * današnji datum (od njega važi predlog rasterećenja).
     */
    suspend fun save(
        date: LocalDate,
        answers: PostWorkoutAnswers,
        now: Instant,
        today: LocalDate,
    ): PostWorkoutOutcome {
        require(answers.sessionRpe in RPE) { "Session RPE je van opsega 1-10" }
        require(answers.durationMin == null || answers.durationMin in DURATION) { "Trajanje je van opsega" }
        require(answers.rir.values.all { it in RIR }) { "RIR je van opsega 0-10" }
        require(answers.pain.all { it.score in PAIN }) { "Bol je van opsega 0-10" }
        val pain = checkIns.painSpecs(date)
        val written = db.withTransaction { write(date, answers, now) }
        val setup = db.withTransaction { readSetup(date, pain) }
        if (!written) return PostWorkoutOutcome.NotFinished(setup)
        val result =
            try {
                reactive.evaluate(date, today, now)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                ReactiveResult.Failed
            }
        if (result == ReactiveResult.NoTrigger) {
            try {
                TrainingMaxRevisionRepository(db).evaluate(date, today, now)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Unos i odluka o oporavku su već sačuvani.
            }
        }
        return PostWorkoutOutcome.Saved(setup, result)
    }

    // region upis

    private suspend fun write(
        date: LocalDate,
        answers: PostWorkoutAnswers,
        now: Instant,
    ): Boolean {
        val session = sessions.sessionOn(date) ?: return false
        if (session.status != SessionStatus.COMPLETED && session.status != SessionStatus.PARTIAL) return false
        val tree = sessions.snapshotOfSession(session.id) ?: return false
        val logs = sessions.setLogsOfSession(session.id)
        val questions = rirQuestions(tree, logs)
        val unrecorded = unrecorded(tree, logs)
        require(unrecorded.isEmpty() || answers.skipReason != null) { "Razlog za nezabeležene serije je obavezan" }
        saveSession(session, answers, now)
        saveRir(session, questions, answers)
        saveTechnique(session, tree, answers)
        saveUnrecorded(session, unrecorded, answers.skipReason, now)
        savePain(session, answers, now)
        return true
    }

    private suspend fun saveSession(
        session: SessionEntity,
        answers: PostWorkoutAnswers,
        now: Instant,
    ) {
        if (session.sessionRpe == answers.sessionRpe && session.durationMin == answers.durationMin) return
        check(sessions.savePostWorkout(session.id, session.version, answers.sessionRpe, answers.durationMin, now) == 1)
    }

    /** RIR ide na poslednju relevantnu radnu seriju; ostale serije iste stavke nisu referentne. */
    private suspend fun saveRir(
        session: SessionEntity,
        questions: List<RirQuestion>,
        answers: PostWorkoutAnswers,
    ) {
        val reference = questions.associate { it.planItemId to it.setIndex }
        val logs = sessions.setLogsOfSession(session.id).filter { it.planItemId in reference }
        for (log in logs) {
            val isReference = reference[log.planItemId] == log.setIndex
            val rir = if (isReference) answers.rir[log.planItemId] ?: log.rir else log.rir
            if (log.rir == rir && log.isRirReference == (isReference && rir != null)) continue
            sessions.upsertSetLog(log.copy(rir = rir, isRirReference = isReference && rir != null))
        }
    }

    /** "Intervali bez gubitka tehnike": isti odgovor važi za sve urađene serije EMOM blokova dana. */
    private suspend fun saveTechnique(
        session: SessionEntity,
        tree: PlanDayWithBlocks,
        answers: PostWorkoutAnswers,
    ) {
        val ok = answers.emomTechniqueOk ?: return
        val emom =
            tree.blocks
                .filter { it.block.kind == BlockKind.EMOM }
                .flatMap { b -> b.items.map { it.id } }
                .toSet()
        sessions
            .setLogsOfSession(session.id)
            .filter { it.planItemId in emom && it.done && it.techniqueOk != ok }
            .forEach { sessions.upsertSetLog(it.copy(techniqueOk = ok)) }
    }

    /** Nezabeležene serije dobijaju preskok sa razlogom (F5.2); već zabeležene se ne diraju. */
    private suspend fun saveUnrecorded(
        session: SessionEntity,
        unrecorded: List<Unrecorded>,
        reason: SkipReason?,
        now: Instant,
    ) {
        if (reason == null) return
        for (set in unrecorded) {
            val target = setTarget(set.item.toSessionItem(), set.index)
            sessions.upsertSetLog(
                SetLogEntity(
                    planItemId = set.item.id,
                    sessionId = session.id,
                    setIndex = set.index,
                    targetReps = target.reps,
                    targetDurationSec = target.durationSec,
                    done = false,
                    skipReason = reason,
                    loggedAt = now,
                    updatedAt = now,
                ),
            )
        }
    }

    private suspend fun savePain(
        session: SessionEntity,
        answers: PostWorkoutAnswers,
        now: Instant,
    ) {
        val active = db.todayDao().activeInjuries()
        val kept =
            answers.pain.map { pain ->
                injuries.upsertPainLogByKey(
                    referenceDate = session.localDate,
                    moment = PainMoment.POSLE,
                    region = pain.region,
                    side = pain.side,
                    location = pain.location,
                    score = pain.score,
                    rom = null,
                    functionLoss = null,
                    sessionId = session.id,
                    readinessLogId = null,
                    injuryStateId = active.firstOrNull { it.region == pain.region }?.id,
                    exerciseCode = null,
                    note = null,
                    now = now,
                )
                checkNotNull(
                    injuries.painLogByKey(session.localDate, PainMoment.POSLE, pain.region, pain.side, pain.location),
                ).id
            }
        sessions.deletePostTrainingPainExcept(session.localDate, kept)
    }

    // endregion

    // region čitanje

    private suspend fun readSetup(
        date: LocalDate,
        pain: List<PainSpec>,
    ): PostWorkoutSetup {
        val session = sessions.sessionOn(date)
        val tree = session?.let { sessions.snapshotOfSession(it.id) }
        val logs = session?.let { sessions.setLogsOfSession(it.id) }.orEmpty()
        val questions = tree?.let { rirQuestions(it, logs) }.orEmpty()
        val saved = session?.takeIf { it.sessionRpe != null }?.let { savedAnswers(it, questions, logs) }
        return PostWorkoutSetup(
            date = date,
            sessionStatus = session?.status,
            rirQuestions = questions,
            hasEmom = tree?.blocks.orEmpty().any { b -> b.block.kind == BlockKind.EMOM && b.hasDoneSet(logs) },
            unrecordedSets = tree?.let { unrecorded(it, logs).size } ?: 0,
            pain = pain,
            suggestedDurationMin = session?.let(::suggestedDuration),
            saved = saved,
        )
    }

    private suspend fun savedAnswers(
        session: SessionEntity,
        questions: List<RirQuestion>,
        logs: List<SetLogEntity>,
    ): PostWorkoutAnswers {
        val emom = logs.filter { it.techniqueOk != null }.map { it.techniqueOk }
        return PostWorkoutAnswers(
            sessionRpe = checkNotNull(session.sessionRpe),
            durationMin = session.durationMin,
            rir = questions.mapNotNull { q -> q.rir?.let { q.planItemId to it } }.toMap(),
            emomTechniqueOk = if (emom.isEmpty()) null else emom.all { it == true },
            pain =
                sessions
                    .postTrainingPainOn(
                        session.localDate,
                    ).map { PostPain(it.region, it.location, it.score, it.side) },
        )
    }

    private fun suggestedDuration(session: SessionEntity): Int? {
        val start = session.startedAt ?: return null
        val end = session.endedAt ?: return null
        val minutes = Duration.between(start, end).toMinutes()
        return minutes.takeIf { it in DURATION.first.toLong()..DURATION.last.toLong() }?.toInt()
    }

    private fun PlanBlockWithItems.hasDoneSet(logs: List<SetLogEntity>): Boolean {
        val ids = items.map { it.id }.toSet()
        return logs.any { it.planItemId in ids && it.done }
    }

    /** Za svaku glavnu vežbu (najviše [MAX_RIR_QUESTIONS]) poslednja urađena serija radnog bloka. */
    private fun rirQuestions(
        tree: PlanDayWithBlocks,
        logs: List<SetLogEntity>,
    ): List<RirQuestion> {
        val done = logs.filter { it.done }.groupBy { it.planItemId }
        val last = mutableMapOf<ExerciseCode, RirQuestion>()
        for (block in tree.blocks
            .filter {
                it.block.kind in SessionTolerances.RIR_KINDS
            }.sortedBy { it.block.position }) {
            for (item in block.items.filter(SessionTolerances::isMain).sortedBy { it.position }) {
                val code = fromCode<ExerciseCode>(item.exerciseCode) ?: continue
                val latest = done[item.id].orEmpty().maxByOrNull { it.setIndex } ?: continue
                last[code] = RirQuestion(code, item.id, latest.setIndex, item.targetRir, latest.rir)
            }
        }
        return last.values.toList().take(MAX_RIR_QUESTIONS)
    }

    private class Unrecorded(
        val item: PlanItemEntity,
        val index: Int,
    )

    private fun unrecorded(
        tree: PlanDayWithBlocks,
        logs: List<SetLogEntity>,
    ): List<Unrecorded> {
        val known = logs.map { it.planItemId to it.setIndex }.toSet()
        return tree.blocks.sortedBy { it.block.position }.flatMap { block ->
            block.items.sortedBy { it.position }.flatMap { item ->
                tolerances.setIndexes(block, item).filter { (item.id to it) !in known }.map { Unrecorded(item, it) }
            }
        }
    }

    // endregion

    private companion object {
        val RPE = 1..10
        val RIR = 0..10
        val PAIN = 0..10
        val DURATION = 1..600
        const val MAX_RIR_QUESTIONS = 4
    }
}
