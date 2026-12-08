package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import dev.trening.designsystem.component.TgBottomAction
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgCalendarDay
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgLineChart
import dev.trening.designsystem.component.TgMenuItem
import dev.trening.designsystem.component.TgMonthCalendar
import dev.trening.designsystem.component.TgOverflowMenu
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgStatTile
import dev.trening.designsystem.component.TgStatus
import dev.trening.designsystem.component.TgStatusLabel
import dev.trening.designsystem.component.TgWeekStrip
import dev.trening.designsystem.component.tgStatusName
import dev.trening.designsystem.theme.TgTheme
import java.time.LocalDate
import java.time.YearMonth

/** Test tag sekcije rasporeda redizajna (D234). */
const val TG_LAYOUT_GALLERY_TAG = "tg_layout_gallery"

/** Naslovi podsekcija, za test da je svaka komponenta u galeriji. */
val TgLayoutGallerySections: List<String> =
    listOf(
        "Statusi",
        "Nedelja i mesec",
        "Zaglavlje i meni",
        "Nivoi kartica",
        "Statistika i grafik",
        "Zakačena akcija",
    )

/** Izmišljen "danas" galerije (bez sata). */
private val GalleryToday = LocalDate.of(2026, 12, 8)

/**
 * Galerija komponenti redizajna: statusi, traka nedelje, mesečni kalendar, zaglavlje, meni, kartice,
 * statistika, grafik i zakačena akcija. Poziva se jednom iz [TgThemeGallery].
 */
@Composable
fun TgLayoutGallery(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.semantics { testTag = TG_LAYOUT_GALLERY_TAG },
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xl),
    ) {
        LayoutSection(TgLayoutGallerySections[0]) { StatusDemo() }
        LayoutSection(TgLayoutGallerySections[1]) { CalendarDemo() }
        LayoutSection(TgLayoutGallerySections[2]) { HeaderDemo() }
        LayoutSection(TgLayoutGallerySections[3]) { CardToneDemo() }
        LayoutSection(TgLayoutGallerySections[4]) { StatsDemo() }
        LayoutSection(TgLayoutGallerySections[5]) {
            TgBottomAction {
                TgButton(
                    text = "Zakačeno: glavna akcija",
                    onClick = {},
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun LayoutSection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusDemo() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        TgStatus.entries.forEach { TgStatusLabel(it, tgStatusName(it)) }
    }
}

@Composable
private fun demoDay(date: LocalDate): TgCalendarDay {
    val status =
        when {
            date.monthValue != GalleryToday.monthValue -> TgStatus.Provisional
            date == GalleryToday -> TgStatus.Today
            date.dayOfWeek.value % 3 == 0 -> TgStatus.Rest
            date > GalleryToday -> TgStatus.Planned
            else ->
                listOf(TgStatus.Done, TgStatus.Partial, TgStatus.Skipped, TgStatus.Missed)[date.dayOfMonth % 4]
        }
    return TgCalendarDay(
        date = date,
        status = status,
        isToday = date == GalleryToday,
        clickable = status != TgStatus.Provisional,
        a11yLabel = "${date.dayOfMonth}. ${date.monthValue}. ${tgStatusName(status)}",
    )
}

@Composable
private fun CalendarDemo() {
    val monday = GalleryToday.minusDays((GalleryToday.dayOfWeek.value - 1).toLong())
    TgWeekStrip(days = (0L..6L).map { demoDay(monday.plusDays(it)) }, onDay = {})
    var offset by rememberSaveable { mutableIntStateOf(0) }
    val month = YearMonth.from(GalleryToday).plusMonths(offset.toLong())
    TgMonthCalendar(
        month = month,
        days = (1..month.lengthOfMonth()).map { demoDay(month.atDay(it)) }.associateBy { it.date },
        onDay = {},
        onPrev = { offset-- },
        onNext = { offset++ },
        canPrev = offset > -1,
        canNext = offset < 1,
    )
}

@Composable
private fun HeaderDemo() {
    TgScreenHeader(title = "Zaglavlje: naslov", onBack = {}) {
        TgOverflowMenu(
            listOf(
                TgMenuItem("Meni: stavka", onClick = {}),
                TgMenuItem("Meni: opasna stavka", onClick = {}, destructive = true),
            ),
        )
    }
    TgSectionTitle("Naslov sekcije")
}

@Composable
private fun CardToneDemo() {
    TgCardTone.entries.forEach { tone ->
        TgCard(tone = tone, modifier = Modifier.fillMaxWidth()) {
            Text("Nivo: ${tone.name.lowercase()}", style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun StatsDemo() {
    Row(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        TgStatTile("12", "Odrađeno", Modifier.weight(1f), status = TgStatus.Done)
        TgStatTile("92 %", "Procenat plana", Modifier.weight(1f))
    }
    TgLineChart(
        points = listOf("3. avg" to 8f, "31. avg" to 10f, "12. okt" to 9f, "16. nov" to 12f),
        a11ySummary = "Zgib: poslednja 12, najbolja 12",
    )
}
