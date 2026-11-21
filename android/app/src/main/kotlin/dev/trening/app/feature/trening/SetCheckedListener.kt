package dev.trening.app.feature.trening

/**
 * Serija je cekirana ili je njen rezultat izmenjen (T054). Kuka za tajmer pauze (T062): prvo cekiranje
 * ([edit] = `false`) pokrece planiranu pauzu, a izmena vec cekirane serije ([edit] = `true`) ne sme
 * da resetuje ni da pokrene tajmer (PRD F22).
 */
data class SetChecked(
    val sessionId: Long,
    /** ID stavke u snapshot-u sesije (isti ID koristi `RecordSet.record`). */
    val snapshotItemId: Long,
    val setIndex: Int,
    /** Stvarni broj ponavljanja; `null` = cilj iz plana. */
    val actualReps: Int?,
    val edit: Boolean,
)

fun interface SetCheckedListener {
    fun onSetChecked(event: SetChecked)

    companion object {
        /** Podrazumevano: nista (do T062). */
        val None = SetCheckedListener {}
    }
}
