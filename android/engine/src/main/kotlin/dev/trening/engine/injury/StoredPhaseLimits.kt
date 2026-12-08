package dev.trening.engine.injury

import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase

/**
 * Sačuvana doza već sadrži faktore svoje faze (`elbow`, `dips` dana), pa validator dobija samo razliku do važeće
 * faze (D161, D232). Zabrane, procentualni plafoni, dani vuče i EMOM interval ostaju. Dan bez faze dobija pune
 * faktore.
 */
fun SafetyConstraints.relativeToStoredPhases(
    elbow: ElbowPhase?,
    dips: DipsPhase?,
): SafetyConstraints {
    val previousL = elbow?.let(::elbowParams)
    val previousRestL = previousL?.restFactor ?: 1.0
    val previousRestP = dips?.let { dipsParams(it).restFactor } ?: 1.0
    // `restFactor` je jedan za L i P, pa rast jedne faze ne sme da nestane iza vec uracunate druge.
    val restRatios =
        listOfNotNull(
            phaseCaps.restFactor?.div(maxOf(previousRestL, previousRestP)),
            elbowPhase?.let { elbowParams(it).restFactor / previousRestL },
            dipsPhase?.let { dipsParams(it).restFactor / previousRestP },
        )
    return copy(
        phaseCaps =
            phaseCaps.copy(
                pullVolumeFactor = remaining(phaseCaps.pullVolumeFactor, previousL?.volume?.vuca),
                pushVolumeFactor = remaining(phaseCaps.pushVolumeFactor, previousL?.volume?.potisak),
                restFactor = restRatios.maxOrNull()?.takeIf { phaseCaps.restFactor != null && it > 1.0 },
            ),
    )
}

private fun remaining(
    factor: Double?,
    stored: Double?,
): Double? = factor?.div(stored ?: 1.0)?.takeIf { it < 1.0 }
