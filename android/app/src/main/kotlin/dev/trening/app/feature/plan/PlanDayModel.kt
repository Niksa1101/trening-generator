package dev.trening.app.feature.plan

import dev.trening.app.format.Notation
import dev.trening.app.format.secLabel
import dev.trening.data.db.entity.SetLogEntity
import dev.trening.designsystem.component.TgStatus
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.isOptionalItem
import dev.trening.engine.session.itemSetCount

// Prikazni model ekrana dana (D240-plan). Čiste funkcije nad sačuvanim planom i upisima: ništa se ne računa
// ponovo osim broja mesta za čekiranje, istim funkcijama engine-a kojima ih crta ekran treninga.

/** Vrednost jedne upisane serije; [Missed] je serija upisana kao neurađena. */
internal sealed interface SetResult {
    data class Value(
        val text: String,
    ) : SetResult

    /** Čekirana serija bez broja ponavljanja i trajanja. */
    data object Logged : SetResult

    data object Missed : SetResult
}

/** Red "Urađeno" ispod doze jedne vežbe. */
internal data class ItemActual(
    /** [TgStatus.Done], [TgStatus.Partial] ili [TgStatus.Skipped] (ništa nije urađeno). */
    val status: TgStatus,
    /** Serije po `set_index`; prazno kad ništa nije urađeno. */
    val results: List<SetResult>,
    val done: Int,
    /** Broj mesta za čekiranje; 0 za opcionu (penalty) stavku. */
    val planned: Int,
)

/**
 * Izvedeno za jednu stavku. Bez upisa je rezultat `null`, osim kad je trening zatvoren, a stavka je imala
 * serije za čekiranje: tada je "Nije urađeno".
 */
internal fun itemActual(
    block: GeneratedBlock,
    item: GeneratedItem,
    logs: List<SetLogEntity>,
    sessionStatus: SessionStatus,
): ItemActual? {
    val planned = plannedSets(block, item)
    val done = logs.count { it.done }
    val closed =
        sessionStatus == SessionStatus.COMPLETED ||
            sessionStatus == SessionStatus.PARTIAL ||
            sessionStatus == SessionStatus.SKIPPED
    if (done == 0) {
        return if (logs.isNotEmpty() || (closed && planned > 0)) {
            ItemActual(TgStatus.Skipped, emptyList(), 0, planned)
        } else {
            null
        }
    }
    val results =
        logs.sortedBy { it.setIndex }.map { log ->
            val reps = log.actualReps ?: log.targetReps
            val duration = log.actualDurationSec ?: log.targetDurationSec
            when {
                !log.done -> SetResult.Missed
                reps != null -> SetResult.Value(reps.toString())
                duration != null -> SetResult.Value(secLabel(duration))
                else -> SetResult.Logged
            }
        }
    return ItemActual(if (done < planned) TgStatus.Partial else TgStatus.Done, results, done, planned)
}

private fun plannedSets(
    block: GeneratedBlock,
    item: GeneratedItem,
): Int {
    val sessionBlock = SessionBlock(block.position, block.kind, block.sets, block.meta)
    val sessionItem = SessionItem(item.position, repsScheme = item.repsScheme)
    if (isOptionalItem(sessionBlock, sessionItem)) return 0
    return itemSetCount(sessionBlock, sessionItem, block.items.size)
}

/** Pauza bloka kao kratka rečenica ("Pauza 90s", "Pauza do 90s"); `null` kad pauza nije zadata. */
internal fun pauseLine(block: GeneratedBlock): String? {
    val rest = Notation.rest(block) ?: return null
    return when (block.restKind) {
        RestKind.FIKSNA -> fixedPause(rest)
        RestKind.DO -> "Pauza ${rest.replaceFirstChar { it.lowercase() }}"
        RestKind.MINIMALNA -> "Što kraća pauza"
        RestKind.PO_PONAVLJANJU -> "Pauza $rest"
        RestKind.EMOM, RestKind.ACTIVE_REST, RestKind.NEMA -> rest
    }
}

/** HIIT ("20s rad / 10s odmor") i tekstualne napomene pauze ostaju kako su; sekunde dobijaju "Pauza". */
private fun fixedPause(rest: String): String =
    if (rest.first().isDigit() && !rest.contains(" rad ")) "Pauza $rest" else rest
