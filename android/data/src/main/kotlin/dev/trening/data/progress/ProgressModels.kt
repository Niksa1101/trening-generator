package dev.trening.data.progress

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.WeekKind
import java.time.LocalDate

// T066 (PRD F22): model ekrana Napredak. Sve je izvedeno iz sačuvanih zapisa; nema procena, rekorda iz procene,
// zbira različitih protokola ni predviđanja datuma (F19.2, F22).

/** Smer promene između dve uporedive vrednosti; ne tvrdi ništa o uzroku. */
enum class Trend { UP, SAME, DOWN }

/** Promena od [from] do [to] (obe iz istog niza uporedivih podataka). */
data class Change(
    val from: Int,
    val to: Int,
) {
    val trend: Trend get() =
        if (to > from) {
            Trend.UP
        } else if (to < from) {
            Trend.DOWN
        } else {
            Trend.SAME
        }
    val delta: Int get() = to - from
}

// --- testovi ---

/** Jedan zaključan rezultat. [value] je posmatrana vrednost; [estimatedMax] je procena i nikad nije rekord. */
data class TestPoint(
    val date: LocalDate,
    /** Posmatrana ponavljanja ili beep nivo; `null` ako test nije izveden (odloženo, prekinuto). */
    val value: Int?,
    val estimatedMax: Int?,
    val reportedRir: Int?,
    /** Engine je ovaj zapis označio kao novu referencu ili neuporediv sa prethodnim (F19.1). */
    val startsNewReference: Boolean,
)

/** Uslovi izvođenja koji čine serije uporedivim (F19.1); ključ je kanonski heš iz engine-a. */
data class TestConditions(
    val known: Boolean,
    val bandLabel: String?,
    val supportHeightCm: Int?,
    val tempo: String?,
)

/**
 * Rezultati jednog testa pod istim uslovima i protokolom. Različiti protokoli, uslovi ili beep intervali su
 * različite serije i nikad se ne sabiraju u jedan rekord. [record] je najbolja posmatrana vrednost u poslednjem
 * uporedivom segmentu, samo kad su uslovi poznati.
 */
data class TestSeries(
    val testCode: TestCode,
    val method: TestProtocol,
    val exerciseCode: String,
    val protocolCode: String,
    val beepIntervalSec: Int?,
    val conditions: TestConditions,
    /** Hronološki, samo izvedeni testovi (odloženi se broje u [omitted]). */
    val points: List<TestPoint>,
    val omitted: Int,
    val record: Int?,
    val change: Change?,
) {
    val isLevel: Boolean get() = method == TestProtocol.BEEP
}

// --- training max ---

data class TrainingMaxPoint(
    val effectiveFrom: LocalDate,
    val value: Int,
    val reason: TmReason,
    val derivedFrom: TestCode?,
    val conservative: Boolean,
)

/** Training max po bazi, odvojen od rezultata testova (F19.2): konzervativna baza plana, ne rekord. */
data class TrainingMaxSeries(
    val baseCode: TestCode,
    val points: List<TrainingMaxPoint>,
    val bandLabel: String?,
) {
    val current: TrainingMaxPoint get() = points.last()
}

// --- bol i tolerisano opterećenje ---

data class PainWeek(
    val weekStart: LocalDate,
    val worst: Int,
    val entries: Int,
)

data class PainEntry(
    val date: LocalDate,
    val score: Int,
    val moment: PainMoment,
)

/**
 * Najjači bol po nedelji (ponedeljak je početak). [change] postoji samo za dve uzastopne nedelje sa unosima:
 * nedostatak unosa nije dokaz oporavka (F16.3).
 */
data class PainSeries(
    val region: BodyRegion,
    val weeks: List<PainWeek>,
    val latest: PainEntry,
    val change: Change?,
)

data class ToleratedPoint(
    val observedOn: LocalDate,
    val repsPerSet: Int?,
    val totalPerSession: Int?,
    val source: ToleratedSource,
    val current: Boolean,
)

/** Bezbolna referentna doza po vežbi i varijanti; referenca, ne donja granica (F17). */
data class ToleratedSeries(
    val exerciseCode: String,
    val variantCode: String,
    val points: List<ToleratedPoint>,
)

// --- volumen i gustina po porodici ---

/** Rad jedne porodice u jednom sloju plana. [restSec] je ukupna planirana pauza; gustina je [avgRestSec]. */
data class FamilyDose(
    val sets: Int = 0,
    val reps: Int = 0,
    val isometricSec: Int = 0,
    val restSec: Int = 0,
) {
    val avgRestSec: Int? get() = if (sets > 0) restSec / sets else null

    operator fun plus(other: FamilyDose) =
        FamilyDose(sets + other.sets, reps + other.reps, isometricSec + other.isometricSec, restSec + other.restSec)
}

/** Obrasci koje Sistem 12.1 prati: vuča, potisak i noge (stomak i HIIT nisu u ova tri). */
val TRACKED_FAMILIES: List<Pattern> = listOf(Pattern.VUCA, Pattern.POTISAK, Pattern.NOGE)

data class SessionCounts(
    val completed: Int = 0,
    val partial: Int = 0,
    val skipped: Int = 0,
)

/**
 * Jedna nedelja ciklusa u tri sloja (F5.4, F16.3): [baseline] je prvobitni plan, [adjusted] je plan koji je važio
 * (revizije i dnevne korekcije), [actual] je ono što je urađeno. Korekcija plana nije neuspeh: ostvarenost se meri
 * prema [adjusted], a [baseline] služi da se vidi koliko je plan namerno promenjen.
 */
data class WeekVolume(
    val cycleId: Long,
    val weekIndex: Int,
    val weekKind: WeekKind,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val baseline: Map<Pattern, FamilyDose>,
    val adjusted: Map<Pattern, FamilyDose>,
    val actual: Map<Pattern, FamilyDose>,
    val sessions: SessionCounts,
    /** Nedelja još traje: ostvarenost se ne računa jer nisu protekli svi dani. */
    val inProgress: Boolean,
) {
    val baselineSets: Int get() = baseline.values.sumOf { it.sets }
    val adjustedSets: Int get() = adjusted.values.sumOf { it.sets }
    val actualSets: Int get() = actual.values.sumOf { it.sets }

    /** Plan je menjan (revizija ili dnevna korekcija) u odnosu na prvobitni. */
    val planChanged: Boolean get() = baseline != adjusted

    /** Urađene serije kao procenat važećeg (prilagođenog) plana; `null` dok nedelja traje ili nema plana. */
    val actualOfAdjustedPct: Int?
        get() = if (inProgress || adjustedSets == 0) null else actualSets * PERCENT / adjustedSets

    /** Urađene serije kao procenat prvobitnog plana; informativno, nije mera uspeha. */
    val actualOfBaselinePct: Int?
        get() = if (inProgress || baselineSets == 0) null else actualSets * PERCENT / baselineSets

    private companion object {
        const val PERCENT = 100
    }
}

data class CycleVolume(
    val cycleId: Long,
    val goal: Goal,
    val templateId: TemplateId,
    val status: CycleStatus,
    val sequenceNo: Int,
    /** Od najnovije nedelje ka starijoj; samo nedelje koje su počele. */
    val weeks: List<WeekVolume>,
)

// --- pomoćne vežbe ---

data class AccessoryPoint(
    val date: LocalDate,
    val sets: Int,
    /** Najveća težina po bučici u gramima; `null` kad težina nije beležena. */
    val loadG: Int?,
    val totalReps: Int,
    val avgRepsPerSet: Double?,
    val totalDurationSec: Int,
    /** Prosek prijavljenog RIR-a; `null` kad nijedna serija nema RIR. */
    val avgRir: Double?,
)

/** Šta se promenilo između poslednja dva uporediva izvođenja. */
enum class AccessoryChangeKind { LOAD, REPS, NONE }

data class AccessoryChange(
    val kind: AccessoryChangeKind,
    val trend: Trend,
)

/** Pomoćna vežba pod istim uslovima (varijanta, guma, visina oslonca); uslovi čine niz uporedivim. */
data class AccessorySeries(
    val exerciseCode: String,
    val variantCode: String,
    val bandLabel: String?,
    val supportHeightCm: Int?,
    val points: List<AccessoryPoint>,
    val change: AccessoryChange?,
    /** Najmanje tri uzastopna uporediva izvođenja bez promene težine i ponavljanja. */
    val stagnant: Boolean,
)

// --- prioriteti ---

/** Nedelje razvoja po cilju: planirane u ciklusima i nedelje u kojima je bar jedan trening urađen. */
data class PriorityWeeks(
    val goal: Goal,
    val plannedWeeks: Int,
    val trainedWeeks: Int,
    /** Ciljni udeo cilja iz važeće revizije makrociklusa (procenat). */
    val targetPct: Int?,
)

data class ProgressSnapshot(
    val tests: List<TestSeries>,
    val trainingMaxes: List<TrainingMaxSeries>,
    val pain: List<PainSeries>,
    val tolerated: List<ToleratedSeries>,
    val volume: List<CycleVolume>,
    val accessories: List<AccessorySeries>,
    val priorities: List<PriorityWeeks>,
) {
    val isEmpty: Boolean
        get() =
            tests.isEmpty() && trainingMaxes.isEmpty() && pain.isEmpty() && tolerated.isEmpty() &&
                volume.all { it.weeks.isEmpty() } && accessories.isEmpty() && priorities.isEmpty()
}
