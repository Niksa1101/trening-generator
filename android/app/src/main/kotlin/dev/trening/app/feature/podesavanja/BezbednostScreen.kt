package dev.trening.app.feature.podesavanja

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.data.prefs.LockTimeout
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.theme.TgTheme

internal fun lockTimeoutTag(timeout: LockTimeout): String = "podesavanja_lock_timeout_${timeout.minutes}"

internal const val LOCK_NOW_TAG = "podesavanja_lock_now"

@StringRes
internal fun LockTimeout.label(): Int =
    when (this) {
        LockTimeout.IMMEDIATELY -> R.string.podesavanja_bezbednost_timeout_0
        LockTimeout.ONE_MINUTE -> R.string.podesavanja_bezbednost_timeout_1
        LockTimeout.FIVE_MINUTES -> R.string.podesavanja_bezbednost_timeout_5
        LockTimeout.FIFTEEN_MINUTES -> R.string.podesavanja_bezbednost_timeout_15
    }

/** Bezbednost: vreme do ponovnog zaključavanja (D104) i ručno "Zaključaj" (T034). */
@Composable
internal fun BezbednostScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    model: BezbednostViewModel = viewModel { BezbednostViewModel(dependencies.preferences, dependencies.lockNow) },
) {
    val selected = model.timeout.collectAsStateWithLifecycle().value
    PodesavanjaPage(title = title, routeName = "Bezbednost", modifier = modifier, onBack = onBack) {
        PodesavanjaBody(stringResource(R.string.podesavanja_bezbednost_opis))
        PodesavanjaSectionHeading(stringResource(R.string.podesavanja_bezbednost_timeout_heading))
        if (selected != null) {
            RadioGroup {
                LockTimeout.entries.forEach { option ->
                    RadioOption(
                        label = stringResource(option.label()),
                        selected = option == selected,
                        onSelect = { model.select(option) },
                        modifier = Modifier.testTag(lockTimeoutTag(option)),
                    )
                }
            }
        }
        TgSeparator()
        PodesavanjaSectionHeading(stringResource(R.string.podesavanja_bezbednost_lock_heading))
        PodesavanjaBody(stringResource(R.string.podesavanja_bezbednost_lock_opis))
        TgButton(
            text = stringResource(R.string.podesavanja_bezbednost_lock_button),
            onClick = model::lock,
            size = TgButtonSize.Large,
            variant = TgButtonVariant.Default,
            modifier = Modifier.fillMaxWidth().testTag(LOCK_NOW_TAG),
        )
    }
}

/** Grupa radio opcija (TalkBack je čita kao jednu grupu). */
@Composable
internal fun RadioGroup(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xs),
    ) {
        content()
    }
}

/**
 * Radio red: ceo red je meta (najmanje 48dp, Role.RadioButton); izbor se vidi i po krugu, ne samo po boji,
 * a tekst se prelama pri većem fontu.
 */
@Composable
internal fun RadioOption(
    label: String,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
    description: String? = null,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
                .heightIn(min = TgTheme.spacing.touchTarget)
                .padding(vertical = TgTheme.spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, style = MaterialTheme.typography.bodyLarge)
            if (description != null) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
