# T069 — Backup scheduling, settings UI, Danas banners & retention

**Phase:** 08 — Legacy generator & resilience
**Status:** done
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
- [x] AT34: folder unavailable, or no backup for more than 14 days → Danas warning and notification; training still works.
- [x] Worker with a closed session: sets `backupDue` and never opens the DB; unlock → export runs (WorkManager test helpers).
- [x] The file-by-file card and notification open the create-document flow with the dated name.
- [x] Password UI: entered twice, minimum 12, warning shown, never displayed again.
- [x] Retention prunes only eligible rows after 30 days and keeps headers (test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-23, branch ticket/T069-backup-scheduling-settings-banners

**Built.**
- `:app` `feature/backup/`: ekran `BackupScreen` + `BackupViewModel` (status uvek vidljiv, folder ili "fajl po fajl", lozinka dvaput, automatski nedeljni backup, "Napravi backup sada", ulaz u "Vrati iz backupa"); `BackupPasswordForm` + `BackupPasswordFormState` i `rememberBackupFolderPicker` / `rememberBackupDocumentPicker` (`OpenBackupFolder`, `CreateBackupDocument`, `FolderAccess`/`SafFolderAccess`, `BackupDocuments`) koje T075 koristi u koraku "backup"; `BackupStatus.kt` (`BackupSnapshot`, `BackupStatusReader`, `BackupPolicy` sa svim pravilima 7/14 dana); `BackupExportRunner` (jedan ulaz za izvoz: Mutex, opseg procesa, obaveštenja, pamćenje lokacije); `BackupJobs` + `BackupJobRunner`; `BackupMaintenance` (retencija i VACUUM); `BackupScheduler` (`backup-weekly`, `backup-unlock`, `onUnlocked`, `cancelAll`), `BackupWorker`, `BackupWorkerFactory`; `BackupUnlockHook`.
- `:app`: `notification/BackupNotifier` (+ `BackupAlerts`, `Charging`, `BackupSaveRequest`, `ACTION_SAVE_BACKUP`), `format/BackupText` (razlozi, popravke, upozorenje), `TreningApp` je `Configuration.Provider` (podrazumevani WorkManager initializer uklonjen iz manifesta), `AppContainer` slotovi `backupAlerts`, `backupStatus`, `backupRunner`, `backupMaintenance`, `backupJobs`, `backupScheduler`, `backupSaveRequests`, `backupWorkerFactory`, `SessionContainer.retentionJob`, `MainActivity` prima akciju obaveštenja.
- "Danas": baner `BACKUP_FAILED` sa razlogom i dugmetom popravke, `BACKUP_OVERDUE` ("nikad" ili "duže od 14 dana"), kartica "Sačuvaj nedeljni backup" za režim "fajl po fajl" (`DanasData.backup`, `DanasBackupSave`); `TodayLoader` upisuje `backup_tracking_since` pri prvom "Danas" posle wizarda.
- `:data`: `repo/RetentionJob` (+ `RetentionRunner`, `RetentionResult`), `PlanDao.prunablePlanVersionIds` i `deleteEmptyWeeksOfVersion`, novi DataStore ključevi (`backup_auto_enabled`, `backup_last_location_uri`, `backup_tracking_since`, `retention_last_run_at`, `vacuum_pending`), `BackupFacts.failureReason` i `fileDue`.

**Extension points.**
- T075 (wizard, korak "backup"): `BackupPasswordForm(state, ...)` + `changeBackupPassword.change(...)` posle potvrde, `rememberBackupFolderPicker` + `FolderAccess.persist` + `preferences.setBackupFolderUri`, `rememberBackupAuthenticator`. "Kasnije" ne zove ništa; upozorenje važi od prvog "Danas" posle wizarda.
- T070 (brisanje svih podataka, već u `main`): `AppDataEraser` `cancelAllWork` i `NotificationManager.cancelAll` pokrivaju backup posao i obaveštenja, a `cancelSteps` ima dodat korak `backupSaveRequests.clear()`; `preferences.clearAll()` briše nove ključeve.
- T084 (podsetnici): `BACKUP_OVERDUE` u `ReminderPlan` nije potreban, nedeljni backup posao već šalje obaveštenje; `BackupNotifier`/`BackupAlerts` je primer za `reminders` kanal, a `ACTION_SAVE_BACKUP` + `BackupSaveRequest` je prva akcija sa bele liste u `MainActivity` (D139).
- T088 (hardening): `BackupPolicy` je jedino mesto pragova (7 dana izvoz, 14 dana upozorenje).

**Decisions.** D199-backup (raspored, posao, obaveštenja, pravila), D200-data (retencija i VACUUM), D201-ui (ekran, obrazac, kartica), vidi `DECISIONS.md`.

**Deviations / notes.**
- Notifikacija "Sačuvaj nedeljni backup" otvara aplikaciju sa akcijom `ACTION_SAVE_BACKUP`; posle otključavanja i učitavanja "Danas" picker (`ACTION_CREATE_DOCUMENT`, datirano ime, poslednja lokacija) se otvara sam ako je kartica zaista dospela. Direktan skok pre otključavanja nije moguć (baza je zaključana).
- Nepodešen backup (bez lozinke ili foldera): posao ne pokušava izvoz i ne upisuje neuspeh; upozorenje daju baner i nedeljno obaveštenje. U ticketu "none set up since onboarding" je obrađeno kroz `backup_tracking_since`.
- `VACUUM` nema poseban posao sa uslovom punjenja: traži otvorenu sesiju, pa se zastavica `vacuum_pending` proverava pri svakom prolazu održavanja (nedeljni posao i otključavanje).
- `androidx.work:work-testing` dodat kao `testImplementation` (D199).
- Šema Room-a nije menjana (nema promene entiteta); `1.json` nije regenerisan.
- Drive režim na pravom telefonu proverava korisnik u T077 (oba režima rade i testirana su na lažnom `BackupStorage`).
- Instrumentovani testovi nisu dodati: ceo tok (posao, picker, obaveštenja) pokriva JVM (Robolectric, `work-testing`), a SAF I/O je već proveren u T053 (`ExportBackupSafInstrumentedTest`). Stvarni `WorkManager` i `CreateDocument` na emulatoru treba proći u T077.

**Follow-ups.** T075: korak "backup" u wizardu sa gore navedenim komponentama; T077: provera Drive režima i `EXTRA_INITIAL_URI` na telefonu; T084: ako podsetnik za backup ostane u `ReminderKind.BACKUP_OVERDUE`, mapirati ga na `BackupNotifier`.

**How to verify** (iz `android/`): `./gradlew preCommit`; ciljano `./gradlew :data:testDebugUnitTest --tests "dev.trening.data.repo.RetentionJobTest"` i `./gradlew :app:testDebugUnitTest --tests "dev.trening.app.feature.backup.*" --tests "dev.trening.app.notification.BackupNotifierTest" --tests "dev.trening.app.feature.danas.*" --tests "dev.trening.app.MainActivityBackupActionTest"`. AT34: `BackupJobsTest` (neuspeh, kašnjenje, zatvorena sesija, otključavanje), `DanasScreenTest` (baneri i kartica), `BackupNotifierTest`.
