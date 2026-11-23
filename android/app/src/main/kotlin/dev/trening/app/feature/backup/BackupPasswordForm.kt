package dev.trening.app.feature.backup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import dev.trening.app.R
import dev.trening.data.backup.BackupPasswordPolicy
import dev.trening.data.backup.PasswordCheck
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme

const val BACKUP_PASSWORD_FIELD_TAG = "backup_password"
const val BACKUP_PASSWORD_CONFIRM_TAG = "backup_password_confirm"
const val BACKUP_PASSWORD_SUBMIT_TAG = "backup_password_submit"
const val BACKUP_PASSWORD_WARNING_TAG = "backup_password_warning"

/**
 * Stanje obrasca za backup lozinku: dva unosa. Drži se u memoriji ViewModel-a (preživljava rotaciju), nikad u
 * `rememberSaveable` ni u log; [clear] ga briše čim je lozinka sačuvana ili obrazac zatvoren. Isti obrazac koristi i
 * korak "backup" u wizardu (T075).
 */
class BackupPasswordFormState {
    var password by mutableStateOf("")
        private set
    var confirmation by mutableStateOf("")
        private set

    fun onPasswordChange(value: String) {
        password = value
    }

    fun onConfirmationChange(value: String) {
        confirmation = value
    }

    fun clear() {
        password = ""
        confirmation = ""
    }
}

/**
 * Obrazac za postavljanje ili promenu backup lozinke (PRD F12.6): unos dvaput, najmanje 12 znakova, upozorenje da se
 * lozinka **ne može povratiti** i savet o menadžeru lozinki. Lozinka je uvek sakrivena, a posle čuvanja se nikad ne
 * prikazuje. [check] je ishod poslednjeg pokušaja ([PasswordCheck.Valid] ili `null` = bez greške).
 */
@Composable
fun BackupPasswordForm(
    state: BackupPasswordFormState,
    submitLabel: String,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    check: PasswordCheck? = null,
    enabled: Boolean = true,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        TgAlert(
            title = stringResource(R.string.backup_password_warning_title),
            description = stringResource(R.string.backup_password_warning_body),
            variant = TgAlertVariant.Warning,
            modifier = Modifier.testTag(BACKUP_PASSWORD_WARNING_TAG),
        )
        Text(
            text = stringResource(R.string.backup_password_tip),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TgTextField(
            value = state.password,
            onValueChange = state::onPasswordChange,
            label = stringResource(R.string.backup_password_label),
            supportingText = stringResource(R.string.backup_password_hint, BackupPasswordPolicy.MIN_LENGTH),
            errorText = if (check is PasswordCheck.TooShort) tooShort(check) else null,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag(BACKUP_PASSWORD_FIELD_TAG),
        )
        TgTextField(
            value = state.confirmation,
            onValueChange = state::onConfirmationChange,
            label = stringResource(R.string.backup_password_confirm_label),
            errorText = mismatchText(check),
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            visualTransformation = PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth().testTag(BACKUP_PASSWORD_CONFIRM_TAG),
        )
        TgButton(
            text = submitLabel,
            onClick = onSubmit,
            enabled = enabled && state.password.isNotEmpty() && state.confirmation.isNotEmpty(),
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(BACKUP_PASSWORD_SUBMIT_TAG),
        )
    }
}

@Composable
private fun mismatchText(check: PasswordCheck?): String? =
    if (check == PasswordCheck.Mismatch) stringResource(R.string.backup_password_mismatch) else null

@Composable
private fun tooShort(check: PasswordCheck.TooShort): String =
    stringResource(R.string.backup_password_too_short, check.minLength)
