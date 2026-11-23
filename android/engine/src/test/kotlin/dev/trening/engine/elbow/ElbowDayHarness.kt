package dev.trening.engine.elbow

import dev.trening.engine.legacy.generateCycle
import dev.trening.engine.model.CycleInput
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.WeekKind

/**
 * Dani trening, lakat deload i deload nedelja punog `generateCycle` (T068); test/retest nedelje su izostavljene.
 * Ranije test-only skelet (T058); sada samo tanak omotac, da se provere lakat politike citaju kao pre.
 */
internal object ElbowDayHarness {
    private val trainingKinds = setOf(WeekKind.TRENING, WeekKind.LAKAT_DELOAD, WeekKind.DELOAD)

    fun trainingDays(
        input: CycleInput,
        policyFactory: ElbowPolicyFactory = ::elbowPolicyFactory,
    ): List<GeneratedDay> = generateCycle(input, policyFactory).days.filter { it.weekKind in trainingKinds }
}
