package dev.trening.data.backup

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Ime backup fajla `trening-backup-YYYYMMDD-HHmm.tgbak` (PRD F12.4, TECH 7.1). */
object BackupFileName {
    private const val PREFIX = "trening-backup-"
    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuuMMdd-HHmm", Locale.ROOT)

    /**
     * Ime u zoni [zone] za trenutak [now]. Ako već postoji u [existing] (poređenje bez obzira na velika
     * i mala slova, jer SAF provajderi nisu isti), dodaje se `-2`, `-3`… Nikad ne vraća postojeće ime.
     * Čitanje foldera je posao pozivaoca (T053).
     */
    fun generate(
        now: Instant,
        zone: ZoneId,
        existing: Set<String>,
    ): String {
        val taken = existing.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        val stem = PREFIX + formatter.format(now.atZone(zone))
        var candidate = stem + BackupFormat.FILE_EXTENSION
        var counter = 2
        while (candidate.lowercase(Locale.ROOT) in taken) {
            candidate = stem + "-" + counter + BackupFormat.FILE_EXTENSION
            counter++
        }
        return candidate
    }
}
