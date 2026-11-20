package dev.trening.app.time

import java.time.Clock
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Jedini izvor vremena u `:app` (TECH 5.1). Trenuci su UTC [Instant], kalendarski dan se računa
 * u [zone]. Engine dobija samo `LocalDate`, nikad sat.
 */
interface AppClock {
    fun now(): Instant

    /** Zona telefona; nevažeća zona ili goli UTC daju [AppClock.DEFAULT_ZONE] (PRD §7). */
    fun zone(): ZoneId

    fun today(): LocalDate = LocalDate.ofInstant(now(), zone())

    companion object {
        val DEFAULT_ZONE: ZoneId = ZoneId.of("Europe/Belgrade")

        /** Id-jevi koje telefon vraća kad zona nije podešena (UTC bez lokalnog pravila). */
        private val BARE_UTC_IDS =
            setOf(
                "Z",
                "UTC",
                "UCT",
                "GMT",
                "GMT0",
                "Zulu",
                "Universal",
                "Greenwich",
                "Etc/UTC",
                "Etc/UCT",
                "Etc/GMT",
                "Etc/GMT0",
                "Etc/GMT+0",
                "Etc/GMT-0",
                "Etc/Zulu",
                "Etc/Universal",
                "Etc/Greenwich",
            )

        /**
         * Razrešava zonu iz [systemZone]: izuzetak (nevažeći `TZ`) ili goli UTC daju [DEFAULT_ZONE].
         * Fiksni pomak (npr. `+02:00`) se prihvata, jer ga je korisnik izabrao.
         */
        fun resolveZone(systemZone: () -> ZoneId): ZoneId {
            val zone =
                try {
                    systemZone()
                } catch (_: DateTimeException) {
                    return DEFAULT_ZONE
                }
            val normalized = zone.normalized()
            val bareUtc = zone.id in BARE_UTC_IDS || normalized.id == "Z" && zone.id.startsWith("UTC")
            return if (bareUtc) DEFAULT_ZONE else zone
        }
    }
}

/**
 * Produkcijski sat: [clock] daje trenutak, zona se čita pri svakom pozivu (promena zone telefona
 * pomera samo podsetnike, TECH 5.1).
 */
class SystemAppClock(
    private val clock: Clock = Clock.systemUTC(),
    private val systemZone: () -> ZoneId = ZoneId::systemDefault,
) : AppClock {
    override fun now(): Instant = clock.instant()

    override fun zone(): ZoneId = AppClock.resolveZone(systemZone)
}
