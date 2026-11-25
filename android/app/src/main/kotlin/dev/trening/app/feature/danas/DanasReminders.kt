package dev.trening.app.feature.danas

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.lakat.LakatBol
import dev.trening.app.nav.AppRoute
import dev.trening.data.prefs.ReminderKind
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.engine.model.PainMoment
import dev.trening.engine.today.NextActionKind

/** Podsetnik bez sistemske dozvole ostaje unutar otključanog ekrana. */
@Composable
internal fun DanasReminders(
    data: DanasData,
    onOpen: (DanasDestination) -> Unit,
) {
    if (data.backup.setupReminder) {
        ReminderCard(
            stringResource(R.string.backup_notification_setup_title),
            stringResource(R.string.reminder_backup_open),
            Backup,
            onOpen,
        )
    }
    if (data.action.kind in BLOCKING_ACTIONS) return
    if (ReminderKind.CHECK_IN in data.reminders) {
        ReminderCard(
            stringResource(R.string.reminder_today_check_in),
            stringResource(R.string.reminder_check_in),
            CheckIn.takeUnless { data.action.kind == NextActionKind.READINESS_CHECK },
            onOpen,
        )
    }
    val yesterday =
        data.state.view.date
            .minusDays(1)
    if (ReminderKind.MORNING_PAIN in data.reminders && yesterday in data.state.snapshot.missingMorningPainDates) {
        val route = LakatBol(yesterday, PainMoment.SUTRADAN)
        val mainRoute = actionDestination(data.action, data.state.view) as? DanasDestination.Route
        ReminderCard(
            stringResource(R.string.reminder_today_morning),
            stringResource(R.string.reminder_morning),
            route.takeUnless { it == mainRoute?.route },
            onOpen,
        )
    }
}

@Composable
private fun ReminderCard(
    title: String,
    button: String,
    route: AppRoute?,
    onOpen: (DanasDestination) -> Unit,
) {
    TgCard(modifier = Modifier.fillMaxWidth()) {
        Text(text = title, style = MaterialTheme.typography.titleMedium)
        if (route != null) {
            TgButton(
                text = button,
                onClick = { onOpen(DanasDestination.Route(route)) },
                variant = TgButtonVariant.Outline,
            )
        }
    }
}

private val BLOCKING_ACTIONS =
    setOf(
        NextActionKind.SAFETY_INSTRUCTIONS,
        NextActionKind.ASSESSMENT_REQUIRED,
        NextActionKind.CONTINUE_SETUP,
        NextActionKind.CONTINUE_SESSION,
    )
