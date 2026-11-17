package dev.trening.app.timer.logic

// Prelazi tajmera na dogadjaje serije (TECH 8.2, F6.1, F22): pauza se startuje automatski pri
// cekiranju serije, a izmena rezultata vec cekirane serije NE dira tajmer koji radi.

/** Pokreni tajmer za plan pauze `plan` (odbrojavanje ili stoperica). */
fun restTimerFrom(
    plan: RestPlan,
    id: String,
    dayId: Long,
    title: String,
    note: String?,
    now: Moment,
): RestTimerState =
    when (plan) {
        is RestPlan.Countdown ->
            RestTimerState(
                id = id,
                dayId = dayId,
                title = title,
                clock = TimerClock.countdown(now, plan.sec * 1000L),
                upTo = plan.upTo,
                maxSec = plan.maxSec,
                note = note,
            )

        RestPlan.Stopwatch ->
            RestTimerState(id = id, dayId = dayId, title = title, clock = TimerClock.stopwatch(now), note = note)
    }

/**
 * Serija je cekirana (prvi put): odlucuje `afterSet`. Vraca novi aktivan tajmer, ili `current`
 * nepromenjen kad posle serije nema tajmera (penalty serija, EMOM, `nema`, `active_rest`).
 */
fun onSetChecked(
    current: ActiveTimer?,
    block: RestBlock,
    item: RestItem,
    setIndex: Int,
    reps: Int?,
    id: String,
    dayId: Long,
    title: String,
    now: Moment,
): ActiveTimer? =
    when (val next = afterSet(block, item, setIndex)) {
        AfterSet.None -> current

        AfterSet.Rest ->
            restPlan(block, setIndex, reps)
                ?.let { restTimerFrom(it, id, dayId, title, restNote(block.meta), now) }
                ?: current

        is AfterSet.Hold ->
            RestTimerState(
                id = id,
                dayId = dayId,
                title = next.title,
                clock = TimerClock.countdown(now, next.sec * 1000L),
                variant = RestVariant.HOLD,
                note = next.next,
            )
    }

/** Rezultat vec cekirane serije je izmenjen: tajmer koji radi se ne resetuje i ne pokrece novi (F22). */
fun onSetEdited(current: ActiveTimer?): ActiveTimer? = current

/** Pokretanje EMOM-a od intervala `fromInterval` (npr. posle prekida) sa opcionom pripremom `delayMs`. */
@Suppress("LongParameterList")
fun startEmom(
    id: String,
    dayId: Long,
    blockId: Long,
    title: String,
    block: RestBlock,
    itemIds: List<Long>,
    itemLabels: List<String>,
    now: Moment,
    fromInterval: Int = 0,
    delayMs: Long = 0,
): EmomTimerState? {
    val intervalSec = block.emomIntervalSec?.takeIf { it > 0 } ?: return null
    val all = emomIntervals(block.sets, block.meta, itemIds.size)
    val rest = all.drop(fromInterval.coerceAtLeast(0))
    if (rest.isEmpty()) return null
    val views =
        rest.map { interval ->
            EmomIntervalView(
                label = interval.items.joinToString(" + ") { itemLabels.getOrElse(it) { "" } },
                sets = interval.items.map { EmomSet(itemIds[it], interval.setIndex) },
            )
        }
    return EmomTimerState(
        id = id,
        dayId = dayId,
        blockId = blockId,
        title = title,
        clock = TimerClock.interval(now, intervalSec * 1000L, rounds = views.size, delayMs = delayMs),
        intervals = views,
        offset = fromInterval.coerceAtLeast(0),
        total = all.size,
        perRound = if (emomOneExercisePerInterval(block.meta)) itemIds.size else 1,
    )
}
