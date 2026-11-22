package dev.trening.data.progress

import dev.trening.data.db.entity.PainLogEntity
import dev.trening.data.db.entity.ToleratedReferenceEntity
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

// T066: bol i tolerisano opterećenje (PRD F22). Bez predviđanja datuma izlečenja i bez zaključka o oporavku
// iz nedostatka unosa (F16.3): promena se prikazuje samo za dve uzastopne nedelje sa unosima.

/** Koliko poslednjih nedelja sa unosima se prikazuje po regiji. */
const val PAIN_WEEKS_SHOWN = 8

private fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/** Najjači bol po regiji i nedelji; svi momenti i strane regije se računaju zajedno. */
fun buildPainSeries(rows: List<PainLogEntity>): List<PainSeries> =
    rows
        .groupBy { it.region }
        .map { (region, entries) ->
            val weeks =
                entries
                    .groupBy { it.referenceDate.weekStart() }
                    .toSortedMap()
                    .map { (start, inWeek) -> PainWeek(start, inWeek.maxOf { it.score }, inWeek.size) }
            val latest = entries.maxWith(compareBy({ it.referenceDate }, { it.id }))
            val previous = weeks.getOrNull(weeks.size - 2)
            val current = weeks.lastOrNull()
            val change =
                if (previous != null && current != null && previous.weekStart.plusWeeks(1) == current.weekStart) {
                    Change(previous.worst, current.worst)
                } else {
                    null
                }
            PainSeries(
                region = region,
                weeks = weeks.takeLast(PAIN_WEEKS_SHOWN),
                latest = PainEntry(latest.referenceDate, latest.score, latest.moment),
                change = change,
            )
        }.sortedBy { it.region.ordinal }

/** Bezbolna referentna doza po vežbi i varijanti, hronološki; važeći red je označen. */
fun buildToleratedSeries(rows: List<ToleratedReferenceEntity>): List<ToleratedSeries> =
    rows
        .groupBy { it.exerciseCode to it.variantCode }
        .map { (key, members) ->
            ToleratedSeries(
                exerciseCode = key.first,
                variantCode = key.second,
                points =
                    members.sortedWith(compareBy({ it.observedOn }, { it.id })).map {
                        ToleratedPoint(
                            observedOn = it.observedOn,
                            repsPerSet = it.repsPerSet,
                            totalPerSession = it.totalPerSession,
                            source = it.source,
                            current = it.currentMarker != null,
                        )
                    },
            )
        }.sortedWith(compareBy({ it.exerciseCode }, { it.variantCode }))
