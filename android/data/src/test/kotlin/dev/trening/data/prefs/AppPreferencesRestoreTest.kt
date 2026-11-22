package dev.trening.data.prefs

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Restore primenjuje `preferences` iz backupa i briše SAF folder (T061, DB 7.2.6). */
class AppPreferencesRestoreTest {
    private fun prefs() = AppPreferences(InMemoryPreferencesStore())

    @Test
    fun `primenjuje poznate kljuceve iz backupa`() =
        runTest {
            val p = prefs()
            val plan = Json.encodeToString(ReminderPlan.serializer(), ReminderPlan())
            val restored: Map<String, JsonElement> =
                mapOf(
                    "lock_timeout_min" to JsonPrimitive(15),
                    "sound_enabled" to JsonPrimitive(false),
                    "vibration_enabled" to JsonPrimitive(false),
                    "keep_screen_on" to JsonPrimitive(false),
                    "sound_usage_alarm" to JsonPrimitive(false),
                    "reminder_plan_json" to JsonPrimitive(plan),
                )
            p.applyRestored(restored)
            assertEquals(LockTimeout.FIFTEEN_MINUTES, p.lockTimeout.first())
            assertFalse(p.soundEnabled.first())
            assertFalse(p.vibrationEnabled.first())
            assertFalse(p.keepScreenOn.first())
            assertFalse(p.soundUsageAlarm.first())
            assertEquals(ReminderPlan(), p.reminderPlan.first())
        }

    @Test
    fun `backedUpSnapshot pa applyRestored vraca ista podesavanja`() =
        runTest {
            val source = prefs()
            source.setLockTimeout(LockTimeout.IMMEDIATELY)
            source.setSoundEnabled(false)
            val snapshot = source.backedUpSnapshot()

            val target = prefs()
            target.applyRestored(snapshot)

            assertEquals(snapshot, target.backedUpSnapshot())
        }

    @Test
    fun `nepoznati kljucevi, pogresni tipovi i opsezi se preskacu`() =
        runTest {
            val p = prefs()
            p.setSoundEnabled(false)
            p.applyRestored(
                mapOf(
                    "lock_timeout_min" to JsonPrimitive(7),
                    "sound_enabled" to JsonPrimitive("ne"),
                    "reminder_plan_json" to JsonPrimitive("nije json"),
                    "backup_folder_uri" to JsonPrimitive("content://spolja"),
                    "timer_state_json" to JsonPrimitive("{}"),
                    "nepoznat" to JsonPrimitive(1),
                ),
            )
            assertEquals(LockTimeout.DEFAULT, p.lockTimeout.first())
            assertFalse(p.soundEnabled.first())
            assertEquals(ReminderPlan(), p.reminderPlan.first())
            assertNull(p.backupFolderUri.first())
            assertNull(p.timerState.first())
        }

    @Test
    fun `izabrani SAF folder se brise, a uredjajska stanja ostaju`() =
        runTest {
            val p = prefs()
            p.setBackupFolderUri("content://folder")
            p.recordBackupSuccess(5L, "trening-backup.tgbak")
            p.setBackupDue(true)

            p.applyRestored(emptyMap())

            assertNull(p.backupFolderUri.first())
            assertTrue(p.backupDue.first())
            assertEquals(LastBackupSuccess(5L, "trening-backup.tgbak"), p.lastBackupSuccess.first())
        }
}
