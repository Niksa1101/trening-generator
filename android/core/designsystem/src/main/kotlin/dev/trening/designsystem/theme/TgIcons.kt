package dev.trening.designsystem.theme

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R

/**
 * Phosphor ikone (MIT) kao vector drawable-i, TECH 9.1. Samo ono što je potrebno za osnovu;
 * kasniji tiketi dodaju svoje `ic_ph_*.xml` fajlove i konstante ispod. Ikona nikad ne nosi
 * značenje sama: uz nju uvek ide tekst ili `contentDescription`.
 */
object TgIcons {
    // Donja navigacija (regular = neaktivno, Selected = aktivno / fill)
    @DrawableRes val navToday: Int = R.drawable.ic_ph_house

    @DrawableRes val navTodaySelected: Int = R.drawable.ic_ph_house_fill

    @DrawableRes val navPlan: Int = R.drawable.ic_ph_calendar_blank

    @DrawableRes val navPlanSelected: Int = R.drawable.ic_ph_calendar_blank_fill

    @DrawableRes val navProgress: Int = R.drawable.ic_ph_chart_line_up

    @DrawableRes val navProgressSelected: Int = R.drawable.ic_ph_chart_line_up_fill

    @DrawableRes val navSettings: Int = R.drawable.ic_ph_gear

    @DrawableRes val navSettingsSelected: Int = R.drawable.ic_ph_gear_fill

    // Opšte
    @DrawableRes val check: Int = R.drawable.ic_ph_check

    @DrawableRes val close: Int = R.drawable.ic_ph_x

    @DrawableRes val warning: Int = R.drawable.ic_ph_warning

    @DrawableRes val info: Int = R.drawable.ic_ph_info

    @DrawableRes val timer: Int = R.drawable.ic_ph_timer

    @DrawableRes val play: Int = R.drawable.ic_ph_play

    @DrawableRes val pause: Int = R.drawable.ic_ph_pause

    @DrawableRes val plus: Int = R.drawable.ic_ph_plus

    @DrawableRes val minus: Int = R.drawable.ic_ph_minus

    @DrawableRes val chevronLeft: Int = R.drawable.ic_ph_caret_left

    @DrawableRes val chevronRight: Int = R.drawable.ic_ph_caret_right

    @DrawableRes val chevronUp: Int = R.drawable.ic_ph_caret_up

    @DrawableRes val chevronDown: Int = R.drawable.ic_ph_caret_down

    @DrawableRes val lock: Int = R.drawable.ic_ph_lock

    @DrawableRes val settings: Int = R.drawable.ic_ph_gear

    /** Sve ikone osnove sa srpskim opisom, za galeriju i proveru da svaka ima resurs. */
    val all: List<Pair<String, Int>> =
        listOf(
            "Danas" to navToday,
            "Danas (aktivno)" to navTodaySelected,
            "Plan" to navPlan,
            "Plan (aktivno)" to navPlanSelected,
            "Napredak" to navProgress,
            "Napredak (aktivno)" to navProgressSelected,
            "Podešavanja" to navSettings,
            "Podešavanja (aktivno)" to navSettingsSelected,
            "Urađeno" to check,
            "Zatvori" to close,
            "Upozorenje" to warning,
            "Informacija" to info,
            "Tajmer" to timer,
            "Pokreni" to play,
            "Pauza" to pause,
            "Plus" to plus,
            "Minus" to minus,
            "Nazad" to chevronLeft,
            "Napred" to chevronRight,
            "Gore" to chevronUp,
            "Dole" to chevronDown,
            "Zaključano" to lock,
        )
}

/**
 * Prikazuje ikonu iz [TgIcons] u boji sadržaja. [contentDescription] je `null` samo kad je ikona
 * dekorativna (tekst pored nje već nosi značenje).
 */
@Composable
fun TgIcon(
    @DrawableRes icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    size: Dp = 24.dp,
) {
    Image(
        painter = painterResource(icon),
        contentDescription = contentDescription,
        modifier = modifier.size(size),
        colorFilter = ColorFilter.tint(tint),
    )
}
