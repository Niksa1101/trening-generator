package dev.trening.app.log

import android.util.Log
import dev.trening.app.BuildConfig

/**
 * Jedini put za logovanje u app-u (TECH 6.6). Zdravstveni podaci (bol, simptomi, san, RIR,
 * beleške, rezultati testova) i lozinke se **nikad** ne prosleđuju, ni u poruci ni u izuzetku.
 *
 * - [v], [d], [i]: razvojne poruke; u release-u ih R8 uklanja zajedno sa argumentima
 *   (`-assumenosideeffects` u `proguard-rules.pro`).
 * - [w], [e]: kratak kod greške (`snake_case`, bez sadržaja). Izuzetak se u release-u loguje samo
 *   imenom klase, jer poruke (npr. SQL) mogu da nose vrednosti.
 */
object Logx {
    /** Da li se poruke izuzetaka i stack trace ispisuju; `false` u release-u. */
    @Volatile
    internal var includeDetails: Boolean = BuildConfig.DEBUG

    fun v(
        tag: String,
        message: String,
    ) {
        Log.v(tag, message)
    }

    fun d(
        tag: String,
        message: String,
    ) {
        Log.d(tag, message)
    }

    fun i(
        tag: String,
        message: String,
    ) {
        Log.i(tag, message)
    }

    fun w(
        tag: String,
        code: String,
        error: Throwable? = null,
    ) {
        Log.w(tag, describe(code, error))
    }

    fun e(
        tag: String,
        code: String,
        error: Throwable? = null,
    ) {
        Log.e(tag, describe(code, error))
    }

    private fun describe(
        code: String,
        error: Throwable?,
    ): String =
        when {
            error == null -> code
            includeDetails -> "$code: ${Log.getStackTraceString(error)}"
            else -> "$code (${error.javaClass.simpleName})"
        }
}
