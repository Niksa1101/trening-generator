package dev.trening.app.feature.podesavanja

import android.app.TimePickerDialog
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trening.app.R
import dev.trening.data.prefs.ReminderSettings
import dev.trening.data.prefs.ReminderTime
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSwitch
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
internal fun ReminderSettingsPage(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val app = dependencies.app
    val settings by dependencies.preferences.reminderSettings.collectAsStateWithLifecycle(null)
    val coordinator = app.reminderCoordinator
    var canNotify by remember(coordinator) { mutableStateOf(coordinator.canNotify()) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { canNotify = coordinator.canNotify() }
    var failed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val update: ((ReminderSettings) -> ReminderSettings) -> Unit = { change ->
        scope.launch {
            failed =
                try {
                    coordinator.updateSettings(dependencies.session, change)
                    false
                } catch (_: IOException) {
                    true
                }
        }
    }
    PodesavanjaPage(title = title, routeName = "Podsetnici", modifier = modifier, onBack = onBack) {
        if (!canNotify) PodesavanjaBody(stringResource(R.string.reminder_notifications_disabled))
        if (failed) {
            TgAlert(title = stringResource(R.string.reminder_settings_error), variant = TgAlertVariant.Destructive)
        }
        settings?.let { current ->
            TimedReminderSettings(
                title = stringResource(R.string.reminder_check_in),
                description = stringResource(R.string.reminder_check_in_description),
                timeLabel = stringResource(R.string.reminder_time_check_in),
                time = current.checkIn,
                onToggle = { enabled -> update { it.copy(checkIn = it.checkIn.copy(enabled = enabled)) } },
                onTime = { minute -> update { it.copy(checkIn = it.checkIn.copy(minuteOfDay = minute)) } },
            )
            TgSeparator()
            TimedReminderSettings(
                title = stringResource(R.string.reminder_morning),
                description = stringResource(R.string.reminder_morning_description),
                timeLabel = stringResource(R.string.reminder_time_morning),
                time = current.morningPain,
                onToggle = { enabled -> update { it.copy(morningPain = it.morningPain.copy(enabled = enabled)) } },
                onTime = { minute -> update { it.copy(morningPain = it.morningPain.copy(minuteOfDay = minute)) } },
            )
            TgSeparator()
            TgSwitch(
                checked = current.backupEnabled,
                onCheckedChange = { enabled -> update { it.copy(backupEnabled = enabled) } },
                label = stringResource(R.string.reminder_backup),
                description = stringResource(R.string.reminder_backup_description),
            )
        }
    }
}

@Composable
private fun TimedReminderSettings(
    title: String,
    description: String,
    timeLabel: String,
    time: ReminderTime,
    onToggle: (Boolean) -> Unit,
    onTime: (Int) -> Unit,
) {
    val context = LocalContext.current
    val localTime = LocalTime.ofSecondOfDay(60L * time.minuteOfDay)
    TgSwitch(checked = time.enabled, onCheckedChange = onToggle, label = title, description = description)
    TgButton(
        text = stringResource(R.string.reminder_time_label, timeLabel, TIME_FORMAT.format(localTime)),
        onClick = {
            TimePickerDialog(
                context,
                { _, hour, minute -> onTime(hour * 60 + minute) },
                localTime.hour,
                localTime.minute,
                true,
            ).show()
        },
        enabled = time.enabled,
        variant = TgButtonVariant.Outline,
        modifier = Modifier.fillMaxWidth(),
    )
}

private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)
