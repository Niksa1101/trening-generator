package dev.trening.app.nav

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import dev.trening.app.R
import dev.trening.designsystem.theme.TgIcons
import kotlinx.serialization.Serializable

/** Graf taba Danas (donja traka je vidljiva na svakoj ruti unutar grafa taba). */
@Serializable
data object DanasGraph : AppRoute

/** Graf taba Plan: `Plan` → `PlanCycle` → `PlanWeek` → `PlanDay`. */
@Serializable
data object PlanGraph : AppRoute

/** Graf taba Napredak. */
@Serializable
data object NapredakGraph : AppRoute

/** Graf taba Podešavanja sa podekranima (i Backup/Restore). */
@Serializable
data object PodesavanjaGraph : AppRoute

/** Ugnežden graf wizarda, bez donje trake (TECH 5.5). */
@Serializable
data object WizardGraph : AppRoute

/** Tabovi donje trake (TECH 5.5, PRD F22): uvek ikona **i** tekst. */
enum class TopLevelTab(
    val graph: AppRoute,
    @param:StringRes val labelRes: Int,
    @param:DrawableRes val icon: Int,
    @param:DrawableRes val selectedIcon: Int,
) {
    DANAS(DanasGraph, R.string.common_nav_danas, TgIcons.navToday, TgIcons.navTodaySelected),
    PLAN(PlanGraph, R.string.common_nav_plan, TgIcons.navPlan, TgIcons.navPlanSelected),
    NAPREDAK(NapredakGraph, R.string.common_nav_napredak, TgIcons.navProgress, TgIcons.navProgressSelected),
    PODESAVANJA(
        PodesavanjaGraph,
        R.string.common_nav_podesavanja,
        TgIcons.navSettings,
        TgIcons.navSettingsSelected,
    ),
}
