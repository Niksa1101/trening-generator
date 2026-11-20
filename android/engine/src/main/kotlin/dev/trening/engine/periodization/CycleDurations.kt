package dev.trening.engine.periodization

/** Simulacija trajanja ciklusa u nedeljama (PRD 3.1, F14.2, F7.10). */
object CycleDurations {
    /**
     * Dodatne lakat deload nedelje: jedna posle svake `after` razvojne nedelje; deload na samom kraju razvoja
     * se spaja sa prelazom (F18.1), pa se ne racuna. `after <= 0` (lakat rezim iskljucen) daje 0.
     */
    fun elbowDeloadWeeks(
        developmentWeeks: Int,
        after: Int,
    ): Int = if (after <= 0 || developmentWeeks <= 0) 0 else (developmentWeeks - 1) / after

    /** Nedelje ciklusa bez test nedelje: razvoj + lakat deload + prelaz + retest (test nedelju daje prethodni retest). */
    fun cycleWeeks(
        developmentWeeks: Int,
        transitionWeeks: Int,
        elbowDeloadWeeks: Int,
    ): Int = developmentWeeks + elbowDeloadWeeks + transitionWeeks + 1

    /** Ukupno: jedna pocetna test nedelja + nedelje svih ciklusa (retest se deli sa narednim testom). */
    fun totalWeeks(cycleWeeks: List<Int>): Int = 1 + cycleWeeks.sum()

    /** Ukupno za razvojne nedelje po ciklusu i isti prelaz u svakom (PRD F14.2: 3 x 6 + 3 x 1 + 4 = 25). */
    fun totalWeeks(
        developmentWeeks: List<Int>,
        transitionWeeks: Int,
        elbowAfter: Int = 0,
    ): Int =
        totalWeeks(
            developmentWeeks.map { cycleWeeks(it, transitionWeeks, elbowDeloadWeeks(it, elbowAfter)) },
        )
}
