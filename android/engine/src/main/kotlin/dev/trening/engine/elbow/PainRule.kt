package dev.trening.engine.elbow

import dev.trening.engine.calendar.diffDays
import dev.trening.engine.calendar.toDayNumber
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import kotlinx.serialization.Serializable

// Pravilo bola (Sistem 13.4, 13.6; PRD F7.7-F7.8; TECH 4.6; D39-engine). Port `elbow/pain-rule.ts`.
//  - prozor: od poslednje potvrdjene promene te vrste (ili pocetka ciklusa) do `today`,
//  - po treningu: gori lakat i gora strana (max skora), posebno `tokom` (T) i `sutradan` (S),
//  - trening: nazad ako T > 5, S > 5 ili S >= T + 3 ("gore ceo dan"); ponovi ako T ili S 4-5 ili S > T
//    ("malo gore, prodje do podne"); inace napred (<= 3 tokom, isto ili bolje sutradan),
//  - odluka po najgorem treningu; napred i ponovi tek posle >= 14 dana i unosa za >= 3 treninga, nazad odmah
//    (bezbednost). NAPRED zahteva oba unosa za svaki relevantan trening (AT12),
//  - L: nazad jednu fazu (najnize L0); P: jednu fazu nazad (iz P2-P4 nikad direktno na P0),
//  - unos sa vezbom iz porodice propadanja (ili pred-vezbe) vazi samo za P, sa drugom vezbom samo za L, bez vezbe
//    za obe.
// Legacy (TS 1.1.0) poznaje samo trenutke `tokom` i `sutradan`; ostale vrednosti `PainMoment` (v2) se ovde ne broje.

/** Pragovi iz Sistema 13.4. */
object PainRule {
    /** <= 3 tokom -> napred. */
    const val OK_MAX: Int = 3

    /** 4-5 -> ponovi; > 5 -> nazad. */
    const val REPEAT_MAX: Int = 5

    /** Sutradan gore za >= 3 = "gore ceo dan" -> nazad; 1-2 = "malo gore, prodje do podne" -> ponovi. */
    const val WORSE_ALL_DAY: Int = 3
    const val MIN_DAYS: Int = PHASE_MIN_DAYS
    const val MIN_TRAININGS: Int = 3

    /** Najveci skor bola (0-10). */
    const val SCORE_MAX: Int = 10
}

/** Unosi jednog treninga zbijeni u jednu odluku. */
@Serializable
data class TrainingPain(
    val planDayId: String,
    val date: String,
    /** Gori lakat i gora strana tokom treninga (`null` = nema unosa). */
    val during: Int? = null,
    /** Gori lakat i gora strana sutradan ujutru. */
    val nextDay: Int? = null,
    val decision: PhaseDecisionKind,
    val ids: List<String>,
) {
    internal val hasBothPainLogs: Boolean get() = during != null && nextDay != null
}

/** Tezina odluke za poredjenje treninga (napred < ponovi < nazad). */
private fun severity(decision: PhaseDecisionKind): Int =
    when (decision) {
        PhaseDecisionKind.NAZAD -> 2
        PhaseDecisionKind.PONOVI -> 1
        else -> 0
    }

/** Odluka za jedan trening (Sistem 13.4). */
fun classifyTraining(
    during: Int?,
    nextDay: Int?,
): PhaseDecisionKind {
    val t = during ?: nextDay ?: 0
    val s = nextDay
    return when {
        t > PainRule.REPEAT_MAX || (s != null && s > PainRule.REPEAT_MAX) -> PhaseDecisionKind.NAZAD
        during != null && s != null && s - during >= PainRule.WORSE_ALL_DAY -> PhaseDecisionKind.NAZAD
        t > PainRule.OK_MAX || (s != null && s > PainRule.OK_MAX) -> PhaseDecisionKind.PONOVI
        during != null && s != null && s > during -> PhaseDecisionKind.PONOVI
        else -> PhaseDecisionKind.NAPRED
    }
}

/** Unos bez vezbe vazi za obe vrste; propadanje i pred-vezbe samo za P, ostale vezbe samo za L. */
private fun relevant(
    kind: PhaseKind,
    exercise: ExerciseCode?,
): Boolean {
    if (exercise == null) return true
    val family = getExercise(exercise).family
    val dips = family == ExerciseFamily.PROPADANJE || family == ExerciseFamily.P_PREVEZBA
    return if (kind == PhaseKind.P) dips else !dips
}

/** Mutabilni zbir jednog treninga dok se unosi skupljaju. */
private class TrainingAcc(
    var date: String,
) {
    var during: Int? = null
    var nextDay: Int? = null
    val ids = mutableListOf<String>()
}

/**
 * Unosi grupisani po treningu (`planDayId`), sa odlukom po treningu; poredjani po datumu pa po `planDayId`.
 * Skor van 0-10 je `EngineException("invalid_input")`.
 */
fun trainingPains(
    logs: List<PainLogEntry>,
    kind: PhaseKind,
): List<TrainingPain> {
    val byDay = LinkedHashMap<String, TrainingAcc>()
    for (l in logs) {
        if (l.score < 0 || l.score > PainRule.SCORE_MAX) {
            throw EngineException("invalid_input", "Skor bola mora biti 0–10, dobijeno ${l.score}")
        }
        if (!relevant(kind, l.exerciseCode)) continue
        if (l.moment != PainMoment.TOKOM && l.moment != PainMoment.SUTRADAN) continue
        val acc = byDay.getOrPut(l.planDayId) { TrainingAcc(l.date) }
        if (l.moment == PainMoment.TOKOM) {
            acc.during = maxOf(acc.during ?: 0, l.score)
        } else {
            acc.nextDay = maxOf(acc.nextDay ?: 0, l.score)
        }
        if (l.date < acc.date) acc.date = l.date
        acc.ids += l.id
    }
    return byDay
        .map { (planDayId, a) ->
            TrainingPain(planDayId, a.date, a.during, a.nextDay, classifyTraining(a.during, a.nextDay), a.ids.sorted())
        }.sortedWith(compareBy({ it.date }, { it.planDayId }))
}

private fun peakScore(t: TrainingPain): Int = maxOf(t.during ?: 0, t.nextDay ?: 0)

private fun isWorse(
    t: TrainingPain,
    w: TrainingPain,
): Boolean {
    val st = severity(t.decision)
    val sw = severity(w.decision)
    if (st != sw) return st > sw
    val pt = peakScore(t)
    val pw = peakScore(w)
    return pt > pw || (pt == pw && t.date >= w.date)
}

/** Najgori trening: tezina odluke, pa najveci skor, pa najkasniji. */
fun worstTraining(trainings: List<TrainingPain>): TrainingPain? {
    var w: TrainingPain? = null
    for (t in trainings) {
        val current = w
        if (current == null || isWorse(t, current)) w = t
    }
    return w
}

/** Predlog za jednu vrstu faze (L ili P); `null` = nema predloga. */
fun proposePhaseFor(
    kind: PhaseKind,
    painLogs: List<PainLogEntry>,
    history: List<PhaseHistoryEntry>,
    today: String,
    options: ProposeOptions,
): PhaseProposal? =
    phaseCandidate(kind, painLogs, history, today, options)
        ?.takeIf { it.proposal.decision != PhaseDecisionKind.NAPRED || it.trainings.all(TrainingPain::hasBothPainLogs) }
        ?.proposal

/** Kandidat po pragu bola. `evaluateInjury` koristi treninge da prijavi koja evidencija nedostaje. */
internal data class PhaseCandidate(
    val proposal: PhaseProposal,
    val trainings: List<TrainingPain>,
)

internal fun phaseCandidate(
    kind: PhaseKind,
    painLogs: List<PainLogEntry>,
    history: List<PhaseHistoryEntry>,
    today: String,
    options: ProposeOptions,
): PhaseCandidate? {
    toDayNumber(today)
    toDayNumber(options.startDate)
    val start = options.startPhases
    val isElbow = kind == PhaseKind.L
    val order: List<String> = if (isElbow) ElbowPhase.entries.map { it.code } else DipsPhase.entries.map { it.code }
    var windowStart = options.startDate
    var from: String = if (isElbow) (start?.elbow ?: ElbowPhase.L0).code else (start?.dips ?: DipsPhase.P0).code
    for (h in history) {
        if (h.effectiveFrom > today || h.effectiveFrom < windowStart) continue
        from =
            when {
                isElbow && h is PhaseHistoryEntry.Elbow -> h.phase.code
                !isElbow && h is PhaseHistoryEntry.Dips -> h.phase.code
                else -> continue
            }
        windowStart = h.effectiveFrom
    }
    val trainings = trainingPains(painLogs.filter { it.date >= windowStart && it.date <= today }, kind)
    val worst = worstTraining(trainings) ?: return null
    val decision = worst.decision
    val enoughData = diffDays(windowStart, today) >= PainRule.MIN_DAYS && trainings.size >= PainRule.MIN_TRAININGS
    if (decision != PhaseDecisionKind.NAZAD && !enoughData) return null
    val idx = order.indexOf(from)
    val to =
        when (decision) {
            // Posle L4 / P4 nema sledece faze (F7.11).
            PhaseDecisionKind.NAPRED -> order.getOrNull(idx + 1) ?: return null
            PhaseDecisionKind.NAZAD -> order[maxOf(0, idx - 1)]
            else -> from
        }
    val decisive = if (decision == PhaseDecisionKind.NAPRED) trainings else trainings.filter { it.decision == decision }
    return PhaseCandidate(
        proposal =
            PhaseProposal(
                kind = kind,
                from = from,
                to = to,
                decision = decision,
                evidence = decisive.flatMap { it.ids }.sorted(),
                worst = WorstTraining(worst.planDayId, worst.date, worst.during, worst.nextDay),
                windowStart = windowStart,
                trainings = trainings.size,
            ),
        trainings = trainings,
    )
}

/**
 * Predlozi promene L i P faze (Sistem 13.4, TS `proposePhase`), nezavisno jedan od drugog (PRD F7.8): prvo L pa P.
 * [today] je ISO datum procene.
 */
fun proposePhase(
    painLogs: List<PainLogEntry>,
    history: List<PhaseHistoryEntry>,
    today: String,
    options: ProposeOptions,
): List<PhaseProposal> =
    listOf(PhaseKind.L, PhaseKind.P).mapNotNull {
        proposePhaseFor(it, painLogs, history, today, options)
    }
