package dev.trening.engine.readiness

import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.PainLocation

// Tolerancija jednog završenog treninga iz unosa posle treninga (PRD F16.1, F16.3; T076). Čisto: samo činjenice
// koje je korisnik uneo, bez prosečnog skora koji bi sakrio signal. Nedostatak podataka nije dokaz oporavka, ali
// ni dokaz problema: trening bez ijedne činjenice se ne računa kao loše podnet, a ne važi ni kao potvrđeno tolerisan.

/** Pragovi lošeg podnošenja (D208). Namerno u kodu: nisu deo `RuleConfig`-a koji korisnik može da menja. */
object PostWorkoutThresholds {
    /** Session RPE (1-10) od kog je trening loše podnet. */
    const val POOR_RPE = 9

    /** Bol posle treninga (0-10) od kog je trening loše podnet (Sistem 13.4: 4-5 je oprez). */
    const val POOR_PAIN = 4

    /** Porast bola u odnosu na check-in pre treninga koji sam po sebi znači loše podnošenje. */
    const val POOR_PAIN_RISE = 2

    /** Koliko je RIR poslednje relevantne serije ispod ciljnog da bi trening bio loše podnet. */
    const val POOR_RIR_DEFICIT = 2
}

/** Regija i lokacija bola, zajedničke za obe strane. */
data class PainKey(
    val region: BodyRegion,
    val location: PainLocation,
)

/** Najveći porast za koji postoje oba unosa; svaki unos je maksimum preko strana. */
fun largestPainRise(
    before: Map<PainKey, Int>,
    after: Map<PainKey, Int>,
): Int? =
    after
        .asSequence()
        .mapNotNull { (key, score) -> before[key]?.let { score - it } }
        .maxOrNull()

/** Činjenice jednog treninga; `null` = podatak nije dostupan. */
data class PostWorkoutFacts(
    val sessionRpe: Int? = null,
    /** Najjači bol posle treninga (0-10). */
    val painAfter: Int? = null,
    /** Najveća promena bola između unosa za istu regiju i lokaciju. */
    val painRise: Int? = null,
    /** EMOM intervali nisu završeni bez gubitka tehnike. */
    val techniqueLost: Boolean = false,
    /** Za koliko je RIR poslednje relevantne serije ispod ciljnog (najgora vežba), `null` = nema cilja ili unosa. */
    val rirDeficit: Int? = null,
    /** Serije preskočene zbog umora ili bola. */
    val skippedForBody: Boolean = false,
) {
    /** Postoji bar jedan unos po kom se može suditi (session RPE je glavno polje). */
    val hasEvidence: Boolean
        get() =
            sessionRpe != null || painAfter != null || painRise != null || techniqueLost || rirDeficit != null ||
                skippedForBody

    /** Potvrđeno tolerisan trening: ima unos i nijedan signal nije loš. Bez unosa nije dokaz oporavka (F16.3). */
    val confirmedTolerated: Boolean get() = sessionRpe != null && toleratedWell

    /** Trening nije loše podnet (nema nijednog lošeg signala). */
    val toleratedWell: Boolean
        get() {
            val rpe = sessionRpe
            val after = painAfter
            val rise = painRise
            val deficit = rirDeficit
            return !(
                (rpe != null && rpe >= PostWorkoutThresholds.POOR_RPE) ||
                    (after != null && after >= PostWorkoutThresholds.POOR_PAIN) ||
                    (rise != null && rise >= PostWorkoutThresholds.POOR_PAIN_RISE) ||
                    techniqueLost ||
                    (deficit != null && deficit >= PostWorkoutThresholds.POOR_RIR_DEFICIT) ||
                    skippedForBody
            )
        }

    /** Ostvareni RIR je lošiji od ciljnog (za pad performansi uz lošiji RIR, F16.3). */
    val worseRir: Boolean get() = (rirDeficit ?: 0) > 0
}
