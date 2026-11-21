package dev.trening.app.lock

import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import dev.trening.app.log.Logx
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import kotlin.coroutines.resume

/** Tekstovi sistemskog prompta; ne smeju sadržati zdravstvene podatke (lock ekran, F1.6). */
data class PromptTexts(
    val title: String,
    val subtitle: String?,
)

/**
 * `BiometricPrompt` sa `CryptoObject` i `BIOMETRIC_STRONG or DEVICE_CREDENTIAL` (D74, TECH 6.2). Prompt mora da
 * se pokrene na glavnoj niti i iz `FragmentActivity`-ja; svaki neuspeh (otkazano, zaključan senzor, istek)
 * je [AuthOutcome.Failed], jer nijedan nije kvar ključa. U logu je samo kod greške, nikad poruka.
 */
class BiometricAuthenticator(
    private val activity: FragmentActivity,
    private val texts: PromptTexts,
) : CipherAuthenticator {
    override suspend fun authenticate(cipher: Cipher): AuthOutcome =
        withContext(Dispatchers.Main.immediate) {
            if (!activity.lifecycle.currentState.isAtLeast(
                    Lifecycle.State.RESUMED,
                )
            ) {
                return@withContext AuthOutcome.Failed
            }
            suspendCancellableCoroutine<AuthOutcome> { continuation ->
                val callback =
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            val confirmed = result.cryptoObject?.cipher
                            if (continuation.isActive) {
                                continuation.resume(
                                    if (confirmed != null) AuthOutcome.Success(confirmed) else AuthOutcome.Failed,
                                )
                            }
                        }

                        override fun onAuthenticationError(
                            errorCode: Int,
                            errString: CharSequence,
                        ) {
                            Logx.w(TAG, "biometric_error_$errorCode")
                            if (continuation.isActive) continuation.resume(AuthOutcome.Failed)
                        }
                    }
                val prompt =
                    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback)
                val info =
                    BiometricPrompt.PromptInfo
                        .Builder()
                        .setTitle(texts.title)
                        .apply { texts.subtitle?.let(::setSubtitle) }
                        .setAllowedAuthenticators(BIOMETRIC_STRONG or DEVICE_CREDENTIAL)
                        .setConfirmationRequired(false)
                        .build()
                continuation.invokeOnCancellation { prompt.cancelAuthentication() }
                try {
                    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
                } catch (e: IllegalStateException) {
                    // Npr. fragment manager posle onSaveInstanceState: nije kvar ključa, korisnik pokušava ponovo.
                    Logx.w(TAG, "biometric_start_failed", e)
                    if (continuation.isActive) continuation.resume(AuthOutcome.Failed)
                }
            }
        }

    private companion object {
        const val TAG = "Lock"
    }
}
