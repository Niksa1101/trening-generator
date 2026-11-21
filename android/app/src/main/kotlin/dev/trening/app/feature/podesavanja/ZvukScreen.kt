package dev.trening.app.feature.podesavanja

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgSwitch

internal const val SOUND_SWITCH_TAG = "podesavanja_zvuk_sound"
internal const val VIBRATION_SWITCH_TAG = "podesavanja_zvuk_vibration"
internal const val KEEP_SCREEN_SWITCH_TAG = "podesavanja_zvuk_keep_screen"
internal const val USAGE_ALARM_TAG = "podesavanja_zvuk_usage_alarm"
internal const val USAGE_NOTIFICATION_TAG = "podesavanja_zvuk_usage_notification"

/**
 * Zvuk i vibracija tajmera (PRD F6.4, F11, TECH 8.4): zvuk i vibracija se uključuju odvojeno, ekran može da
 * ostane upaljen tokom EMOM-a i beep testa, a zvuk se pušta kao alarm ili kao obaveštenje.
 * Svaki prekidač je jedan red (min. 48dp) sa tekstom; TalkBack čita naziv i stanje.
 */
@Composable
internal fun ZvukIVibracijaScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    model: ZvukViewModel = viewModel { ZvukViewModel(dependencies.preferences) },
) {
    val sound = model.sound.collectAsStateWithLifecycle().value
    val vibration = model.vibration.collectAsStateWithLifecycle().value
    val keepScreen = model.keepScreenOn.collectAsStateWithLifecycle().value
    val usageAlarm = model.usageAlarm.collectAsStateWithLifecycle().value
    PodesavanjaPage(title = title, routeName = "ZvukIVibracija", modifier = modifier, onBack = onBack) {
        PodesavanjaBody(stringResource(R.string.podesavanja_zvuk_opis))
        if (sound != null) {
            TgSwitch(
                checked = sound,
                onCheckedChange = model::setSound,
                label = stringResource(R.string.podesavanja_zvuk_sound),
                description = stringResource(R.string.podesavanja_zvuk_sound_opis),
                modifier = Modifier.testTag(SOUND_SWITCH_TAG),
            )
        }
        if (vibration != null) {
            TgSwitch(
                checked = vibration,
                onCheckedChange = model::setVibration,
                label = stringResource(R.string.podesavanja_zvuk_vibration),
                description = stringResource(R.string.podesavanja_zvuk_vibration_opis),
                modifier = Modifier.testTag(VIBRATION_SWITCH_TAG),
            )
        }
        if (keepScreen != null) {
            TgSwitch(
                checked = keepScreen,
                onCheckedChange = model::setKeepScreenOn,
                label = stringResource(R.string.podesavanja_zvuk_keep_screen),
                description = stringResource(R.string.podesavanja_zvuk_keep_screen_opis),
                modifier = Modifier.testTag(KEEP_SCREEN_SWITCH_TAG),
            )
        }
        if (usageAlarm != null) {
            TgSeparator()
            PodesavanjaSectionHeading(stringResource(R.string.podesavanja_zvuk_usage_heading))
            RadioGroup {
                RadioOption(
                    label = stringResource(R.string.podesavanja_zvuk_usage_alarm),
                    description = stringResource(R.string.podesavanja_zvuk_usage_alarm_opis),
                    selected = usageAlarm,
                    onSelect = { model.setUsageAlarm(true) },
                    modifier = Modifier.testTag(USAGE_ALARM_TAG),
                )
                RadioOption(
                    label = stringResource(R.string.podesavanja_zvuk_usage_notification),
                    description = stringResource(R.string.podesavanja_zvuk_usage_notification_opis),
                    selected = !usageAlarm,
                    onSelect = { model.setUsageAlarm(false) },
                    modifier = Modifier.testTag(USAGE_NOTIFICATION_TAG),
                )
            }
        }
    }
}
