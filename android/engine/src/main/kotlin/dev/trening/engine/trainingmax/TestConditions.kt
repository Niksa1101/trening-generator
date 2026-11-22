package dev.trening.engine.trainingmax

import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import java.util.Locale

// Uslovi testa i izvedene vrednosti zapisa (PRD F19.1, F19.2; DB 3.4 `conditions_hash`, `estimated_max`,
// `comparability`). Cista logika: bez sata i I/O-a; UI i data sloj samo upisuju ono sto vrati ovaj fajl.

/** Verzija protokola testa koja se upisuje u `test_observation.protocol_version` (DB: >= 1). */
const val TEST_PROTOCOL_VERSION: Int = 1

/** Najveci broj znakova oznake gume koji se cuva (`band_label` je kratak tekst, npr. "crvena"). */
const val BAND_LABEL_MAX_LENGTH: Int = 40

private const val NONE = "-"

/** Oznaka gume kao tekst bez razmaka na krajevima; prazno je `null`, duze od [BAND_LABEL_MAX_LENGTH] se skracuje. */
fun normalizeBandLabel(raw: String?): String? =
    raw
        ?.trim()
        ?.take(BAND_LABEL_MAX_LENGTH)
        ?.trim()
        ?.takeIf { it.isNotEmpty() }

/**
 * Kanonski kljuc uslova testa (F19.1): protokol + verzija + vezba + pauza + tempo + guma + visina oslonca + metod.
 * Dva zapisa su uporediva samo kad je kljuc isti; guma se poredi bez obzira na velika slova i razmake.
 */
fun testConditionsKey(
    code: TestCode,
    protocol: TestProtocol,
    exercise: ExerciseCode,
    paused: Boolean = false,
    tempo: String? = null,
    bandLabel: String? = null,
    supportHeightCm: Int? = null,
): String =
    listOf(
        "v$TEST_PROTOCOL_VERSION",
        code.code,
        protocol.code,
        exercise.code,
        if (paused) "paused" else "continuous",
        tempo?.trim()?.takeIf { it.isNotEmpty() } ?: NONE,
        normalizeBandLabel(bandLabel)?.lowercase(Locale.ROOT) ?: NONE,
        supportHeightCm?.toString() ?: NONE,
    ).joinToString("|")

/**
 * `estimated_max = observed_reps + reported_rir` (F19.2): procena, nikad PR. `null` kad nema RIR-a; beep test
 * je nivo, pa za njega nema procene (zove se samo sa ponavljanjima).
 */
fun estimatedMax(
    observedReps: Int,
    reportedRir: Int?,
): Int? = reportedRir?.let { observedReps + it }

/**
 * Uporedivost novog zapisa sa prethodnim istog testa (F19.1): bez prethodnog je nova referenca, drugi protokol je
 * nova referenca, isti kljuc je uporediv, razlicit kljuc nije, a nepoznat kljuc ostaje nepoznat.
 */
fun testComparability(
    previousProtocol: TestProtocol?,
    previousKey: String?,
    protocol: TestProtocol,
    key: String?,
): TestComparability =
    when {
        previousProtocol == null -> TestComparability.NEW_REFERENCE
        previousProtocol != protocol -> TestComparability.NEW_REFERENCE
        previousKey == null || key == null -> TestComparability.UNKNOWN
        previousKey == key -> TestComparability.COMPARABLE
        else -> TestComparability.NOT_COMPARABLE
    }
