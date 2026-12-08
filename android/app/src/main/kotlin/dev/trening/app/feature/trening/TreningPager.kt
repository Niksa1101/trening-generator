package dev.trening.app.feature.trening

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.trening.app.R
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.component.TgStatusMarker
import dev.trening.designsystem.theme.TgTheme

const val TRENING_PAGE_POSITION_TAG = "trening_page_position"
const val TRENING_PAGES_TAG = "trening_pages"
const val TRENING_PAGES_SHEET_TAG = "trening_pages_sheet"
const val TRENING_PAGE_PREV_TAG = "trening_page_prev"
const val TRENING_PAGE_NEXT_TAG = "trening_page_next"
const val TRENING_PAGE_CONTENT_TAG = "trening_page_content"

/** Tag reda stranice u spisku "Sve vežbe": blok, a za stranicu jedne vežbe i stavka. */
fun treningPageTag(
    block: Int,
    item: Int? = null,
): String = if (item == null) "trening_page:$block" else "trening_page:$block:$item"

/** Prevlačenje kraće od ovoga ne menja stranicu (sprečava slučajan prelaz pri skrolu ili tapu). */
private val SWIPE_THRESHOLD = 64.dp

/** Od ovog `fontScale` naviše "Prethodna" i "Sledeća" su jedno ispod drugog, da tekst ne bude prelomljen. */
private const val STACKED_NAV_FONT_SCALE = 1.3f

/** "Vežba 3 od 8" i "Sve vežbe" (spisak za skok); stranica je naslov za TalkBack. */
@Composable
internal fun PagePosition(
    index: Int,
    count: Int,
    onAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.trening_page_position, index + 1, count),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.testTag(TRENING_PAGE_POSITION_TAG).semantics { heading() },
        )
        TgButton(
            text = stringResource(R.string.trening_page_all),
            onClick = onAll,
            variant = TgButtonVariant.Ghost,
            modifier = Modifier.testTag(TRENING_PAGES_TAG),
        )
    }
}

/**
 * Sadržaj jedne stranice sa prelazom i prevlačenjem levo/desno (bez pager-a: nema horizontalnog skrola).
 * Pri isključenim animacijama sistema (smanjeno kretanje) stranica se menja bez prelaza.
 */
@Composable
internal fun PageContent(
    index: Int,
    count: Int,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (Int) -> Unit,
) {
    val reducedMotion = rememberReducedMotion()
    val threshold = with(LocalDensity.current) { SWIPE_THRESHOLD.toPx() }
    val currentIndex by rememberUpdatedState(index)
    val currentCount by rememberUpdatedState(count)
    val currentOnPage by rememberUpdatedState(onPage)
    AnimatedContent(
        targetState = index,
        transitionSpec = { pageTransition(initialState, targetState, reducedMotion) },
        label = "trening_page",
        modifier =
            modifier.fillMaxWidth().testTag(TRENING_PAGE_CONTENT_TAG).pointerInput(Unit) {
                var total = 0f
                detectHorizontalDragGestures(
                    onDragStart = { total = 0f },
                    onDragCancel = { total = 0f },
                    onDragEnd = {
                        val target =
                            when {
                                total <= -threshold -> currentIndex + 1
                                total >= threshold -> currentIndex - 1
                                else -> currentIndex
                            }
                        if (target != currentIndex && target in 0 until currentCount) currentOnPage(target)
                        total = 0f
                    },
                ) { change, amount ->
                    change.consume()
                    total += amount
                }
            },
    ) { page -> content(page) }
}

private fun pageTransition(
    from: Int,
    to: Int,
    reducedMotion: Boolean,
): ContentTransform {
    val size = SizeTransform(clip = false)
    if (reducedMotion) return ContentTransform(EnterTransition.None, ExitTransition.None, sizeTransform = size)
    val forward = to > from
    return ContentTransform(
        targetContentEnter = slideInHorizontally { width -> if (forward) width / 4 else -width / 4 } + fadeIn(),
        initialContentExit = slideOutHorizontally { width -> if (forward) -width / 4 else width / 4 } + fadeOut(),
        sizeTransform = size,
    )
}

/** Sistemsko "Ukloni animacije" (trajanje animacija 0) znači smanjeno kretanje. */
@Composable
private fun rememberReducedMotion(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) {
        Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
}

/** "Prethodna" i "Sledeća" (≥ 56dp, sa tekstom); na granicama su onemogućene, ali ostaju na mestu. */
@Composable
internal fun PageNavigation(
    index: Int,
    count: Int,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val prev: @Composable (Modifier) -> Unit = {
        TgButton(
            text = stringResource(R.string.trening_page_prev),
            onClick = { onPage(index - 1) },
            enabled = index > 0,
            size = TgButtonSize.Large,
            variant = TgButtonVariant.Outline,
            modifier = it.testTag(TRENING_PAGE_PREV_TAG),
        )
    }
    val next: @Composable (Modifier) -> Unit = {
        TgButton(
            text = stringResource(R.string.trening_page_next),
            onClick = { onPage(index + 1) },
            enabled = index < count - 1,
            size = TgButtonSize.Large,
            variant = TgButtonVariant.Secondary,
            modifier = it.testTag(TRENING_PAGE_NEXT_TAG),
        )
    }
    if (LocalDensity.current.fontScale > STACKED_NAV_FONT_SCALE) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            next(Modifier.fillMaxWidth())
            prev(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
            prev(Modifier.weight(1f))
            next(Modifier.weight(1f))
        }
    }
}

/** Spisak svih stranica sa stanjem (oznaka + reč) za skok na bilo koju vežbu. */
@Composable
internal fun PagesSheet(
    day: DayModel,
    pages: List<TreningPage>,
    current: Int,
    onPage: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.trening_page_all),
        modifier = Modifier.testTag(TRENING_PAGES_SHEET_TAG),
    ) {
        pages.forEachIndexed { index, page ->
            PageRow(day, page, index, index == current) { onPage(index) }
        }
    }
}

@Composable
private fun PageRow(
    day: DayModel,
    page: TreningPage,
    index: Int,
    current: Boolean,
    onClick: () -> Unit,
) {
    val summary = pageSummary(day, page)
    val headline =
        stringResource(
            if (current) R.string.trening_page_row_current else R.string.trening_page_row,
            index + 1,
            pageTitle(day, page),
        )
    // Stanje je i reč u tekstu reda (ne samo oblik i boja oznake); oznaka zato nema svoj opis.
    val supporting = (pageDetails(day, page, summary) + stringResource(summary.status.labelRes)).joinToString(" · ")
    TgListItem(
        headline = headline,
        supporting = supporting,
        onClick = onClick,
        modifier = Modifier.testTag(treningPageTag(page.block, page.item)).semantics { selected = current },
        trailing = { TgStatusMarker(status = summary.status.tgStatus, contentDescription = null) },
    )
}

private val PageStatus.tgStatus: TgStatus
    get() =
        when (this) {
            PageStatus.PLANNED -> TgStatus.Planned
            PageStatus.PARTIAL -> TgStatus.Partial
            PageStatus.DONE -> TgStatus.Done
            PageStatus.SKIPPED -> TgStatus.Skipped
        }

private val PageStatus.labelRes: Int
    get() =
        when (this) {
            PageStatus.PLANNED -> R.string.trening_page_status_planned
            PageStatus.PARTIAL -> R.string.trening_page_status_partial
            PageStatus.DONE -> R.string.trening_page_status_done
            PageStatus.SKIPPED -> R.string.trening_page_status_skipped
        }

/** Naziv stranice: vežba kad je jedna, inače naslov bloka (krug, rehab). */
internal fun pageTitle(
    day: DayModel,
    page: TreningPage,
): String {
    val block = day.blockAt(page) ?: return ""
    val items = block.itemsOn(page)
    return if (block.rehab == null && items.size == 1) items.single().name else block.title
}

@Composable
private fun pageDetails(
    day: DayModel,
    page: TreningPage,
    summary: PageSummary,
): List<String> {
    // Rehab nema serija: stanje (reč iza detalja) je dovoljno.
    val block = day.blockAt(page)?.takeIf { it.rehab == null } ?: return emptyList()
    val items = block.itemsOn(page)
    val what = if (items.size == 1) items.single().dose else items.joinToString(" + ") { it.name }
    return listOfNotNull(
        what.takeIf { it.isNotBlank() },
        stringResource(R.string.trening_page_sets_done, summary.done, summary.total).takeIf { summary.total > 0 },
    )
}
