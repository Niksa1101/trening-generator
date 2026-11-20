package dev.trening.app.time

import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Lažni sat za testove `:app`-a (TECH 5.1): vreme i zona se zadaju i pomeraju ručno. */
class FakeAppClock(
    var instant: Instant = Instant.parse("2026-11-16T08:00:00Z"),
    var zoneId: ZoneId = AppClock.DEFAULT_ZONE,
) : AppClock {
    override fun now(): Instant = instant

    override fun zone(): ZoneId = zoneId

    fun advance(by: Duration) {
        instant += by
    }
}
