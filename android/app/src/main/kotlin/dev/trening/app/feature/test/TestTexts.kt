package dev.trening.app.feature.test

import dev.trening.engine.bases.MINIMUMS
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.templates.testInstructions

/**
 * Uputstva testova (PRD F2.1, F2.6). Maksimalni, 60 s i beep test koriste uputstvo iz engine-a (Sistem 2.1-2.3).
 * Submaksimalni test (lakat) i kalibracija imaju svoj tekst: nikad "tehnicki otkaz", test se prekida pre otkaza.
 */
internal object TestTexts {
    fun instructions(
        code: TestCode,
        protocol: TestProtocol,
        targetRir: Int?,
    ): String {
        val def = TEST_DEFS[code] ?: return code.code
        val exercise = getExercise(def.exercise).name
        val rir = targetRir ?: 2
        return when (protocol) {
            TestProtocol.SUBMAKS_RIR ->
                "$exercise: submaksimalni test, ne do otkaza. Radi jednu seriju" +
                    (if (def.paused) " (zastajanje je dozvoljeno)" else "") +
                    " i stani pre otkaza, kad ti u rezervi ostanu bar $rir ponavljanja. " +
                    "Prekini ranije ako se forma pogorša, ako osetiš bol ili ako nisi siguran. " +
                    "Upiši koliko si uradio i koliko ti je ponavljanja ostalo u rezervi. " +
                    "To nije izmeren maksimum: plan koristi konzervativnu bazu." +
                    minimumLine(code)

            TestProtocol.KALIBRACIJA ->
                "$exercise: kalibracija radne serije. Uradi seriju koju bi mogao da ponoviš, " +
                    "uz bar $rir ponavljanja u rezervi. Upiši broj ponavljanja i koliko ti je ostalo u rezervi."

            else -> testInstructions(code)
        }
    }

    private fun minimumLine(code: TestCode): String {
        val min = MINIMUMS[code] ?: return ""
        return " Ako uradiš manje od $min, ponovi test sa gumom i upiši oznaku gume."
    }
}
