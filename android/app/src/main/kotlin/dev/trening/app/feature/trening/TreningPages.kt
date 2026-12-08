package dev.trening.app.feature.trening

import dev.trening.app.timer.logic.ROUND_BLOCK_KINDS
import dev.trening.engine.model.BlockKind

// Stranice ekrana Trening (D237): jedna vežba po ekranu, a kružni blok (pauza tek posle runde) je jedna stranica.

/**
 * Jedna stranica treninga: blok [block] i jedna stavka [item], ili ceo blok kad je [item] `null`
 * (kružni blok, rehab, blok sa kaznenom stavkom, blok bez stavki ili sa jednom stavkom).
 */
internal data class TreningPage(
    val block: Int,
    val item: Int? = null,
) {
    fun contains(key: ItemKey): Boolean = key.block == block && (item == null || item == key.item)
}

/** Blokovi gde se radi krug preko svih stavki (pauza ide posle kruga, EMOM i HIIT imaju zajednički interval). */
internal val PAGE_PER_BLOCK_KINDS: Set<BlockKind> = ROUND_BLOCK_KINDS + setOf(BlockKind.EMOM, BlockKind.HIIT)

/** Stranice dana po redosledu blokova i stavki. */
internal fun pagesOf(day: DayModel): List<TreningPage> =
    day.blocks.flatMap { block ->
        val whole =
            block.rehab != null ||
                block.beepTest != null ||
                block.kind in PAGE_PER_BLOCK_KINDS ||
                block.items.size <= 1 ||
                block.items.any { it.penalty }
        if (whole) {
            listOf(TreningPage(block.position))
        } else {
            block.items.map { TreningPage(block.position, it.position) }
        }
    }

/** Stranica sa sledećim korakom ([DayModel.activeItem]); bez njega (ili zatvoren dan) prva stranica. */
internal fun activePageIndex(
    day: DayModel,
    pages: List<TreningPage> = pagesOf(day),
): Int? = day.activeItem?.let { key -> pages.indexOfFirst { it.contains(key) }.takeIf { it >= 0 } }

internal fun initialPageIndex(day: DayModel): Int = activePageIndex(day) ?: 0

/**
 * Automatski prelaz posle štikliranja: kad se sledeći korak pomeri sa stranice [current] (na kojoj je korisnik
 * bio i koja je bila aktivna, [previousActive]) na stranicu iza nje, prelazi se na novu aktivnu stranicu.
 * Ako je korisnik ručno na drugoj stranici, ostaje gde jeste (`null` = bez pomeranja).
 */
internal fun autoAdvance(
    current: Int,
    previousActive: Int?,
    newActive: Int?,
): Int? = if (previousActive == current && newActive != null && newActive > current) newActive else null

/** Stanje stranice u spisku "Sve vežbe" (tekst i oblik, ne samo boja). */
internal enum class PageStatus { PLANNED, PARTIAL, DONE, SKIPPED }

internal data class PageSummary(
    val status: PageStatus,
    /** Urađene serije (bez kaznenih) ili 1/0 za rehab. */
    val done: Int,
    val total: Int,
)

internal fun DayModel.blockAt(page: TreningPage): BlockModel? = blocks.firstOrNull { it.position == page.block }

internal fun BlockModel.itemsOn(page: TreningPage): List<ItemModel> =
    if (page.item == null) items else items.filter { it.position == page.item }

internal fun pageSummary(
    day: DayModel,
    page: TreningPage,
): PageSummary {
    val block = day.blockAt(page) ?: return PageSummary(PageStatus.PLANNED, 0, 0)
    block.rehab?.let {
        return PageSummary(
            if (it.done) PageStatus.DONE else PageStatus.PLANNED,
            if (it.done) 1 else 0,
            1,
        )
    }
    val squares =
        block
            .itemsOn(page)
            .filter { !it.penalty }
            .flatMap { it.squares }
            .filter { it.status != SquareStatus.CANCELLED }
    val done = squares.count { it.status == SquareStatus.DONE }
    val pending = squares.count { it.status == SquareStatus.PENDING }
    val status =
        when {
            squares.isEmpty() || (done == 0 && pending == squares.size) -> PageStatus.PLANNED
            pending == 0 && done == squares.size -> PageStatus.DONE
            pending == 0 && done == 0 -> PageStatus.SKIPPED
            else -> PageStatus.PARTIAL
        }
    return PageSummary(status, done, squares.size)
}
