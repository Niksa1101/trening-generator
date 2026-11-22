package dev.trening.data.revision

import dev.trening.engine.model.SessionStatus
import java.time.LocalDate

/**
 * `effective_from` revizije plana (DB 5.4): najraniji važeći dan `>= today` koji je posle poslednjeg započetog,
 * završenog, delimičnog ili preskočenog dana `>= today` (pravilo D46, uopšteno). Započeto i čekirano se nikad ne
 * zamenjuje, pa trening koji je danas u toku pomera početak na prvi sledeći dan plana.
 *
 * Čista funkcija nad datumima: bez baze, sata i zone ([today] je ulaz).
 */
object RevisionDates {
    /** Statusi sesije posle kojih dan više ne sme da se zameni (DB 5.4, `STARTED` u `PlanConstraints`). */
    val STARTED: Set<SessionStatus> =
        setOf(SessionStatus.IN_PROGRESS, SessionStatus.COMPLETED, SessionStatus.PARTIAL, SessionStatus.SKIPPED)

    /**
     * [planDays] su datumi važećih dana plana, [startedDates] datumi sesija iz [STARTED]. `null` kad nema dana koji
     * bi mogao da se zameni.
     */
    fun effectiveFrom(
        today: LocalDate,
        planDays: Collection<LocalDate>,
        startedDates: Collection<LocalDate>,
    ): LocalDate? {
        val lastStarted = startedDates.filter { it >= today }.maxOrNull()
        return planDays
            .filter { it >= today && (lastStarted == null || it > lastStarted) }
            .minOrNull()
    }

    /**
     * Provera pri potvrdi (DB 5.4 korak 3): predlog se još sme potvrditi kad njegov početak nije u prošlosti i kad na
     * datumu `>= from` ništa nije započeto u međuvremenu.
     */
    fun stillValid(
        from: LocalDate,
        today: LocalDate,
        startedDates: Collection<LocalDate>,
    ): Boolean = from >= today && startedDates.none { it >= from }
}
