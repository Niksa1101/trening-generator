package dev.trening.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import dev.trening.app.lock.LockGate
import dev.trening.app.nav.AppShell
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
        if (BuildConfig.SECURE_SCREENS) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            setRecentsScreenshotEnabled(false)
        }
        enableEdgeToEdge()
        val app = (application as TreningApp).container
        setContent {
            TgTheme {
                LockGate(app) { session -> AppShell(app = app, session = session) }
            }
        }
    }

    override fun setRecentsScreenshotEnabled(enabled: Boolean) {
        super.setRecentsScreenshotEnabled(enabled)
        recentsScreenshotEnabled = enabled
    }
}
