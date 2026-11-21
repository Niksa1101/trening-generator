package dev.trening.app.lock

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import dev.trening.app.R
import dev.trening.data.security.DbOpenFailure
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.theme.TgTheme

/** Test tag ekrana kapije (`NoScreenLock`, `FirstStart`, `Locked`, `SchemaMismatch`, `Recovery`). */
fun lockScreenTag(name: String): String = "lock:$name"

/** Poruka za grešku koja vodi na "pokušaj ponovo" (ostale greške ovde ne stižu, vidi [LockPolicy.afterFailure]). */
@StringRes
internal fun retryMessage(failure: DbOpenFailure): Int =
    when (failure) {
        DbOpenFailure.NotAuthenticated -> R.string.lock_error_auth
        DbOpenFailure.KeystoreUnavailable -> R.string.lock_error_keystore
        DbOpenFailure.KeyFileReadFailed -> R.string.lock_error_read
        DbOpenFailure.KeyFileWriteFailed -> R.string.lock_error_write
        DbOpenFailure.KeyInvalidated,
        DbOpenFailure.KeyFileMissing,
        DbOpenFailure.KeyFileCorrupt,
        DbOpenFailure.WrongKey,
        DbOpenFailure.DatabaseCorrupt,
        DbOpenFailure.SchemaMismatch,
        -> R.string.lock_error_other
    }

@Composable
private fun LockLayout(
    tag: String,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(TgTheme.spacing.gutter)
                .testTag(lockScreenTag(tag)),
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg, Alignment.CenterVertically),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

@Composable
private fun BodyText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Telefon nema zaključavanje ekrana (F1.4): uputstvo, bez ključa. */
@Composable
fun NoScreenLockScreen(
    onOpenSettings: () -> Unit,
    onRecheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LockLayout(tag = "NoScreenLock", title = stringResource(R.string.lock_noscreen_title), modifier = modifier) {
        BodyText(stringResource(R.string.lock_noscreen_body))
        BodyText(stringResource(R.string.lock_noscreen_step1))
        BodyText(stringResource(R.string.lock_noscreen_step2))
        BodyText(stringResource(R.string.lock_noscreen_step3))
        TgButton(
            text = stringResource(R.string.lock_noscreen_open),
            onClick = onOpenSettings,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
        TgButton(
            text = stringResource(R.string.lock_noscreen_recheck),
            onClick = onRecheck,
            variant = TgButtonVariant.Outline,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Prvi start: "Počni od nule" ili "Imam backup" (TECH 6.2). */
@Composable
fun FirstStartScreen(
    failure: DbOpenFailure?,
    busy: Boolean,
    onFresh: () -> Unit,
    onBackup: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LockLayout(tag = "FirstStart", title = stringResource(R.string.lock_first_title), modifier = modifier) {
        BodyText(stringResource(R.string.lock_first_body))
        failure?.let { TgAlert(title = stringResource(retryMessage(it)), variant = TgAlertVariant.Warning) }
        TgButton(
            text = stringResource(R.string.lock_first_fresh),
            onClick = onFresh,
            enabled = !busy,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
        TgButton(
            text = stringResource(R.string.lock_first_backup),
            onClick = onBackup,
            enabled = !busy,
            variant = TgButtonVariant.Outline,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) BodyText(stringResource(R.string.lock_busy))
    }
}

/** Zaključano: dugme "Otključaj"; posle 3 uzastopna neuspeha i ponuda oporavka (D159). */
@Composable
fun LockedScreen(
    state: LockState.Locked,
    busy: Boolean,
    onUnlock: () -> Unit,
    onRecovery: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LockLayout(tag = "Locked", title = stringResource(R.string.lock_title), modifier = modifier) {
        BodyText(stringResource(R.string.lock_body))
        state.failure?.let { TgAlert(title = stringResource(retryMessage(it)), variant = TgAlertVariant.Warning) }
        TgButton(
            text = stringResource(R.string.lock_unlock),
            onClick = onUnlock,
            enabled = !busy,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
        if (busy) BodyText(stringResource(R.string.lock_busy))
        if (state.offerRecovery) {
            TgAlert(
                title = stringResource(R.string.lock_recovery_title),
                description = stringResource(R.string.lock_recovery_body),
            )
            TgButton(
                text = stringResource(R.string.lock_recovery_open),
                onClick = onRecovery,
                variant = TgButtonVariant.Outline,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
fun CloseFailedScreen(modifier: Modifier = Modifier) {
    LockLayout(tag = "CloseFailed", title = stringResource(R.string.lock_title), modifier = modifier) {
        TgAlert(title = stringResource(R.string.lock_error_close), variant = TgAlertVariant.Warning)
    }
}

/**
 * Šema baze nije podržana (TECH 7.7): "ažuriraj aplikaciju", nikad ponuda brisanja. [onManualBackup] je `null`
 * dok backup bez otvorene sesije ne postoji (T053); tada dugme nije prikazano.
 */
@Composable
fun SchemaMismatchScreen(
    onRetry: () -> Unit,
    onManualBackup: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LockLayout(tag = "SchemaMismatch", title = stringResource(R.string.lock_schema_title), modifier = modifier) {
        BodyText(stringResource(R.string.lock_schema_body))
        if (onManualBackup != null) {
            TgButton(
                text = stringResource(R.string.lock_schema_backup),
                onClick = onManualBackup,
                size = TgButtonSize.Large,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TgButton(
            text = stringResource(R.string.lock_schema_retry),
            onClick = onRetry,
            variant = if (onManualBackup != null) TgButtonVariant.Outline else TgButtonVariant.Default,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
