package dev.trening.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme
import java.time.LocalDate
import java.time.YearMonth

/**
 * Jedan dan u [TgWeekStrip] i [TgMonthCalendar].
 * [status] `null` znači dan bez plana (sivi broj, bez oznake). [a11yLabel] je ceo opis za TalkBack
 * (datum, "danas", status reč); komponenta ga ne dopunjuje.
 */
@Immutable
data class TgCalendarDay(
    val date: LocalDate,
    val status: TgStatus?,
    val isToday: Boolean,
    val clickable: Boolean,
    val a11yLabel: String,
)

/** Test tag ćelije dana: `tg_day_2026-12-08`. */
fun tgCalendarDayTag(date: LocalDate): String = "tg_day_$date"

/** Test tagovi zaglavlja i legende [TgMonthCalendar]. */
const val TG_MONTH_PREV_TAG = "tg_month_prev"
const val TG_MONTH_NEXT_TAG = "tg_month_next"
const val TG_MONTH_TITLE_TAG = "tg_month_title"
const val TG_CALENDAR_LEGEND_TAG = "tg_calendar_legend"

private const val DAYS_IN_WEEK = 7
private const val DISABLED_ALPHA = 0.38f

/** Od ovog `fontScale` naviše legenda ima jednu kolonu. */
private const val SINGLE_COLUMN_FONT_SCALE = 1.3f

private val WeekCellHeight = 72.dp
private val MonthCellHeight = 56.dp
private val WeekdayHeaderHeight = 32.dp
private val DayCircle = 32.dp
private val TodayRingInset = 5.dp

/**
 * Traka sa 7 dana: ćelije su jednako široke (`weight`), pa nema horizontalnog skrola, a pri većem
 * fontu raste visina. Za metu od 48dp traka treba punu širinu ekrana umanjenu za `gutter`.
 */
@Composable
fun TgWeekStrip(
    days: List<TgCalendarDay>,
    onDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val weekdays = stringArrayResource(R.array.tg_weekdays_short)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(TgRadius.card))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        verticalAlignment = Alignment.Top,
    ) {
        days.forEach { day ->
            DayCell(
                date = day.date,
                day = day,
                weekday = weekdays[day.date.dayOfWeek.value - 1],
                minHeight = WeekCellHeight,
                onDay = onDay,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/**
 * Mesečni kalendar od ponedeljka, sa strelicama za mesec i legendom ispod. Datumi kojih nema u [days]
 * su sivi i nisu dodirljivi. Nema pagera ni horizontalnog skrola.
 */
@Composable
fun TgMonthCalendar(
    month: YearMonth,
    days: Map<LocalDate, TgCalendarDay>,
    onDay: (LocalDate) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    canPrev: Boolean,
    canNext: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        MonthHeader(month, onPrev, onNext, canPrev, canNext)
        MonthGrid(month, days, onDay)
        CalendarLegend()
    }
}

@Composable
private fun MonthHeader(
    month: YearMonth,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    canPrev: Boolean,
    canNext: Boolean,
) {
    val name = stringArrayResource(R.array.tg_months)[month.monthValue - 1]
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        MonthArrow(TgIcons.chevronLeft, stringResource(R.string.tg_month_prev), canPrev, onPrev, TG_MONTH_PREV_TAG)
        Text(
            text = stringResource(R.string.tg_month_title, name, month.year),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .weight(1f)
                    .semantics {
                        heading()
                        testTag = TG_MONTH_TITLE_TAG
                    },
        )
        MonthArrow(TgIcons.chevronRight, stringResource(R.string.tg_month_next), canNext, onNext, TG_MONTH_NEXT_TAG)
    }
}

@Composable
private fun MonthArrow(
    icon: Int,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
    tag: String,
) {
    val color = MaterialTheme.colorScheme.onSurface
    TgControlSurface(
        onClick = onClick,
        enabled = enabled,
        contentColor = if (enabled) color else color.copy(alpha = DISABLED_ALPHA),
        modifier = Modifier.size(TgTheme.spacing.touchTarget).semantics { testTag = tag },
    ) {
        TgIcon(icon = icon, contentDescription = description)
    }
}

@Composable
private fun MonthGrid(
    month: YearMonth,
    days: Map<LocalDate, TgCalendarDay>,
    onDay: (LocalDate) -> Unit,
) {
    val weekdays = stringArrayResource(R.array.tg_weekdays_short)
    val leading = month.atDay(1).dayOfWeek.value - 1
    val cells: List<LocalDate?> = List(leading) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(TgRadius.card))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(bottom = TgTheme.spacing.xs),
    ) {
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEach { weekday ->
                Box(
                    modifier = Modifier.weight(1f).heightIn(min = WeekdayHeaderHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    FitText(
                        text = weekday,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        cells.chunked(DAYS_IN_WEEK).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(Modifier.weight(1f))
                    } else {
                        DayCell(
                            date = date,
                            day = days[date],
                            weekday = null,
                            minHeight = MonthCellHeight,
                            onDay = onDay,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                repeat(DAYS_IN_WEEK - week.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun DayCell(
    date: LocalDate,
    day: TgCalendarDay?,
    weekday: String?,
    minHeight: Dp,
    onDay: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val status = day?.status
    val isToday = day?.isToday == true
    val interaction =
        if (day?.clickable == true) {
            Modifier.clickable(role = Role.Button) { onDay(date) }
        } else {
            Modifier
        }
    // Sa opisom dana TalkBack ne čita i delove ćelije posebno.
    val childSemantics = if (day != null) Modifier.semantics { hideFromAccessibility() } else Modifier
    Column(
        modifier =
            modifier
                .heightIn(min = minHeight)
                .then(interaction)
                .semantics(mergeDescendants = true) {
                    testTag = tgCalendarDayTag(date)
                    if (day != null) contentDescription = day.a11yLabel
                }.padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        if (weekday != null) {
            FitText(
                text = weekday,
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                modifier = childSemantics,
            )
        }
        val muted = !isToday && (status == null || status == TgStatus.Rest)
        val number = TgTheme.type.number
        // Krug prati veličinu fonta; širina ćelije ga ograničava.
        val diameter = max(DayCircle, with(LocalDensity.current) { number.lineHeight.toDp() })
        Box(
            modifier =
                Modifier
                    .size(diameter)
                    .then(
                        if (isToday) {
                            Modifier.border(3.dp, TgTheme.colors.statusToday, CircleShape)
                        } else {
                            Modifier
                        },
                    ),
            contentAlignment = Alignment.Center,
        ) {
            FitText(
                text = date.dayOfMonth.toString(),
                style = number.copy(fontWeight = if (muted) FontWeight.Normal else FontWeight.SemiBold),
                color = if (muted) TgTheme.colors.statusRest else scheme.onSurface,
                // Pri velikom fontu broj se smanji da ga prsten ne preseče.
                modifier = if (isToday) childSemantics.padding(horizontal = TodayRingInset) else childSemantics,
            )
        }
        Box(Modifier.height(TgStatusMarkerSize), contentAlignment = Alignment.Center) {
            // Danas već nosi prsten oko broja, pa se isti oblik ne ponavlja ispod.
            if (status != null && !(isToday && status == TgStatus.Today)) {
                TgStatusMarker(status, contentDescription = null)
            }
        }
    }
}

/** Jedan red teksta koji se smanji umesto da se odseče u uskoj ćeliji (fontScale 2.0, 360dp). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FitText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color, textAlign = TextAlign.Center),
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 8.sp, maxFontSize = style.fontSize),
    )
}

@Composable
private fun CalendarLegend() {
    val columns = if (LocalDensity.current.fontScale > SINGLE_COLUMN_FONT_SCALE) 1 else 2
    val pairs =
        listOf(
            TgStatus.Done,
            TgStatus.Partial,
            TgStatus.Skipped,
            TgStatus.Missed,
            TgStatus.Today,
            TgStatus.Planned,
        )
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = TgTheme.spacing.xs, vertical = TgTheme.spacing.xs)
                .semantics { testTag = TG_CALENDAR_LEGEND_TAG },
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        pairs.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
                row.forEach { LegendItem(it, tgStatusName(it), Modifier.weight(1f)) }
            }
        }
        LegendItem(TgStatus.Rest, stringResource(R.string.tg_legend_rest), Modifier.fillMaxWidth())
        LegendItem(TgStatus.Provisional, stringResource(R.string.tg_legend_provisional), Modifier.fillMaxWidth())
    }
}

@Composable
private fun LegendItem(
    status: TgStatus,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.semantics(mergeDescendants = true) {},
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
    ) {
        TgStatusMarker(status, contentDescription = null)
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
