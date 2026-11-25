package dev.trening.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class AppPreferencesTest {
    private fun dataStore() = InMemoryPreferencesStore()

    private fun prefs() = AppPreferences(dataStore())

    @Test
    fun `podrazumevane vrednosti`() =
        runTest {
            val p = prefs()
            assertEquals(LockTimeout.FIVE_MINUTES, p.lockTimeout.first())
            assertEquals(5, p.lockTimeout.first().minutes)
            assertTrue(p.soundEnabled.first())
            assertTrue(p.vibrationEnabled.first())
            assertTrue(p.keepScreenOn.first())
            assertTrue(p.soundUsageAlarm.first())
            assertEquals(ReminderPlan(), p.reminderPlan.first())
            assertNull(p.backupFolderUri.first())
            assertEquals(BackupMode.FOLDER, p.backupMode.first())
            assertFalse(p.backupDue.first())
            assertNull(p.lastBackupSuccess.first())
            assertNull(p.lastBackupAttempt.first())
            assertNull(p.timerState.first())
        }

    @Test
    fun `lock timeout ima opcije iz D104`() =
        runTest {
            assertEquals(listOf(0, 1, 5, 15), LockTimeout.entries.map { it.minutes })
            val p = prefs()
            for (option in LockTimeout.entries) {
                p.setLockTimeout(option)
                assertEquals(option, p.lockTimeout.first())
            }
        }

    @Test
    fun `nepoznata sacuvana vrednost timeout-a vraca podrazumevanu`() =
        runTest {
            val store = dataStore()
            store.edit { it[PreferenceKeys.LOCK_TIMEOUT_MIN] = 30 }
            assertEquals(LockTimeout.DEFAULT, AppPreferences(store).lockTimeout.first())
        }

    @Test
    fun `zvuk vibracija i ekran`() =
        runTest {
            val p = prefs()
            p.setSoundEnabled(false)
            p.setVibrationEnabled(false)
            p.setKeepScreenOn(false)
            p.setSoundUsageAlarm(false)
            assertFalse(p.soundEnabled.first())
            assertFalse(p.vibrationEnabled.first())
            assertFalse(p.keepScreenOn.first())
            assertFalse(p.soundUsageAlarm.first())
            p.setSoundEnabled(true)
            assertTrue(p.soundEnabled.first())
        }

    @Test
    fun `plan podsetnika ide kroz JSON`() =
        runTest {
            val p = prefs()
            val plan =
                ReminderPlan(
                    generatedAtEpochMs = 1_700_000_000_000,
                    entries =
                        listOf(
                            ReminderEntry(ReminderKind.CHECK_IN, 1_700_000_100_000),
                            ReminderEntry(ReminderKind.MORNING_PAIN, 1_700_086_400_000),
                        ),
                )
            p.setReminderPlan(plan)
            assertEquals(plan, p.reminderPlan.first())
            p.setReminderPlan(ReminderPlan())
            assertEquals(ReminderPlan(), p.reminderPlan.first())
        }

    @Test
    fun `neispravan JSON plana vraca prazan plan`() =
        runTest {
            val store = dataStore()
            store.edit { it[PreferenceKeys.REMINDER_PLAN] = "{nije json" }
            assertEquals(ReminderPlan(), AppPreferences(store).reminderPlan.first())
        }

    @Test
    fun `folder URI i rezim backupa`() =
        runTest {
            val p = prefs()
            p.setBackupFolderUri("content://tree/backup")
            p.setBackupMode(BackupMode.FILE_BY_FILE)
            assertEquals("content://tree/backup", p.backupFolderUri.first())
            assertEquals(BackupMode.FILE_BY_FILE, p.backupMode.first())
            p.setBackupFolderUri(null)
            assertNull(p.backupFolderUri.first())
        }

    @Test
    fun `backupDue se postavlja i skida`() =
        runTest {
            val p = prefs()
            p.setBackupDue(true)
            assertTrue(p.backupDue.first())
            p.setBackupDue(false)
            assertFalse(p.backupDue.first())
        }

    @Test
    fun `uspeh backupa belezi uspeh pokusaj i skida backupDue`() =
        runTest {
            val p = prefs()
            p.setBackupDue(true)
            p.recordBackupFailure(1_000, "folder nedostupan")
            p.recordBackupSuccess(2_000, "trening-backup-20261115-1020.tgbak")

            assertEquals(LastBackupSuccess(2_000, "trening-backup-20261115-1020.tgbak"), p.lastBackupSuccess.first())
            assertEquals(
                LastBackupAttempt(2_000, BackupOutcome.SUCCESS, "trening-backup-20261115-1020.tgbak", null),
                p.lastBackupAttempt.first(),
            )
            assertFalse(p.backupDue.first())
        }

    @Test
    fun `neuspeh backupa cuva poslednji uspeh`() =
        runTest {
            val p = prefs()
            p.recordBackupSuccess(2_000, "a.tgbak")
            p.setBackupDue(true)
            p.recordBackupFailure(3_000, "dozvola opozvana", fileName = "b.tgbak")

            assertEquals(LastBackupSuccess(2_000, "a.tgbak"), p.lastBackupSuccess.first())
            assertEquals(
                LastBackupAttempt(3_000, BackupOutcome.FAILURE, "b.tgbak", "dozvola opozvana"),
                p.lastBackupAttempt.first(),
            )
            assertTrue(p.backupDue.first())
        }

    @Test
    fun `stanje tajmera se cuva i brise`() =
        runTest {
            val p = prefs()
            val state =
                TimerState(
                    kind = "rest",
                    label = "Pauza",
                    eventId = "evt-1",
                    startWallMs = 1_700_000_000_000,
                    startElapsedMs = 5_000,
                    durationMs = 90_000,
                    pausedMs = 2_000,
                    pausedSinceElapsedMs = 40_000,
                    intervalMs = 60_000,
                    rounds = 10,
                )
            p.setTimerState(state)
            assertEquals(state, p.timerState.first())
            p.setTimerState(null)
            assertNull(p.timerState.first())
        }

    @Test
    fun `clearAll vraca sve na podrazumevano`() =
        runTest {
            val store = dataStore()
            val p = AppPreferences(store)
            p.setLockTimeout(LockTimeout.IMMEDIATELY)
            p.setBackupFolderUri("content://x")
            p.recordBackupSuccess(1, "f.tgbak")
            p.clearAll()
            assertTrue(
                store.data
                    .first()
                    .asMap()
                    .isEmpty(),
            )
            assertEquals(LockTimeout.DEFAULT, p.lockTimeout.first())
        }

    @Test
    fun `svaki kljuc iz PreferenceKeys ima cuvanje i citanje`() =
        runTest {
            val store = dataStore()
            val p = AppPreferences(store)
            // Upis kroz tipizovane metode pokriva sve kljuceve; ovde proveravamo da nijedan ne ostane nepokriven.
            p.setLockTimeout(LockTimeout.ONE_MINUTE)
            p.setSoundEnabled(false)
            p.setVibrationEnabled(false)
            p.setKeepScreenOn(false)
            p.setSoundUsageAlarm(false)
            p.setShowFormulas(false)
            p.setReminderPlan(ReminderPlan(entries = listOf(ReminderEntry(ReminderKind.BACKUP_OVERDUE, 1))))
            p.updateReminderSettings { it.copy(backupEnabled = false) }
            p.setBackupFolderUri("content://tree/x")
            p.setBackupMode(BackupMode.FILE_BY_FILE)
            p.setBackupDue(true)
            p.setBackupAutoEnabled(false)
            p.setBackupLastLocationUri("content://doc/last")
            p.markBackupTrackingStart(9)
            p.setRetentionLastRunAt(10)
            p.setVacuumPending(true)
            p.recordBackupFailure(5, "razlog", "ime.tgbak")
            p.recordBackupSuccess(6, "ime.tgbak")
            p.recordBackupFailure(7, "razlog", "ime.tgbak")
            p.setTimerState(TimerState("emom", "EMOM", "e", 1, 2, 3))

            val written: Set<Preferences.Key<*>> =
                store.data
                    .first()
                    .asMap()
                    .keys
            val missing = PreferenceKeys.ALL.filterNot { it in written }
            assertTrue(missing.isEmpty(), "Kljucevi bez upisa: $missing")
            assertEquals(PreferenceKeys.ALL.size, PreferenceKeys.ALL.toSet().size)
            assertTrue(PreferenceKeys.BACKED_UP.all { it in PreferenceKeys.ALL })
            assertFalse(PreferenceKeys.BACKUP_FOLDER_URI in PreferenceKeys.BACKED_UP)
            assertFalse(PreferenceKeys.TIMER_STATE in PreferenceKeys.BACKED_UP)
        }

    @Test
    fun `podrazumevane vrednosti backup rasporeda - automatika ukljucena, nista nije zakazano`() =
        runTest {
            val p = AppPreferences(dataStore())
            assertTrue(p.backupAutoEnabled.first())
            assertNull(p.backupLastLocationUri.first())
            assertNull(p.backupTrackingSince.first())
            assertNull(p.retentionLastRunAt.first())
            assertFalse(p.vacuumPending.first())
        }

    @Test
    fun `pocetak pracenja backupa se upisuje samo prvi put`() =
        runTest {
            val p = AppPreferences(dataStore())
            p.markBackupTrackingStart(100)
            p.markBackupTrackingStart(500)
            assertEquals(100L, p.backupTrackingSince.first())
        }

    /** `DataStore` čiji tok čitanja odmah baca zadati izuzetak. */
    private fun failingStore(error: Throwable) =
        object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw error }

            override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences =
                throw error
        }

    @Test
    fun `IOException pri citanju vraca podrazumevane vrednosti`() =
        runTest {
            val p = AppPreferences(failingStore(IOException("oštećen fajl")))
            assertEquals(LockTimeout.DEFAULT, p.lockTimeout.first())
            assertTrue(p.soundEnabled.first())
            assertTrue(p.vibrationEnabled.first())
            assertTrue(p.keepScreenOn.first())
            assertEquals(ReminderPlan(), p.reminderPlan.first())
            assertNull(p.backupFolderUri.first())
            assertEquals(BackupMode.FOLDER, p.backupMode.first())
            assertFalse(p.backupDue.first())
            assertNull(p.lastBackupSuccess.first())
            assertNull(p.lastBackupAttempt.first())
            assertNull(p.timerState.first())
        }

    @Test
    fun `drugi izuzetak pri citanju se propagira`() =
        runTest {
            val p = AppPreferences(failingStore(IllegalStateException("bug")))
            val error = runCatching { p.soundEnabled.first() }.exceptionOrNull()
            assertTrue(error is IllegalStateException)
        }

    @Test
    fun `brisanje foldera uklanja kljuc`() =
        runTest {
            val store = dataStore()
            val p = AppPreferences(store)
            p.setBackupFolderUri("content://tree/x")
            assertEquals("content://tree/x", p.backupFolderUri.first())
            p.setBackupFolderUri(null)
            assertNull(p.backupFolderUri.first())
            assertFalse(
                PreferenceKeys.BACKUP_FOLDER_URI in
                    store.data
                        .first()
                        .asMap()
                        .keys,
            )
        }

    @Test
    fun `backup skup ima samo kljuceve iz BACKED_UP i podrazumevane vrednosti`() =
        runTest {
            val p = prefs()
            val snapshot = p.backedUpSnapshot()
            assertEquals(
                PreferenceKeys.BACKED_UP.map { it.name }.toSet(),
                snapshot.keys,
            )
            assertEquals(JsonPrimitive(5), snapshot.getValue("lock_timeout_min"))
            assertEquals(JsonPrimitive(true), snapshot.getValue("sound_enabled"))
            p.setSoundEnabled(false)
            p.setLockTimeout(LockTimeout.FIFTEEN_MINUTES)
            p.setBackupFolderUri("content://nesto/tree/x")
            val changed = p.backedUpSnapshot()
            assertEquals(JsonPrimitive(false), changed.getValue("sound_enabled"))
            assertEquals(JsonPrimitive(15), changed.getValue("lock_timeout_min"))
            // Uređajska stanja (SAF URI) ne idu u backup (D99).
            assertFalse(changed.keys.any { "folder" in it || "backup" in it })
            val plan = (changed.getValue("reminder_plan_json") as JsonPrimitive).content
            assertTrue(plan.startsWith("{"))
        }
}
