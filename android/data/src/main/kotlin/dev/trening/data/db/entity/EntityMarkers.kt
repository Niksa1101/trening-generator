package dev.trening.data.db.entity

import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.MacrocycleStatus

// T031 (DB 1.6): marker kolone su izvedene iz statusa; ista pravila stoje u triggerima `chk_*_marker`.

/** Vrednosti marker kolona (`1` ili `NULL`) za entitete DB 3.2-3.4. */
object EntityMarkers {
    const val ONE = 1

    /** `macrocycle.active_marker`: 1 za `draft`/`active`/`review`. */
    fun activeMacrocycle(status: MacrocycleStatus): Int? =
        when (status) {
            MacrocycleStatus.DRAFT, MacrocycleStatus.ACTIVE, MacrocycleStatus.REVIEW -> ONE
            MacrocycleStatus.COMPLETED, MacrocycleStatus.ARCHIVED -> null
        }

    /** `cycle.active_marker`: 1 za sve osim `proposed`, `completed`, `aborted`, `discarded`. */
    fun activeCycle(status: CycleStatus): Int? =
        when (status) {
            CycleStatus.PROPOSED, CycleStatus.COMPLETED, CycleStatus.ABORTED, CycleStatus.DISCARDED -> null
            else -> ONE
        }

    /** `cycle.plan_marker`: NULL ⇔ `discarded`. */
    fun planCycle(status: CycleStatus): Int? = if (status == CycleStatus.DISCARDED) null else ONE

    /** `open_marker` predloga (revizija makrociklusa, training max): 1 ⇔ `proposed`. */
    fun openProposal(status: DecisionStatus): Int? = if (status == DecisionStatus.PROPOSED) ONE else null
}
