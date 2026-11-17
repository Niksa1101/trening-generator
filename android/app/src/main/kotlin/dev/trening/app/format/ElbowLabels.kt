package dev.trening.app.format

import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.Side

// Lakat rezim u UI-ju (PRD F7.7-F7.9): nazivi i ciste funkcije forme bola. Port `elbow.ts`.

object ElbowLabels {
    fun painMoment(moment: PainMoment): String =
        when (moment) {
            PainMoment.PRE_TRENINGA -> "Pre treninga"
            PainMoment.TOKOM -> "Tokom treninga"
            PainMoment.POSLE -> "Posle treninga"
            PainMoment.SUTRADAN -> "Sutradan ujutru"
        }

    fun side(side: Side): String =
        when (side) {
            Side.LEVI -> "Levi"
            Side.DESNI -> "Desni"
            Side.OBE -> "Oba"
        }

    fun location(location: PainLocation): String =
        when (location) {
            PainLocation.SPOLJA -> "spolja (teniski)"
            PainLocation.UNUTRA -> "unutra (golferski)"
            PainLocation.OPSTE -> "opšte"
        }

    fun phaseKind(kind: PhaseKind): String =
        when (kind) {
            PhaseKind.L -> "L faza (lakat)"
            PhaseKind.P -> "P faza (propadanje)"
        }

    fun phaseDecision(decision: PhaseDecisionKind): String =
        when (decision) {
            PhaseDecisionKind.NAPRED -> "Napred"
            PhaseDecisionKind.PONOVI -> "Ponovi fazu"
            PhaseDecisionKind.NAZAD -> "Nazad"
            PhaseDecisionKind.POCETNA -> "Početna faza"
            PhaseDecisionKind.RUCNO -> "Ručno pooštravanje"
        }

    /** "L1 → L2" ili "L1 (ponovo)". */
    fun phaseChange(
        from: String,
        to: String,
    ): String = if (from == to) "$from (ponovo)" else "$from → $to"
}

/** Jedno od cetiri merenja forme (F7.7): ruka x strana lakta. */
data class PainCell(
    val arm: Side,
    val side: PainLocation,
)

/** Ozbiljnost po Sistemu 13.4: <= 3 u redu, 4-5 oprez, > 5 previse. */
enum class PainSeverity { NIZAK, SREDNJI, VISOK }

/** Skorovi forme bola po celiji (0-10). */
typealias PainScores = Map<PainCell, Int>

/** Unos bola za pocetno stanje forme (podskup `pain_log`). */
data class PainLogLike(
    val planDayId: String,
    val moment: PainMoment,
    val arm: Side,
    val side: PainLocation,
    val score: Int,
    val exerciseCode: String?,
    val note: String?,
)

data class PainFormInitial(
    val scores: PainScores,
    val exerciseCode: String?,
    val note: String,
    /** Da li za ovaj trening i moment vec postoji bar jedan unos. */
    val existing: Boolean,
)

data class PainFormState(
    val planDayId: String,
    val moment: PainMoment,
    val scores: PainScores,
    val exerciseCode: String?,
    val note: String,
)

data class PainPayload(
    val planDayId: String,
    val moment: PainMoment,
    val arm: Side,
    val side: PainLocation,
    val score: Int,
    val exerciseCode: String?,
    val note: String?,
)

data class WorstPain(
    val arm: Side,
    val side: PainLocation,
    val score: Int,
)

object PainForm {
    private const val MAX_SCORE = 10

    /** Cetiri merenja (F7.7): levi/desni x spolja/unutra, ovim redom. */
    val CELLS: List<PainCell> =
        listOf(
            PainCell(Side.LEVI, PainLocation.SPOLJA),
            PainCell(Side.LEVI, PainLocation.UNUTRA),
            PainCell(Side.DESNI, PainLocation.SPOLJA),
            PainCell(Side.DESNI, PainLocation.UNUTRA),
        )

    fun emptyScores(): PainScores = CELLS.associateWith { 0 }

    /** Ogranici skor na ceo broj 0-10 (klizac, dugmad -/+). */
    fun clamp(n: Int): Int = n.coerceIn(0, MAX_SCORE)

    /** Decimalan unos (npr. 3.6) se zaokruzuje; NaN i beskonacno daju 0. */
    fun clamp(n: Double): Int = if (n.isFinite()) clamp(Math.round(n).toInt()) else 0

    /** Postojeci unosi jednog treninga i momenta -> pocetno stanje forme (nedostajuce celije = 0). */
    fun initial(
        logs: List<PainLogLike>,
        planDayId: String,
        moment: PainMoment,
    ): PainFormInitial {
        val mine = logs.filter { it.planDayId == planDayId && it.moment == moment }
        val scores = emptyScores().toMutableMap()
        for (l in mine) scores[PainCell(l.arm, l.side)] = clamp(l.score)
        return PainFormInitial(
            scores = scores,
            exerciseCode = mine.firstOrNull { !it.exerciseCode.isNullOrEmpty() }?.exerciseCode,
            note = mine.firstOrNull { !it.note.isNullOrEmpty() }?.note ?: "",
            existing = mine.isNotEmpty(),
        )
    }

    /** Stanje forme -> 4 unosa `pain_log`; prazna beleska i vezba su `null` (D49-ui). */
    fun toPayloads(state: PainFormState): List<PainPayload> {
        val note = state.note.trim().ifEmpty { null }
        return CELLS.map { cell ->
            PainPayload(
                planDayId = state.planDayId,
                moment = state.moment,
                arm = cell.arm,
                side = cell.side,
                score = clamp(state.scores[cell] ?: 0),
                exerciseCode = state.exerciseCode?.ifEmpty { null },
                note = note,
            )
        }
    }

    /** Gori lakat i gora strana (F7.7); kod jednakih prvi po redu forme. */
    fun worst(scores: PainScores): WorstPain {
        var best = CELLS[0]
        var bestScore = scores[best] ?: 0
        for (c in CELLS) {
            val s = scores[c] ?: 0
            if (s > bestScore) {
                best = c
                bestScore = s
            }
        }
        return WorstPain(best.arm, best.side, bestScore)
    }

    fun severity(score: Int): PainSeverity =
        when {
            score <= 3 -> PainSeverity.NIZAK
            score <= 5 -> PainSeverity.SREDNJI
            else -> PainSeverity.VISOK
        }
}
