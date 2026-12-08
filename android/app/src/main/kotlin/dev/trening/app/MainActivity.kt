package dev.trening.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dev.trening.app.di.AppContainer
import dev.trening.app.feature.reminders.ACTION_OPEN_REMINDERS
import dev.trening.app.lock.LockGate
import dev.trening.app.nav.AppShell
import dev.trening.app.notification.ACTION_SAVE_BACKUP
import dev.trening.designsystem.theme.TgTheme

/**
 * Jedina Activity (TECH 3.1, 5.5). `FragmentActivity` zbog `BiometricPrompt` (T034).
 * Ceo prozor je `FLAG_SECURE` i bez snimka u recents (TECH 6.5, PRD F1.6); debug build to može
 * isključiti sa `-Papp.debugSecureScreens=false` (`BuildConfig.SECURE_SCREENS`).
 */
class MainActivity : FragmentActivity() {
    /** Poslednja vrednost prosleđena [setRecentsScreenshotEnabled]; platforma nema getter (test). */
    internal var recentsScreenshotEnabled: Boolean = true
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent = withoutDeepLink(intent)
        val app = (application as TreningApp).container
        if (savedInstanceState == null) takeNotificationAction(intent, app)
        if (BuildConfig.SECURE_SCREENS) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setRecentsScreenshotEnabled(false)
        }
        // Aplikacija je uvek tamna: svetle ikonice statusne i navigacione trake i kad je sistem u svetloj temi (D243).
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            TgTheme {
                LockGate(app) { entry ->
                    AppShell(
                        app = app,
                        session = entry.session,
                        startRoute = entry.startRoute,
                        onConsumeStartRoute = entry.onConsumeStartRoute,
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        val sanitized = withoutDeepLink(intent)
        super.onNewIntent(sanitized)
        setIntent(sanitized)
        takeNotificationAction(sanitized, (application as TreningApp).container)
    }

    override fun onStart() {
        super.onStart()
        (application as TreningApp).autoLockObserver.onStart()
    }

    override fun onStop() {
        (application as TreningApp).autoLockObserver.onStop(isChangingConfigurations)
        super.onStop()
    }

    override fun setRecentsScreenshotEnabled(enabled: Boolean) {
        super.setRecentsScreenshotEnabled(enabled)
        recentsScreenshotEnabled = enabled
    }

    /** Akcije sa bele liste čekaju otključavanje. */
    private fun takeNotificationAction(
        intent: Intent,
        app: AppContainer,
    ) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        when (intent.action) {
            ACTION_SAVE_BACKUP -> app.backupSaveRequests.request()
            ACTION_OPEN_REMINDERS -> app.reminderCoordinator.requestOpen()
        }
    }

    private companion object {
        /**
         * Kopija bez extras i data: `NavController` iz Intent-a čita `KEY_DEEP_LINK_IDS`/`data` i
         * otvorio bi proizvoljnu rutu (npr. `KljucNevazi`) bez ikakve provere. Aplikacija nema deep
         * link-ove; tap na notifikaciju koristi samo akciju sa bele liste (T084), nikad extras za rutu.
         */
        fun withoutDeepLink(source: Intent): Intent =
            Intent(source).apply {
                replaceExtras(null as Bundle?)
                data = null
            }
    }
}
