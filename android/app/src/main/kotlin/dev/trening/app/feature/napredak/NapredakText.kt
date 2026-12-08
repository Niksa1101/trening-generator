package dev.trening.app.feature.napredak

import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.app.format.History
import dev.trening.app.format.Labels
import dev.trening.app.format.plural
import dev.trening.data.progress.AccessoryChangeKind
import dev.trening.data.progress.AccessoryPoint
import dev.trening.data.progress.AccessorySeries
import dev.trening.data.progress.Change
import dev.trening.data.progress.FamilyDose
import dev.trening.data.progress.PainSeries
import dev.trening.data.progress.PriorityWeeks
import dev.trening.data.progress.TestConditions
import dev.trening.data.progress.TestSeries
import dev.trening.data.progress.ToleratedPoint
import dev.trening.data.progress.TrainingMaxSeries
import dev.trening.data.progress.Trend
import dev.trening.data.progress.WeekVolume
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TmReason
import dev.trening.engine.model.fromCode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.LocalDate
import java.util.Locale

/**
 * Čiste funkcije teksta za Napredak (PRD F22). Boja nikad ne nosi značenje samostalno: svaka promena je i reč
 * ("veći", "isti", "manji"). Bez predviđanja, bez reči "neuspeh" i bez rekorda iz procene (F19.2).
 */
internal object NapredakText {
    private const val RECENT_POINTS = 6
    private const val GRAMS_PER_KG = 1000.0
    private val symbols = DecimalFormatSymbols(Locale.ROOT).apply { decimalSeparator = ',' }

    private fun decimal(value: Double): String = DecimalFormat("0.#", symbols).format(value)

    private fun date(date: LocalDate) = DateFormat.format(date, DateStyle.DAY_MONTH)

    fun trendWord(trend: Trend): String =
        when (trend) {
            Trend.UP -> "veće"
            Trend.SAME -> "isto"
            Trend.DOWN -> "manje"
        }

    // --- testovi ---

    fun testTitle(series: TestSeries): String =
        Labels.test(series.testCode) + (series.beepIntervalSec?.let { " · interval $it s" } ?: "")

    fun protocol(method: TestProtocol): String =
        when (method) {
            TestProtocol.MAX -> "Maksimum"
            TestProtocol.MAX_60S -> "Maksimum za 60 s"
            TestProtocol.BEEP -> "Beep nivo"
            TestProtocol.SUBMAKS_RIR -> "Submaksimalni test (sa RIR)"
            TestProtocol.KALIBRACIJA -> "Kalibracija"
        }

    fun conditions(conditions: TestConditions): String {
        if (!conditions.known) return "Uslovi testa nisu zabeleženi"
        val parts =
            listOfNotNull(
                conditions.bandLabel?.let { "guma $it" },
                conditions.supportHeightCm?.let { "oslonac $it cm" },
                conditions.tempo?.let { "tempo $it" },
            )
        return if (parts.isEmpty()) "Isti uslovi i protokol" else parts.joinToString(" · ")
    }

    private fun unit(series: TestSeries): String = if (series.isLevel) "nivo" else "pon."

    fun values(series: TestSeries): String {
        val recent = series.points.takeLast(RECENT_POINTS).mapNotNull { it.value }
        if (recent.isEmpty()) return "Nema izvedenih rezultata"
        return "Rezultati (${unit(series)}): " + recent.joinToString(" → ")
    }

    fun lastDate(series: TestSeries): String? =
        series.points
            .lastOrNull()
            ?.date
            ?.let(::date)

    fun record(series: TestSeries): String =
        when {
            series.record != null -> "Najbolje izvedeno: ${series.record} ${unit(series)}"
            !series.conditions.known && series.points.isNotEmpty() -> "Bez poređenja: uslovi nisu zabeleženi"
            else -> "Još nema izvedenog rezultata"
        }

    fun change(series: TestSeries): String? =
        series.change?.let { change ->
            when (change.trend) {
                Trend.SAME -> "Poslednji rezultat je isti kao prethodni (isti uslovi)."
                else ->
                    "Poslednji rezultat: ${History.signed(change.delta.toDouble())} " +
                        "u odnosu na prethodni (isti uslovi)."
            }
        }

    /** Procena je odvojena od rezultata i nikad se ne prikazuje kao rekord. */
    fun estimate(series: TestSeries): String? =
        series.points
            .lastOrNull { it.estimatedMax != null }
            ?.let { "Procena (nije rekord, nije izmereno): ${it.estimatedMax} pon." }

    fun omitted(count: Int): String? =
        count.takeIf { it > 0 }?.let { "Odloženo ili nije urađeno: $it ${plural(it, "test", "testa", "testova")}" }

    fun newReference(series: TestSeries): Boolean = series.points.any { it.startsNewReference }

    /** Tačke poslednjeg uporedivog segmenta (isti kao za rekord). Bez rekorda nema ni grafika: nema poređenja. */
    private fun comparable(series: TestSeries): List<Pair<LocalDate, Int>> {
        if (series.record == null) return emptyList()
        val start = series.points.indexOfLast { it.startsNewReference }.coerceAtLeast(0)
        return series.points.drop(start).mapNotNull { point -> point.value?.let { point.date to it } }
    }

    fun chartPoints(series: TestSeries): List<Pair<String, Float>> =
        comparable(series).map { (day, value) -> date(day) to value.toFloat() }

    /** Jedino što TalkBack čita sa grafika. */
    fun chartSummary(series: TestSeries): String {
        val points = comparable(series)
        val values = points.joinToString(", ") { (day, value) -> "${date(day)}: $value" }
        return "Grafik, ${testTitle(series)} (${unit(series)}). $values. Najbolje: ${series.record}."
    }

    // --- training max ---

    fun trainingMaxTitle(series: TrainingMaxSeries): String = "Baza ${Labels.base(series.baseCode)}"

    fun trainingMaxCurrent(series: TrainingMaxSeries): String {
        val current = series.current
        val unit = if (series.baseCode.code.startsWith("BEEP")) "nivo" else "pon."
        return "Važeći training max: ${current.value} $unit (od ${date(current.effectiveFrom)})"
    }

    fun trainingMaxHistory(series: TrainingMaxSeries): String? =
        series.points
            .takeIf { it.size > 1 }
            ?.takeLast(RECENT_POINTS)
            ?.joinToString(" → ") { it.value.toString() }

    fun trainingMaxNotes(series: TrainingMaxSeries): List<String> =
        listOfNotNull(
            series.current.derivedFrom?.let { "Izvedeno iz baze ${Labels.base(it)}." },
            "Konzervativno smanjeno zbog lakta.".takeIf { series.current.conservative },
            series.current.reason
                .takeIf { it == TmReason.CARRIED_OVER }
                ?.let { "Preneto iz prethodnog retesta." },
            series.bandLabel?.let { "Guma $it." },
        )

    // --- bol i tolerisano opterećenje ---

    fun painTitle(series: PainSeries): String = "Bol: ${Labels.region(series.region)}"

    private fun moment(moment: PainMoment): String =
        when (moment) {
            PainMoment.PRE_TRENINGA -> "pre treninga"
            PainMoment.TOKOM -> "tokom treninga"
            PainMoment.POSLE -> "posle treninga"
            PainMoment.SUTRADAN -> "sutradan"
        }

    fun painLatest(series: PainSeries): String =
        "Poslednji unos: ${series.latest.score} od 10 (${date(series.latest.date)}, ${moment(series.latest.moment)})"

    fun painWeeks(series: PainSeries): String =
        "Najjači bol po nedelji: " + series.weeks.joinToString(" · ") { "${date(it.weekStart)}: ${it.worst}" }

    fun painChange(change: Change?): String? =
        change?.let {
            when (it.trend) {
                Trend.SAME -> "U odnosu na prethodnu nedelju: najjači bol je isti (${it.from} od 10)."
                Trend.UP -> "U odnosu na prethodnu nedelju: najjači bol je veći (${it.from} → ${it.to} od 10)."
                Trend.DOWN -> "U odnosu na prethodnu nedelju: najjači bol je manji (${it.from} → ${it.to} od 10)."
            }
        }

    fun exerciseName(code: String): String = fromCode<ExerciseCode>(code)?.let(Labels::exercise) ?: code

    fun variant(code: String): String? = code.takeIf { it != "std" }

    fun toleratedDose(point: ToleratedPoint): String {
        val parts =
            listOfNotNull(
                point.repsPerSet?.let { "$it pon. po seriji" },
                point.totalPerSession?.let { "$it ukupno po treningu" },
            )
        return "${date(point.observedOn)}: ${parts.joinToString(", ")}" + if (point.current) " (važeće)" else ""
    }

    // --- volumen i gustina ---

    fun family(pattern: Pattern): String =
        when (pattern) {
            Pattern.VUCA -> "Vuča"
            Pattern.POTISAK -> "Potisak"
            Pattern.NOGE -> "Noge"
            Pattern.CORE -> "Stomak"
        }

    fun weekTitle(week: WeekVolume): String = "Nedelja ${week.weekIndex} · ${Labels.weekKind(week.weekKind)}"

    fun weekDates(week: WeekVolume): String = DateFormat.range(week.startDate, week.endDate)

    private fun sets(n: Int) = "$n ${plural(n, "serija", "serije", "serija")}"

    /** "3 serije · 15 pon. · pauza 90 s"; izometrija i pauza samo kad postoje. */
    fun dose(dose: FamilyDose?): String {
        if (dose == null || dose.sets == 0) return "nema"
        return listOfNotNull(
            sets(dose.sets),
            "${dose.reps} pon.".takeIf { dose.reps > 0 },
            "${dose.isometricSec} s izdržaja".takeIf { dose.isometricSec > 0 },
            dose.avgRestSec?.takeIf { it > 0 }?.let { "pauza $it s" },
        ).joinToString(" · ")
    }

    fun weekProgress(week: WeekVolume): String? =
        when {
            week.inProgress -> "Nedelja je u toku."
            week.adjustedSets == 0 -> null
            else ->
                "Urađeno ${week.actualSets} od ${week.adjustedSets} " +
                    "${plural(week.adjustedSets, "prilagođene serije", "prilagođene serije", "prilagođenih serija")} " +
                    "(${week.actualOfAdjustedPct}%)."
        }

    /** Namerna promena plana nije neuspeh (F5.4, F16.3): kaže se koliko je plan promenjen i odakle. */
    fun planChange(week: WeekVolume): String? {
        if (!week.planChanged) return null
        val diff = week.adjustedSets - week.baselineSets
        return when {
            diff < 0 ->
                "Plan je prilagođen: ${week.baselineSets} → ${week.adjustedSets} serija. " +
                    "Namerno smanjenje nije neuspeh."
            diff > 0 -> "Plan je prilagođen: ${week.baselineSets} → ${week.adjustedSets} serija."
            else -> "Plan je prilagođen (isti broj serija, drugačija raspodela)."
        }
    }

    fun baselinePct(week: WeekVolume): String? =
        week.actualOfBaselinePct?.takeIf { week.planChanged }?.let { "To je $it% prvobitnog plana." }

    fun sessions(week: WeekVolume): String {
        val s = week.sessions
        return "Treninzi: ${s.completed} završeno, ${s.partial} delimično, ${s.skipped} preskočeno"
    }

    // --- pomoćne vežbe ---

    fun accessoryTitle(series: AccessorySeries): String {
        val extras =
            listOfNotNull(
                variant(series.variantCode),
                series.bandLabel?.let { "guma $it" },
                series.supportHeightCm?.let { "oslonac $it cm" },
            )
        return exerciseName(series.exerciseCode) + if (extras.isEmpty()) "" else " (${extras.joinToString(", ")})"
    }

    fun accessoryLatest(point: AccessoryPoint): String {
        val parts =
            listOfNotNull(
                "${date(point.date)}: ${sets(point.sets)}",
                point.avgRepsPerSet?.let { "${decimal(it)} pon. po seriji" },
                point.totalDurationSec.takeIf { it > 0 }?.let { "$it s ukupno" },
                point.loadG?.let { "${decimal(it / GRAMS_PER_KG)} kg" },
                point.avgRir?.let { "RIR ${decimal(it)}" },
            )
        return parts.joinToString(" · ")
    }

    fun accessoryLoads(series: AccessorySeries): String? {
        val loads =
            series.points.takeLast(RECENT_POINTS).mapNotNull { point ->
                point.loadG?.let {
                    decimal(it / GRAMS_PER_KG)
                }
            }
        return loads.takeIf { it.size > 1 }?.joinToString(" → ", prefix = "Težina (kg): ")
    }

    fun accessoryChange(series: AccessorySeries): String =
        when {
            series.points.size < 2 -> "Još nema dovoljno uporedivih izvođenja."
            series.stagnant -> "Bez promene u poslednja 3 uporediva izvođenja."
            else ->
                series.change?.let {
                    when (it.kind) {
                        AccessoryChangeKind.LOAD -> "Težina je ${trendWord(it.trend)} nego prošli put."
                        AccessoryChangeKind.REPS -> "Ponavljanja su ${trendWord(it.trend)} nego prošli put."
                        AccessoryChangeKind.NONE -> "Isto kao prošli put."
                    }
                } ?: "Još nema dovoljno uporedivih izvođenja."
        }

    // --- prioriteti ---

    fun priorityTitle(priority: PriorityWeeks): String = Labels.goal(priority.goal)

    fun priorityLine(priority: PriorityWeeks): String =
        "${priority.trainedWeeks} od ${priority.plannedWeeks} planiranih " +
            plural(priority.plannedWeeks, "nedelje", "nedelje", "nedelja") + " razvoja sa urađenim treningom"

    fun priorityTarget(priority: PriorityWeeks): String? = priority.targetPct?.let { "Udeo u makrociklusu: $it%" }
}
