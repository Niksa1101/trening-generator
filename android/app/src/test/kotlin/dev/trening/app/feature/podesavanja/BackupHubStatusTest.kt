package dev.trening.app.feature.podesavanja

import dev.trening.app.feature.backup.BackupSnapshot
import dev.trening.data.prefs.BackupMode
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.prefs.LastBackupAttempt
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Reč uz red "Backup" na hubu (D241): isti uslovi kao u `BackupPolicy`, najhitniji razlog prvi. */
class BackupHubStatusTest {
    private val now = Instant.parse("2026-12-08T10:00:00Z")

    private fun daysAgo(days: Long): Long = now.minus(Duration.ofDays(days)).toEpochMilli()

    private val ready = BackupSnapshot(folderUri = "content://folder", hasPassword = true, trackingSinceMs = 0)

    private fun state(snapshot: BackupSnapshot): BackupHubState = backupHubStatus(snapshot, now, ZoneOffset.UTC).state

    @Test
    fun svakoStanjeImaSvojuRec() {
        assertEquals(BackupHubState.OK, state(ready.copy(lastSuccessAtMs = daysAgo(2))))
        assertEquals(BackupHubState.LATE, state(ready.copy(lastSuccessAtMs = daysAgo(20))))
        assertEquals(BackupHubState.NEVER, state(ready))
        assertEquals(BackupHubState.NOT_SET_UP, state(BackupSnapshot(trackingSinceMs = 0)))
        assertEquals(
            BackupHubState.DUE,
            state(ready.copy(mode = BackupMode.FILE_BY_FILE, lastSuccessAtMs = daysAgo(8))),
        )
        val failed = LastBackupAttempt(atEpochMs = daysAgo(1), outcome = BackupOutcome.FAILURE, reason = null)
        assertEquals(BackupHubState.FAILED, state(ready.copy(lastSuccessAtMs = daysAgo(2), lastAttempt = failed)))
    }

    @Test
    fun datumPoslednjegUspehaJeUZoniUredjaja() {
        val status = backupHubStatus(ready.copy(lastSuccessAtMs = daysAgo(6)), now, ZoneOffset.UTC)
        assertEquals(LocalDate.of(2026, 12, 2), status.lastSuccess)
    }
}
