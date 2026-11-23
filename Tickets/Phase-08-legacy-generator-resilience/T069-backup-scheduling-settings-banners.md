# T069 — Backup scheduling, settings UI, Danas banners & retention

**Phase:** 08 — Legacy generator & resilience
**Status:** in-progress
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T053, T060, T092
**Covers:** PRD F11 (Backup), F12.3–F12.6, §9; TECH §7.3–7.5, §8.5; DB §7.1; D75, D87; AT34

## What to build
**Backup settings screen**, filling T056's placeholder:
- folder picker (`ACTION_OPEN_DOCUMENT_TREE` with a persistable permission), plus a file-by-file fallback mode;
- backup password set and change: entered twice, with the warning that it **can't be recovered** and a password-manager tip (T053 store and escrow);
- automatic weekly backup on/off;
- "Napravi backup sada";
- last success and last attempt, always visible;
- an entry to "Vrati iz backupa" (T061).

**`BackupScheduler`:**
- `PeriodicWorkRequest` of 7 days (flex 1 day), unique name `backup-weekly`, `KEEP`, requiring battery and storage not low, no network constraint;
- the worker exports only if the session is open; otherwise it sets `backupDue` and finishes successfully;
- `onUnlocked()` starts an expedited one-time export when `backupDue` is set or the last success is ≥ 7 days old;
- a `WorkerFactory` with session access.

**File-by-file mode:** when a backup is due, Danas shows a card and a notification "Sačuvaj nedeljni backup". One tap opens `ACTION_CREATE_DOCUMENT` with the suggested dated name and the last location as the initial URI.

**Warnings:**
- a failure gives a Danas banner with the reason and a fix button, plus a `reminders` notification;
- no successful backup for more than 14 days, or none set up since onboarding, gives a warning banner and a notification until a new backup succeeds.

None of this changes the main action or blocks training. Notifications contain no health data.

**Retention job** (DB §7.1), weekly with the backup:
- rows of rejected, expired or obsolete plan revisions are deleted after 30 days; the header with `inputs_json` stays (`pruned_at`);
- `VACUUM` runs when charging.

## Context for the agent
- Which mode Google Drive supports on the real phone is checked by the user in T077; both modes must work.

## Acceptance criteria
- [ ] AT34: folder unavailable, or no backup for more than 14 days → Danas warning and notification; training still works.
- [ ] Worker with a closed session: sets `backupDue` and never opens the DB; unlock → export runs (WorkManager test helpers).
- [ ] The file-by-file card and notification open the create-document flow with the dated name.
- [ ] Password UI: entered twice, minimum 12, warning shown, never displayed again.
- [ ] Retention prunes only eligible rows after 30 days and keeps headers (test).
- [ ] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T069-backup-scheduling-settings-banners

_(filled in by the agent when done)_
