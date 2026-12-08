package dev.trening.app.feature.kljuc

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.trening.app.R
import dev.trening.app.di.AppContainer
import dev.trening.app.feature.backup.RestoreContent
import dev.trening.app.lock.BiometricAuthenticator
import dev.trening.app.lock.CipherAuthenticator
import dev.trening.app.lock.PromptTexts
import dev.trening.app.lock.findFragmentActivity
import dev.trening.data.security.DbOpenFailure
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgCardTone
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgScreenHeader
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgTheme

internal const val KLJUC_SCREEN_TAG = "kljuc_nevazi_screen"
internal const val KLJUC_PASSWORD_TAG = "kljuc_nevazi_password"
internal const val KLJUC_UNLOCK_TAG = "kljuc_nevazi_unlock"
internal const val KLJUC_RESTORE_TAG = "kljuc_nevazi_restore"
internal const val KLJUC_START_OVER_TAG = "kljuc_nevazi_start_over"
internal const val KLJUC_MESSAGE_TAG = "kljuc_nevazi_message"

/**
 * Skladište ViewModel-a za ekrane oporavka: sesije nema, a ViewModel-i aktivnosti bi zadržali staro stanje
 * (npr. završen restore) pri sledećem ulasku. Preživljava rotaciju (drži ga aktivnost), a prazni se kad ekran
 * zaista nestane ([KljucNevaziRecovery]).
 */
internal class RecoveryStoreHolder : ViewModel() {
    val owner: ViewModelStoreOwner =
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = ViewModelStore()
        }

    override fun onCleared() {
        owner.viewModelStore.clear()
    }
}

/**
 * Ekran `KljucNevazi` bez sesije (TECH 6.4, PRD AT32): `LockGate` ga prikazuje kad baza ne može da se otvori
 * ([dev.trening.app.lock.LockState.Recovery]). Opcije: (a) lozinka za backup, (b) restore iz backupa,
 * (c) počni od nule uz kucanje "OBRIŠI". Fajl baze se ne briše dok korisnik ne izabere (c) ili dok restore ne uspe.
 */
@Composable
internal fun KljucNevaziRecovery(
    app: AppContainer,
    failure: DbOpenFailure,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    holder: RecoveryStoreHolder = viewModel(),
) {
    val activity = LocalContext.current.findFragmentActivity()
    DisposableEffect(holder, activity) {
        onDispose {
            // Rotacija ponovo pravi aktivnost: stanje ostaje. Odlazak sa ekrana (otključano, nazad) ga briše.
            if (activity?.isChangingConfigurations != true) holder.owner.viewModelStore.clear()
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides holder.owner) {
        val useCase = app.kljucNevazi
        val options = remember(failure) { useCase.options(failure) }
        var restoring by rememberSaveable { mutableStateOf(false) }
        if (restoring) {
            RestoreContent(
                restore = app.restoreBackup,
                zone = remember(app) { app.clock.zone() },
                title = stringResource(R.string.backup_restore_title),
                recreateKek = options.restoreReplacesKek,
                modifier = modifier,
                onBack = { restoring = false },
            )
        } else {
            KljucNevaziContent(
                failure = failure,
                options = options,
                model = viewModel { KljucNevaziViewModel(useCase, failure) },
                onRestore = { restoring = true },
                onBack = onBack,
                modifier = modifier,
            )
        }
    }
}

@Composable
internal fun KljucNevaziContent(
    failure: DbOpenFailure,
    options: KljucNevaziOptions,
    model: KljucNevaziViewModel,
    onRestore: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    authenticator: CipherAuthenticator? = rememberKljucAuthenticator(),
) {
    val state by model.state.collectAsStateWithLifecycle()
    var confirmingStartOver by rememberSaveable { mutableStateOf(false) }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .testTag(KLJUC_SCREEN_TAG)
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md),
    ) {
        TgScreenHeader(
            title = stringResource(R.string.kljuc_nevazi_title),
            onBack = onBack,
            backEnabled = !state.working,
        )
        Intro(failure)
        state.message?.let { Message(it) }
        if (state.working) {
            TgAlert(
                title = stringResource(R.string.kljuc_working),
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (options.canUnlockWithPassword) {
            TgCard(
                tone = TgCardTone.Highlight,
                header = { TgCardHeader(title = stringResource(R.string.kljuc_password_heading)) },
            ) {
                Body(stringResource(R.string.kljuc_password_body))
                TgTextField(
                    value = model.password,
                    onValueChange = model::onPasswordChange,
                    label = stringResource(R.string.kljuc_password_label),
                    enabled = !state.working,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation =
                        if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingContent = {
                        TgButton(
                            text =
                                stringResource(
                                    if (passwordVisible) R.string.kljuc_password_hide else R.string.kljuc_password_show,
                                ),
                            variant = TgButtonVariant.Ghost,
                            onClick = { passwordVisible = !passwordVisible },
                        )
                    },
                    modifier = Modifier.testTag(KLJUC_PASSWORD_TAG),
                )
                TgButton(
                    text = stringResource(R.string.kljuc_password_unlock),
                    onClick = { authenticator?.let(model::unlockWithPassword) },
                    enabled = !state.working && model.password.isNotEmpty() && authenticator != null,
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().testTag(KLJUC_UNLOCK_TAG),
                )
            }
        }
        TgCard(
            tone = if (options.canUnlockWithPassword) TgCardTone.Default else TgCardTone.Highlight,
            header = { TgCardHeader(title = stringResource(R.string.kljuc_restore_heading)) },
        ) {
            Body(stringResource(R.string.kljuc_restore_body))
            TgButton(
                text = stringResource(R.string.kljuc_restore_button),
                onClick = onRestore,
                enabled = !state.working,
                size = TgButtonSize.Large,
                variant = if (options.canUnlockWithPassword) TgButtonVariant.Outline else TgButtonVariant.Default,
                modifier = Modifier.fillMaxWidth().testTag(KLJUC_RESTORE_TAG),
            )
        }
        if (options.canStartOver) {
            TgCard(header = { TgCardHeader(title = stringResource(R.string.kljuc_start_over_heading)) }) {
                Body(stringResource(R.string.kljuc_start_over_body))
                TgButton(
                    text = stringResource(R.string.kljuc_start_over_button),
                    onClick = { confirmingStartOver = true },
                    enabled = !state.working,
                    size = TgButtonSize.Large,
                    variant = TgButtonVariant.Destructive,
                    modifier = Modifier.fillMaxWidth().testTag(KLJUC_START_OVER_TAG),
                )
            }
        }
    }
    if (confirmingStartOver && options.canStartOver) {
        TgConfirmDialog(
            title = stringResource(R.string.kljuc_start_over_dialog_title),
            message = stringResource(R.string.kljuc_start_over_dialog_body),
            confirmLabel = stringResource(R.string.kljuc_start_over_dialog_confirm),
            destructive = true,
            typedConfirmation = DataEraser.CONFIRMATION_WORD,
            onConfirm = {
                confirmingStartOver = false
                model.startOver(DataEraser.CONFIRMATION_WORD)
            },
            onDismiss = { confirmingStartOver = false },
        )
    }
}

@Composable
private fun Intro(failure: DbOpenFailure) {
    val (title, body) =
        when (failure) {
            DbOpenFailure.KeyInvalidated, DbOpenFailure.KeyFileMissing, DbOpenFailure.KeyFileCorrupt ->
                R.string.kljuc_intro_key_title to R.string.kljuc_intro_key_body
            DbOpenFailure.WrongKey, DbOpenFailure.DatabaseCorrupt ->
                R.string.kljuc_intro_database_title to R.string.kljuc_intro_database_body
            else -> R.string.kljuc_intro_other_title to R.string.kljuc_intro_other_body
        }
    TgAlert(title = stringResource(title), description = stringResource(body))
}

@Composable
private fun Message(message: KljucNevaziMessage) {
    TgAlert(
        title = stringResource(R.string.kljuc_error_title),
        description = stringResource(messageOf(message)),
        variant = TgAlertVariant.Destructive,
        modifier = Modifier.testTag(KLJUC_MESSAGE_TAG).semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun rememberKljucAuthenticator(): CipherAuthenticator? {
    val context = LocalContext.current
    val texts =
        PromptTexts(stringResource(R.string.kljuc_prompt_title), stringResource(R.string.kljuc_prompt_subtitle))
    return remember(context, texts) { context.findFragmentActivity()?.let { BiometricAuthenticator(it, texts) } }
}

internal fun messageOf(message: KljucNevaziMessage): Int =
    when (message) {
        KljucNevaziMessage.WRONG_PASSWORD -> R.string.kljuc_error_wrong_password
        KljucNevaziMessage.NO_ESCROW -> R.string.kljuc_error_no_escrow
        KljucNevaziMessage.UNREADABLE -> R.string.kljuc_error_unreadable
        KljucNevaziMessage.NOT_AUTHENTICATED -> R.string.kljuc_error_not_authenticated
        KljucNevaziMessage.KEY_MISMATCH -> R.string.kljuc_error_key_mismatch
        KljucNevaziMessage.KEYSTORE -> R.string.kljuc_error_keystore
        KljucNevaziMessage.BUSY -> R.string.kljuc_error_busy
        KljucNevaziMessage.ERASE_DATABASE -> R.string.kljuc_error_erase_database
        KljucNevaziMessage.ERASE_KEYS -> R.string.kljuc_error_erase_keys
    }
