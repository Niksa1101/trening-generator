# T084 — Reminders

**Phase:** 11 — Test week, training max, reminders, accessories
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T034, T069, T071, T080
**Covers:** PRD F11 (Podsetnici), F7.7, F12.5; TECH §8.5–8.7, §6.5, §6.6; D76, D88

## What to build
**`Podsetnici` settings**, filling T056's placeholder:
- check-in time, on training days only;
- morning pain time, after upper days in elbow mode;
- the backup reminder toggle.

Each can be switched off.

**Scheduling:**
- At every lock or session close (the T034 lock listener), compute the **reminder plan for the next 7 days**, kind and time only, into DataStore (the database is locked in the background).
- Schedule each with `AlarmManager.setWindow(RTC_WAKEUP, t, 10 min)`.
- `ReminderReceiver` posts generic-text notifications on `reminders` ("Vreme je za check-in"), never health data.
- Reschedule on `BOOT_COMPLETED`, `TIME_SET`, `TIMEZONE_CHANGED` and `MY_PACKAGE_REPLACED`. A time-zone change moves only reminders, never planned dates.
- With `POST_NOTIFICATIONS` denied, reminders appear only in the app (Danas).

Receivers are `exported="false"`; `PendingIntent`s are immutable and explicit.

## Acceptance criteria
- [x] Reminder-plan computation tests: training days only, morning pain only after upper days in elbow mode, the 7-day window.
- [x] The receiver posts no health data (test on the notification text).
- [x] Reschedule receivers work for boot, time and time zone (Robolectric).
- [x] The denied-permission path shows in-app reminders only.
- [x] Reminder notifications use `privateWithPublicVersion("Podsetnik")` (T091, D131), and a tap uses only an action from a whitelist, never route extras: the activity strips intent extras and data (D139).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-25, branch ticket/T084-reminders

- `:app` adds settings, the alarm scheduler and receivers, private notifications, and the Danas fallback. Notification intents open Danas through the existing activity and session gate. Backup reminders reuse the T069 weekly worker.
- `:data` reads the active calendar in one transaction and persists device settings and reminder entries in DataStore. The Room schema is unchanged. D219-reminders records the defaults, local-date rules, and the pre-close hook.
- Focused JVM, Robolectric and ktlint checks passed. The tests include `ReminderPlanningTest`, `ReminderCalendarTest`, `ReminderReceiverTest`, `SessionManagerTest`, `DanasScreenTest`, `MainActivityDeepLinkTest`, `BackupJobsTest`, `BackupNotifierTest`, and `AppPreferences*Test`. Robolectric verifies the receiver callbacks and manifest declarations separately. The integration checkout runs `preCommit`.
- Integrated preCommit passed on 2026-11-26 with the existing local changes. Five instrumentation checks passed on Pixel_9_Pro_XL.
