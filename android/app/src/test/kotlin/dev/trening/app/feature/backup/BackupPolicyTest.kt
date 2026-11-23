package dev.trening.app.feature.backup

import dev.trening.app.format.BackupText
import dev.trening.data.backup.BackupFailureReason
import dev.trening.data.prefs.BackupMode
import dev.trening.data.prefs.BackupOutcome
import dev.trening.data.prefs.LastBackupAttempt
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant

/** Pravila TECH 7.4–7.5 i PRD F12.5 (AT34) kao čiste funkcije. */
class BackupPolicyTest {
    private val now = Instant.parse("2026-11-23T08:00:00Z")

    private fun daysAgo(days: Long): Long = now.minus(Duration.ofDays(days)).toEpochMilli()

    private fun snapshot(
        mode: BackupMode = BackupMode.FOLDER,
        folder: String? = "content://tree/x",
        password: Boolean = true,
        lastSuccessDaysAgo: Long? = null,
        tracking: Boolean = true,
        due: Boolean = false,
        auto: Boolean = true,
        attempt: LastBackupAttempt? = null,
    ) = BackupSnapshot(
        mode = mode,
        folderUri = folder,
        autoEnabled = auto,
        due = due,
        lastSuccessAtMs = lastSuccessDaysAgo?.let(::daysAgo),
        lastAttempt = attempt,
        hasPassword = password,
        trackingSinceMs = if (tracking) daysAgo(30) else null,
    )

    @Test
    fun `podeseno je kad postoji lozinka i folder, a u modu fajl po fajl i bez foldera`() {
        assertTrue(BackupPolicy.configured(snapshot()))
        assertFalse(BackupPolicy.configured(snapshot(password = false)))
        assertFalse(BackupPolicy.configured(snapshot(folder = null)))
        assertTrue(BackupPolicy.configured(snapshot(mode = BackupMode.FILE_BY_FILE, folder = null)))
    }

    @Test
    fun `izvoz dospeva posle sedam dana, kad je backupDue ili kad backupa nikad nije bilo`() {
        assertFalse(BackupPolicy.exportDue(snapshot(lastSuccessDaysAgo = 6), now))
        assertTrue(BackupPolicy.exportDue(snapshot(lastSuccessDaysAgo = 7), now))
        assertTrue(BackupPolicy.exportDue(snapshot(lastSuccessDaysAgo = 1, due = true), now))
        assertTrue(BackupPolicy.exportDue(snapshot(lastSuccessDaysAgo = null), now))
    }

    @Test
    fun `izvoz ne dospeva bez podesavanja ili kad je automatika iskljucena`() {
        assertFalse(BackupPolicy.exportDue(snapshot(password = false, lastSuccessDaysAgo = 30), now))
        assertFalse(BackupPolicy.exportDue(snapshot(auto = false, lastSuccessDaysAgo = 30), now))
    }

    @Test
    fun `upozorenje posle 14 dana bez backupa i kad backup nikad nije pravljen posle onboardinga`() {
        assertFalse(BackupPolicy.overdue(snapshot(lastSuccessDaysAgo = 14), now))
        assertTrue(BackupPolicy.overdue(snapshot(lastSuccessDaysAgo = 15), now))
        assertTrue(BackupPolicy.overdue(snapshot(lastSuccessDaysAgo = null, tracking = true), now))
        // Pre kraja onboarding-a nema upozorenja.
        assertFalse(BackupPolicy.overdue(snapshot(lastSuccessDaysAgo = null, tracking = false), now))
    }

    @Test
    fun `kartica fajl po fajl samo u tom modu, kad je dospeo i podeseno`() {
        val file = snapshot(mode = BackupMode.FILE_BY_FILE, folder = null)
        assertTrue(BackupPolicy.fileDue(file.copy(due = true), now))
        assertTrue(BackupPolicy.fileDue(file.copy(lastSuccessAtMs = daysAgo(8)), now))
        assertFalse(BackupPolicy.fileDue(file.copy(lastSuccessAtMs = daysAgo(2)), now))
        assertFalse(BackupPolicy.fileDue(snapshot(due = true), now))
        assertFalse(BackupPolicy.fileDue(file.copy(due = true, hasPassword = false), now))
        assertFalse(BackupPolicy.fileDue(file.copy(due = true, autoEnabled = false), now))
        assertFalse(BackupPolicy.fileDue(file.copy(due = true, trackingSinceMs = null), now))
    }

    @Test
    fun `razlog neuspeha vazi samo dok posle njega nema uspeha`() {
        val failed = LastBackupAttempt(daysAgo(1), BackupOutcome.FAILURE, reason = "folder_unavailable")
        assertEquals("folder_unavailable", BackupPolicy.failureReason(snapshot(attempt = failed))?.reason)
        assertNull(BackupPolicy.failureReason(snapshot(lastSuccessDaysAgo = 0, attempt = failed)))
        assertNull(
            BackupPolicy.failureReason(
                snapshot(attempt = LastBackupAttempt(daysAgo(1), BackupOutcome.SUCCESS, "a.tgbak")),
            ),
        )
        assertNull(BackupPolicy.failureReason(snapshot()))
    }

    @Test
    fun `svaki razlog neuspeha ima poruku i tekst popravke, a nepoznat kod daje opsti tekst`() {
        for (reason in BackupFailureReason.entries) {
            assertTrue(BackupText.failureMessage(reason.code).isNotBlank(), reason.code)
            assertTrue(BackupText.failureFix(reason.code).isNotBlank(), reason.code)
        }
        assertEquals(
            BackupText.failureMessage(BackupFailureReason.UNKNOWN.code),
            BackupText.failureMessage("nepoznato"),
        )
        assertEquals(BackupText.failureMessage(null), BackupText.failureMessage(""))
        assertNotEquals(
            BackupText.failureMessage(BackupFailureReason.NO_SPACE.code),
            BackupText.failureMessage(BackupFailureReason.FOLDER_UNAVAILABLE.code),
        )
        assertEquals("Izaberi folder", BackupText.failureFix(BackupFailureReason.PERMISSION_REVOKED.code))
    }

    @Test
    fun `tekst upozorenja razlikuje nikad od starog`() {
        assertEquals("Backup još nije napravljen.", BackupText.overdueMessage(neverMade = true))
        assertEquals("Nisi pravio backup duže od 14 dana.", BackupText.overdueMessage(neverMade = false))
    }
}
