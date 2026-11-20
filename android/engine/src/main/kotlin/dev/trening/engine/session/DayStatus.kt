package dev.trening.engine.session

import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason

// Status dana po cekiranim serijama (PRD F5.2, D44) i bezbednosno zaustavljanje (`cancelled_from_set`, DB 5.5).

/** Jedna zabelezena serija (`set_log`); stavka se nalazi po poziciji bloka i stavke u snapshot-u. */
data class SetMark(
    val blockPosition: Int,
    val itemPosition: Int,
    val setIndex: Int,
    val done: Boolean,
)

/**
 * Napredak dana. `cancelled` su necekirane serije prekinute bezbednosnim zaustavljanjem (serije >=
 * `cancelledFromSet`): ne racunaju se kao propustene. Cekirana serija ostaje cekirana i posle granice.
 */
data class DayProgress(
    /** Sve serije dana koje ulaze u status (bez opcione penalty stavke). */
    val total: Int,
    /** Cekirane serije u opsegu plana. */
    val done: Int,
    val cancelled: Int,
) {
    /** Serije koje je trebalo uraditi: ukupno bez prekinutih. */
    val required: Int get() = total - cancelled

    /** Propustene serije: obavezne, a necekirane (prekinute nisu medju njima). */
    val missing: Int get() = (required - done).coerceAtLeast(0)
}

/** Racuna napredak dana iz snapshot-a i zabelezenih serija. Serije van opsega ili nepoznate stavke se ignorisu. */
fun dayProgress(
    day: SessionDay,
    marks: List<SetMark>,
): DayProgress {
    val doneKeys = LinkedHashSet<Triple<Int, Int, Int>>()
    for (mark in marks) {
        if (mark.done) doneKeys.add(Triple(mark.blockPosition, mark.itemPosition, mark.setIndex))
    }
    var total = 0
    var done = 0
    var cancelled = 0
    for (block in day.blocks) {
        for (item in block.items) {
            val count = statusSetCount(block, item, block.items.size)
            val cancelFrom = item.cancelledFromSet
            for (setIndex in 0 until count) {
                total++
                when {
                    Triple(block.position, item.position, setIndex) in doneKeys -> done++
                    cancelFrom != null && setIndex >= cancelFrom -> cancelled++
                }
            }
        }
    }
    return DayProgress(total = total, done = done, cancelled = cancelled)
}

/**
 * F5.2: status dana po cekiranim serijama; `null` = dan nema serija za cekiranje (odmor, test, samo tekst).
 * Nista cekirano = `planned`, sve obavezne = `completed`, inace `partial`. Prekinute serije nisu propustene.
 */
fun autoDayStatus(progress: DayProgress): SessionStatus? =
    when {
        progress.total <= 0 -> null
        progress.done <= 0 -> SessionStatus.PLANNED
        progress.done >= progress.required -> SessionStatus.COMPLETED
        else -> SessionStatus.PARTIAL
    }

/** Port TS `autoDayStatus(done, total)` bez prekinutih serija. */
fun autoDayStatus(
    done: Int,
    total: Int,
): SessionStatus? = autoDayStatus(DayProgress(total = total, done = done, cancelled = 0))

/** Zasto je trazeni status dana odbijen. */
enum class DayStatusRejection {
    /** `skipped` bez razloga (F5.2, DB `session.skip_reason`). */
    SKIP_REASON_REQUIRED,
}

/** Ishod `resolveDayStatus`. */
sealed interface DayStatusResult {
    /** `status` je `null` kad dan nema serija za cekiranje: status se ne menja automatski. */
    data class Resolved(
        val status: SessionStatus?,
        /** Razlog za `skipped` (rucno ili `safety` kad je sve prekinuto). */
        val skipReason: SkipReason? = null,
    ) : DayStatusResult

    data class Rejected(
        val reason: DayStatusRejection,
    ) : DayStatusResult
}

/**
 * Status dana (D44): `skipRequested` je rucno preskakanje ("Preskoci dan"); traži razlog, inace `Rejected`.
 * Preskocen dan ostaje preskocen dok nema cekiranih serija; cekirana serija ga vraca u automatski status
 * (trening se ipak desio). Dan kome su sve serije prekinute bezbednosnim zaustavljanjem, a nista nije
 * uradjeno, je `skipped` sa razlogom `safety`: prekinute serije nisu propustene i dan nije neuspeh.
 */
fun resolveDayStatus(
    progress: DayProgress,
    skipRequested: Boolean = false,
    skipReason: SkipReason? = null,
): DayStatusResult {
    if (skipRequested) {
        if (skipReason == null) return DayStatusResult.Rejected(DayStatusRejection.SKIP_REASON_REQUIRED)
        if (progress.done <= 0) return DayStatusResult.Resolved(SessionStatus.SKIPPED, skipReason)
    }
    if (progress.total > 0 && progress.done <= 0 && progress.required <= 0) {
        return DayStatusResult.Resolved(SessionStatus.SKIPPED, SkipReason.SAFETY)
    }
    return DayStatusResult.Resolved(autoDayStatus(progress))
}

/** Isto, direktno iz snapshot-a i zabelezenih serija. */
fun resolveDayStatus(
    day: SessionDay,
    marks: List<SetMark>,
    skipRequested: Boolean = false,
    skipReason: SkipReason? = null,
): DayStatusResult = resolveDayStatus(dayProgress(day, marks), skipRequested, skipReason)
