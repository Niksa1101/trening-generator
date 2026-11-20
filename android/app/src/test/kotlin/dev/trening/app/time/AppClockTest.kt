package dev.trening.app.time

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.time.Clock
import java.time.DateTimeException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

class AppClockTest {
    private val belgrade = ZoneId.of("Europe/Belgrade")
    private val fixed = Clock.fixed(Instant.parse("2026-11-15T23:30:00Z"), ZoneOffset.UTC)

    @Test
    fun `sistemska zona se koristi kad je vazeca`() {
        val clock = SystemAppClock(fixed) { ZoneId.of("America/New_York") }
        assertEquals(ZoneId.of("America/New_York"), clock.zone())
        assertEquals(LocalDate.of(2026, 11, 15), clock.today())
    }

    @ParameterizedTest
    @ValueSource(strings = ["UTC", "Etc/UTC", "GMT", "Etc/GMT", "Z", "UCT", "Etc/Universal", "Zulu"])
    fun `goli UTC daje Europe Belgrade`(id: String) {
        val clock = SystemAppClock(fixed) { ZoneId.of(id) }
        assertEquals(belgrade, clock.zone())
    }

    @Test
    fun `nevazeca zona daje Europe Belgrade`() {
        val clock = SystemAppClock(fixed) { throw DateTimeException("Invalid ID for region-based ZoneId") }
        assertEquals(belgrade, clock.zone())
        // 23:30 UTC je vec 16. novembar u Beogradu
        assertEquals(LocalDate.of(2026, 11, 16), clock.today())
    }

    @Test
    fun `fiksni pomak koji je korisnik izabrao ostaje`() {
        val clock = SystemAppClock(fixed) { ZoneOffset.ofHours(2) }
        assertEquals(ZoneOffset.ofHours(2), clock.zone())
    }

    @Test
    fun `zona se cita pri svakom pozivu`() {
        var zone: ZoneId = ZoneId.of("Europe/Berlin")
        val clock = SystemAppClock(fixed) { zone }
        assertEquals(ZoneId.of("Europe/Berlin"), clock.zone())
        zone = ZoneId.of("Asia/Tokyo")
        assertEquals(ZoneId.of("Asia/Tokyo"), clock.zone())
    }

    @Test
    fun `now vraca trenutak iz sata`() {
        assertEquals(Instant.parse("2026-11-15T23:30:00Z"), SystemAppClock(fixed) { belgrade }.now())
    }

    @Test
    fun `lazni sat pomera vreme i dan u svojoj zoni`() {
        val fake = FakeAppClock(Instant.parse("2026-11-16T22:30:00Z"))
        assertEquals(belgrade, fake.zone())
        assertEquals(LocalDate.of(2026, 11, 16), fake.today())
        fake.advance(Duration.ofMinutes(30))
        // 23:00 UTC = ponoc u Beogradu (CET, UTC+1)
        assertEquals(LocalDate.of(2026, 11, 17), fake.today())
        fake.zoneId = ZoneOffset.UTC
        assertEquals(LocalDate.of(2026, 11, 16), fake.today())
    }

    @Test
    fun `prelazak na letnje racuna dan u lokalnoj zoni`() {
        // 2026-03-29 01:00 UTC je 03:00 CEST (sat je preskocen)
        val fake = FakeAppClock(Instant.parse("2026-03-28T22:59:00Z"))
        assertEquals(LocalDate.of(2026, 3, 28), fake.today())
        fake.advance(Duration.ofMinutes(1))
        assertEquals(LocalDate.of(2026, 3, 29), fake.today())
    }
}
