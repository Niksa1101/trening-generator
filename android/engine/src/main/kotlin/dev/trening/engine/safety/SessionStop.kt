package dev.trening.engine.safety

import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.SafetyAction

// Bezbednosno zaustavljanje treninga u toku (T079, DB 5.5 korak 2, PRD F7.9): pogodjene stavke snapshot-a dobijaju
// `cancelled_from_set` = prva necekirana serija; cekirane serije ostaju (nikad se ne brisu).

/** Stavka snapshot-a sesije sa onim sto je bitno za zaustavljanje. */
data class StopItem(
    val blockPosition: Int,
    val itemPosition: Int,
    val blockKind: BlockKind,
    val exercise: ExerciseCode,
    /** Broj serija za cekiranje (`itemSetCount`); 0 = stavka se ne cekira. */
    val setCount: Int,
    /** Indeksi cekiranih (`done`) serija. */
    val done: Set<Int>,
    /** Postojeca granica prekida; nova granica je uvek najvise ova (prekid se ne povlaci). */
    val cancelledFromSet: Int? = null,
)

/** Nova granica prekida za stavku. */
data class StopMark(
    val blockPosition: Int,
    val itemPosition: Int,
    val cancelFrom: Int,
)

/** Da li ogranicenja zaustavljaju celu sesiju (hitni simptomi ili akutna bolest). */
fun SafetyConstraints.stopsSession(): Boolean =
    SafetyAction.STOP_SESSION in actions || SafetyAction.URGENT_CARE in actions || (hardStop && actions.isEmpty())

/** Prva serija koja nije cekirana, ili `null` kad su sve cekirane (stavka nema sta da se prekine). */
fun firstUncheckedSet(
    setCount: Int,
    done: Set<Int>,
): Int? = (0 until setCount).firstOrNull { it !in done }

/**
 * Stavke koje se prekidaju: sve kad se zaustavlja cela sesija, inace one koje [constraints] zabranjuju (obrazac,
 * porodica, faza lakta). Granica se ne pomera unazad ako je stavka vec prekinuta ranije.
 */
fun stopMarks(
    items: List<StopItem>,
    constraints: SafetyConstraints,
): List<StopMark> {
    val all = constraints.stopsSession()
    return items.mapNotNull { item ->
        if (item.setCount <= 0) return@mapNotNull null
        if (!all && !constraints.forbids(item.exercise, item.blockKind)) return@mapNotNull null
        val from = firstUncheckedSet(item.setCount, item.done) ?: return@mapNotNull null
        val existing = item.cancelledFromSet
        if (existing != null && existing <= from) return@mapNotNull null
        StopMark(item.blockPosition, item.itemPosition, from)
    }
}
