package dev.trening.app.lock

import android.app.Activity
import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import dev.trening.app.R
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.backup.Restore
import dev.trening.app.feature.kljuc.KljucNevazi
import dev.trening.app.nav.AppRoute
import dev.trening.app.ui.PlaceholderScreen

/**
 * Ulaz u otključanu sesiju: [session] i ruta [startRoute] koju shell otvara odmah (npr. restore posle
 * "Imam backup"); [onConsumeStartRoute] javlja kapiji da je potrošena (rotacija je ne ponavlja).
 */
class GateSession(
    val session: SessionContainer,
    val startRoute: AppRoute?,
    val onConsumeStartRoute: () -> Unit,
)

/**
 * Kapija iznad NavHost-a (TECH 5.5, 6.2): [content] (cela navigacija) se komponuje tek kad postoji
 * otvorena sesija, pa pre otključavanja ne postoji nijedan composable sa podacima (AT31). Lock ekran nije ruta.
 *
 * - [authenticator] je `BiometricPrompt` iz `Activity`-ja; testovi prosleđuju lažni.
 * - Ispod kapije `LocalViewModelStoreOwner` je sesija: ViewModel-i i NavController žive koliko sesija, a
 *   zaključavanje ih briše (T034, D159).
 * - [onManualBackup] je ponuda ručnog backupa na ekranu greške šeme; `null` dok T053 ne obezbedi izvoz bez sesije.
 * - [autoPrompt]: prompt se sam pokreće kad je ekran zaključan i u prvom planu.
 */
@Composable
fun LockGate(
    app: AppContainer,
    modifier: Modifier = Modifier,
    authenticator: CipherAuthenticator? = null,
    onManualBackup: (() -> Unit)? = null,
    autoPrompt: Boolean = true,
    content: @Composable (GateSession) -> Unit,
) {
    val manager = app.sessionManager
    val state by manager.state.collectAsStateWithLifecycle()
    val busy by manager.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val unlockTexts =
        PromptTexts(stringResource(R.string.lock_prompt_title), stringResource(R.string.lock_prompt_subtitle))
    val createTexts =
        PromptTexts(stringResource(R.string.lock_prompt_title_new), stringResource(R.string.lock_prompt_subtitle))
    val activity = remember(context) { context.findFragmentActivity() }
    val unlockAuth =
        authenticator ?: remember(activity, unlockTexts) { activity?.let { BiometricAuthenticator(it, unlockTexts) } }
    val createAuth =
        authenticator ?: remember(activity, createTexts) { activity?.let { BiometricAuthenticator(it, createTexts) } }

    // Povratak iz Podešavanja telefona (ili iz sistemskog dijaloga): ponovo proveri zaključavanje ekrana.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { manager.refresh() }

    when (val current = state) {
        LockState.NoScreenLock ->
            NoScreenLockScreen(
                onOpenSettings = { context.openScreenLockSettings() },
                onRecheck = manager::refresh,
                modifier = modifier,
            )

        is LockState.FirstStart ->
            FirstStartScreen(
                failure = current.failure,
                busy = busy,
                onFresh = { createAuth?.let(manager::startFresh) },
                onBackup = { createAuth?.let(manager::startFromBackup) },
                modifier = modifier,
            )

        is LockState.Locked -> {
            val lifecycleOwner = LocalLifecycleOwner.current
            val isScreenActive = {
                lifecycleOwner.lifecycle.currentStateFlow.value
                    .isAtLeast(Lifecycle.State.RESUMED)
            }
            if (autoPrompt && unlockAuth != null) {
                LaunchedEffect(lifecycleOwner, unlockAuth) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                        manager.unlock(unlockAuth, isScreenActive)
                    }
                }
            }
            LockedScreen(
                state = current,
                busy = busy,
                onUnlock = { unlockAuth?.let { manager.unlock(it, isScreenActive) } },
                onRecovery = manager::openRecovery,
                modifier = modifier,
            )
        }

        // Placeholder: T070 menja ovaj ekran pravim `KljucNevazi` (bez sesije, jer baza ne može da se otvori).
        is LockState.Recovery ->
            PlaceholderScreen(
                routeName = KljucNevazi::class.simpleName.orEmpty(),
                title = stringResource(R.string.kljuc_nevazi_title),
                modifier = modifier,
                onBack = manager::backToLock,
            )

        LockState.SchemaMismatch ->
            SchemaMismatchScreen(onRetry = manager::backToLock, onManualBackup = onManualBackup, modifier = modifier)

        LockState.CloseFailed -> CloseFailedScreen(modifier)

        is LockState.Unlocked -> {
            val entry =
                GateSession(
                    session = current.session,
                    startRoute = if (current.restoreHandoff) Restore else null,
                    onConsumeStartRoute = manager::consumeRestoreHandoff,
                )
            CompositionLocalProvider(LocalViewModelStoreOwner provides current.session) { content(entry) }
        }
    }
}

private tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }

/** Otvara postavljanje zaključavanja ekrana; ako telefon nema taj ekran, opšta podešavanja bezbednosti. */
private fun Context.openScreenLockSettings() {
    val intents = listOf(Intent(DevicePolicyManager.ACTION_SET_NEW_PASSWORD), Intent(Settings.ACTION_SECURITY_SETTINGS))
    for (intent in intents) {
        try {
            if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
            return
        } catch (_: ActivityNotFoundException) {
            // Sledeći pokušaj.
        }
    }
}
