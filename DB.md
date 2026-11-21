# DB: Model podataka

| | |
|---|---|
| Status | v2 (Android, lokalno) |
| Datum | 2026-11-14 |
| Baza | SQLite preko **Room**-a (KSP), šifrovano **SQLCipher**-om; ključ umotan Android Keystore ključem (D73) |
| Modul | `:data` (`android/data`), šema se izvozi u `android/data/schemas/` |
| Povezani dokumenti | [PRD.md](PRD.md) (šta) · [TECH.md](TECH.md) (kako) · [Sistem](Sistem%20treninga%20-%20high%20reps%20kalistenika.md) (pravila) · [DECISIONS.md](DECISIONS.md) (D71–D81) |

> **Stari model:** Postgres/Drizzle model v1 (Better Auth, `login_lockout`, `audit_log`, `set_log` sa `client_id`/LWW…) je u git istoriji ovog fajla (do commita `4c5850f`) i u `web/src/lib/db/schema/` (zamrznuto, D81). Android aplikacija počinje od prazne baze (D79), bez migracije podataka iz web verzije.

Aplikacija ima jednog korisnika na jednom telefonu (D71). Nema servera, sinhronizacije, naloga, sesija ni rate limita. Baza čuva profil, makrocikluse, cikluse, testove, plan u tri nivoa (baseline, odobrene revizije, izvršenje), dnevne korekcije, readiness, povredu, specijalizaciju, prelazne faze i audit tranzicija stanja (PRD v2 F21.2).

---

## 1. Konvencije

### 1.1 Imena
- Tabele i kolone u `snake_case`, jednina (`cycle`, `plan_day`, `set_log`).
- Kotlin entiteti: `<Ime>Entity` (`PlanDayEntity`), polja u `camelCase` sa eksplicitnim `@ColumnInfo(name = "snake_case")` (Room nema automatsko preslikavanje imena). DAO po oblasti: `ProfileDao`, `MacrocycleDao`, `CycleDao`, `TestDao`, `PlanDao`, `SessionDao`, `InjuryDao`, `AuditDao`, `BackupDao`.
- Paketi u modulu `:data`: `dev.trening.data.db.entity`, `…db.dao`, `…db.converter`, `…db.constraint`, `…db.migration`, `…db.backup`. Ostali moduli (TECH): `:app`, `:engine`, `:core:designsystem`.
- Kolone sa vremenom: `*_at` (trenutak), `*_date` / `date` (lokalni dan). Kolone sa masom `*_g`, visinom `*_cm`, procentom `*_bp`, JSON-om `*_json`.

### 1.2 Ključevi
- **Primarni ključ je `id INTEGER PRIMARY KEY AUTOINCREMENT`** (`@PrimaryKey(autoGenerate = true) val id: Long = 0`). UUID nije potreban: nema više uređaja ni spajanja podataka, a restore uvek ide u praznu bazu sa očuvanim id-jevima (§7.2). `AUTOINCREMENT` sprečava ponovnu upotrebu id-ja posle brisanja, pa audit zapisi ne mogu da pokažu na "novi" red.
- **Singleton tabele** (`app_meta`, `training_profile`, `wizard_draft`) imaju `id INTEGER PRIMARY KEY` sa proverom `id = 1`. Kolona `user_id` ne postoji nigde.
- UUID (TEXT) se koristi samo kao idempotency key komandi (`state_transition`, §1.9) i kao `installation_id`.

### 1.3 Vreme i datumi
- **Trenutak** = `INTEGER`, epoch milisekunde UTC (`Instant` ↔ `Long` konverter). Uvek se dobija iz injektovanog `Clock`-a u app sloju, nikad u engine-u (D72).
- **Lokalni dan** = `TEXT` `YYYY-MM-DD` (`LocalDate` ↔ `String`), u **zoni telefona** (`ZoneId.systemDefault()`, podrazumevano i rezervno Europe/Belgrade). `training_profile.timezone` pamti zonu u kojoj je dan poslednji put računat, da app primeti promenu zone. Provera formata: `date GLOB '[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]'`. Leksikografski poredak = hronološki, pa `BETWEEN` i `ORDER BY` rade nad tekstom.
- Datum sesije je datum iz plana, ne zidni sat (trening posle ponoći i dalje pripada svom danu). Jednom upisan dan se nikad ne reinterpretira ako se zona promeni.
- Nedelja počinje ponedeljkom (kao v1 raspored `pon…ned`).

### 1.4 Tipovi
| Domen | SQLite tip | Napomena |
|---|---|---|
| bool | `INTEGER` 0/1 | Room podrazumevano; provera `IN (0,1)` |
| procenat maxa | `INTEGER` *basis points* (`*_bp`, 10000 = 100%) | v1 `numeric(4,2)`. 0.60 → 6000, 0.425 → 4250; bez float greške u golden poređenju |
| masa | `INTEGER` grami (`*_g`) | kg po bučici 2,5 → 2500. Prikaz u kg |
| visina oslonca | `INTEGER` cm | decline / incline / australijski |
| trajanje | `INTEGER` sekunde (`*_sec`) ili minuti (`*_min`) | |
| niz brojeva | `TEXT` JSON niz | v1 `int[]` (`reps_scheme`) → `reps_scheme_json` `[30,27,24]` |
| strukturisan payload | `TEXT` JSON (`*_json`) | kotlinx.serialization (§1.5) |
| enum | `TEXT` | Kotlin `enum class` sa `code`, provera vrednosti (§1.5) |

`REAL` se ne koristi (osim kao međurezultat u engine-u). Sve vrednosti koje engine poredi u golden testovima su celi brojevi.

### 1.5 Enum-i, JSON i CHECK
Room ne podržava `CHECK` u anotacijama, a parcijalne indekse i dodatne indekse van entiteta njegova validacija šeme posle migracije ne prihvata. Zato:

1. **Konverteri (prva linija):** svaki enum je Kotlin `enum class X(val code: String)`; `@TypeConverter` piše `code`, a pri čitanju nepoznat kod baca izuzetak. Svi upisi idu kroz Room entitete (i restore, §7.2), pa nevažeća vrednost ne može da uđe kroz app.
2. **Provere u bazi (druga linija):** svaka provera iz tabela ispod (`check:`) je **validacioni trigger** `BEFORE INSERT` / `BEFORE UPDATE OF <kolone>` koji radi `RAISE(ABORT, '<ime>')`. Room ne validira triggere, pa ne smetaju identity hash-u ni proveri migracija.
   ```sql
   CREATE TRIGGER chk_session_status_u BEFORE UPDATE OF status ON session
   WHEN NEW.status NOT IN ('planned','ready','adjusted','in_progress','completed','partial','skipped')
   BEGIN SELECT RAISE(ABORT, 'chk_session_status'); END;
   ```
   Triggeri se generišu iz jednog Kotlin izvora (`db/constraint/DbConstraints.kt`: lista `(tabela, ime, uslov, kolone)`, enum vrednosti se čitaju iz Kotlin enum-a). `RoomDatabase.Callback.onCreate` i **kraj svake migracije** (i `AutoMigrationSpec.onPostMigrate`) pozivaju `DbConstraints.reinstall(db)`: obriše sve `chk_*` i `imm_*` triggere iz `sqlite_master` i napravi ih ponovo. Tako je skup provera uvek jednak kodu, bez ručnog praćenja po migraciji.
   - `chk_*`: enum vrednosti, opsezi, format datuma, `json_valid()`, "tačno jedno od" i markeri (§1.6).
   - `imm_*`: nepromenljivost (append-only audit, zaključani testovi, započete sesije, potvrđene revizije).
3. **JSON:** kolone `*_json` su `TEXT` sa `json_valid()` proverom (SQLite ≥ 3.38 ima JSON ugrađen; SQLCipher build ga mora imati, TECH). Tipizovani payload-i (`Schedule`, `BlockMeta`, `Provenance`, `Evidence`…) idu kroz kotlinx.serialization konvertere (`Json { encodeDefaults = true; explicitNulls = false }`). **Snapshot ulaza engine-a (`inputs_json`) se čuva kao sirov `String`** (bez konvertera), da se ne bi promenio pri čitanju/pisanju; `inputs_hash` je SHA-256 kanonskog JSON-a koji je napravio engine.

### 1.6 "Najviše jedan aktivan / otvoren" (marker kolone)
Umesto parcijalnog unique indeksa (v1 `cycle_one_active`, `plan_day_current`, `phase_decision_one_open`) koristi se **marker kolona** `INTEGER NULL` sa proverom `marker IS NULL OR marker = 1` i običnim unique indeksom koji je uključuje. SQLite tretira `NULL` vrednosti kao različite, pa unique važi samo za redove sa `1`, a Room ga deklariše kao `@Index(unique = true)`.

| Marker | Unique | Značenje |
|---|---|---|
| `active_marker` | `macrocycle(active_marker)`, `cycle(active_marker)`, `injury_state(region, active_marker)`, `specialization_target(muscle_group, active_marker)` | jedan aktivan |
| `current_marker` | `plan_day(cycle_id, date, current_marker)`, `tolerated_reference(exercise_code, variant_code, current_marker)` | jedan važeći |
| `open_marker` | `plan_version(cycle_id, open_marker)`, `macrocycle_revision(macrocycle_id, open_marker)`, `training_max_revision(base_code, open_marker)`, `phase_decision(injury_state_id, phase_kind, open_marker)`, `recovery_phase(cycle_id, open_marker)`, `accessory_progress(exercise_code, variant_code, open_marker)` | jedan otvoren predlog |
| `plan_marker` | `cycle(macrocycle_id, sequence_no, plan_marker)` | jedan neodbačen ciklus po rednom broju |

Trigger `chk_<tabela>_marker` proverava da je marker usklađen sa statusom (npr. `cycle.active_marker = 1` ⇔ status nije `proposed`, `completed`, `aborted`, `discarded`).

### 1.7 Strani ključevi i brisanje
- `PRAGMA foreign_keys = ON` se eksplicitno postavlja u `onOpen` callback-u (i proverava testom). `PRAGMA secure_delete = ON` (zdravstveni podaci se prepisuju pri brisanju).
- **Nema soft delete-a.** Istorija se čuva modelom: revizije, `superseded_at`, statusi (`discarded`, `obsolete`, `resolved`), `deactivated_at`. Pravo brisanje postoji samo za: odbačen nacrt wizarda, regenerisan neodrađen session snapshot, retenciju (§7.1) i brisanje svih podataka (§7.3).
- **Pravilo kaskade:**
  - `CASCADE` samo za kompoziciju čiji roditelj sme da nestane: `plan_version → plan_week → plan_day → plan_block → plan_item`, `macrocycle_revision` nacrta, `plan_adjustment` uz session snapshot.
  - `RESTRICT` za sve što pokazuje u istoriju izvršenja: `set_log → plan_item`, `session → plan_day`, `test_observation → test_battery`, `cycle → macrocycle`. Tako baza sama sprečava brisanje odrađenog rada.
  - `SET NULL` za opcione veze ka pomoćnim redovima (`*_rule_config_id` nikad, jer se `rule_config` ne briše; `source_session_id` na referencama).
- Ciklične reference (`macrocycle.current_revision_id`, `cycle.current_plan_version_id`, `cycle.initial_battery_id`) su nullable i upisuju se posle umetanja deteta u istoj transakciji.

### 1.8 Indeksi
- Svaka FK kolona ima indeks (Room upozorava inače; bez njega `RESTRICT` provera radi full scan).
- Dodatni indeksi su navedeni po tabeli. Svi su deklarisani u entitetima (`@Index`), nijedan ručno, da validacija šeme prolazi.

### 1.9 Konkurentnost, transakcije, idempotentnost
- **Pisci:** UI, foreground servis tajmera, WorkManager (automatski izvoz, retencija, lenji prelazi statusa). Room serijalizuje upise (jedna konekcija za pisanje, WAL).
- **Transakcije:** svaka komanda koja menja stanje (potvrda revizije, aktivacija povrede, zaključavanje testova, start/kraj sesije) je jedna `withTransaction { }`. Proces ubijen usred transakcije ne ostavlja ništa (SQLite atomičnost).
- **Optimistic concurrency:** agregati čije se stanje potvrđuje imaju `version INTEGER NOT NULL DEFAULT 1`: `training_profile`, `macrocycle`, `macrocycle_revision`, `cycle`, `plan_version`, `session`, `test_battery`, `training_max_revision`, `injury_state`, `phase_decision`, `recovery_phase`, `specialization_target`, `accessory_progress`, `wizard_draft`. Predlog pamti `based_on_version` roditelja (npr. `cycle.version` u trenutku računanja). Potvrda radi `UPDATE … SET version = version + 1 WHERE id = :id AND version = :v`; 0 redova → `stale`, UI osvežava predlog (engine računa ponovo).
- **Idempotentnost:** svaka komanda nosi idempotency key i prvo pita `state_transition`. Ako ključ postoji, vraća sačuvan rezultat bez upisa (dupli tap, ponovljen WorkManager posao, retry posle pada). Ključevi su **deterministični** gde god može: `confirm:plan_version:{id}:v{version}`, `auto:cycle:{id}:to_deload:{date}`, `lock:test_battery:{id}:v{version}`; nasumičan UUID samo za kreiranje bez prirodnog ključa (završetak wizarda: `wizard_draft.completion_key`). Dnevni logovi (check-in, bol, serije) su idempotentni po prirodnom ključu (`UNIQUE` + upsert), bez ključa komande.
- **Audit:** svaka komanda upisuje jedan red u `state_transition` (sa idempotency key-em) i po jedan red `audit_log` za svaki entitet koji je promenila, u istoj transakciji (§3.10).

### 1.10 Šta NIJE u bazi
| Podatak | Gde | Zašto |
|---|---|---|
| Katalog vežbi (nazivi, obrazac, porodica, hvat, oprema, **mišićne oznake**, klasifikacija tkiva i zabrana po L/P fazi), test protokoli (`protocol_code` + verzija), šabloni (Letnji/Beast/Zimski design v1/MAXXING v2, deload, test), ABS/HIIT biblioteka, podrazumevani pragovi (`rule_config_version`), katalog `reason_code` | Kotlin modul `:engine` | Verzionisano zajedno sa pravilima i pokriveno golden testovima. Jedan izvor istine, bez razilaženja kopije u bazi. Baza čuva samo kodove (validirani Kotlin enum-ima / registrom engine-a) i verzije (`engine_version`, `template_version`, `rule_config_id`) |
| Ključ baze (32 B), escrow i backup lozinka (umotani Keystore ključem) | fajlovi u `noBackupFilesDir/keys/` + Android Keystore (TECH) | D73, D75. Nikad u bazi ni u backupu |
| Mala uređajska stanja: `backupDue` i poslednji izvoz (vreme, status, greška), persistable SAF URI, stanje tajmera, plan podsetnika, vreme zaključavanja, zvuk, vibracija | Preferences DataStore | Nisu domenski podaci; URI dozvola ne važi na drugom telefonu. Ne-tajni ključevi (zvuk, vibracija, podsetnici, timeout) idu u backup kao `preferences` (§7.2) |
| Prikazne formule, broj kvadratića, nedeljni volumen | Računa se iz snapshot-a (kao D44/D47) | Plan je snapshot; ništa se ne računa paralelno sa engine-om (F21.3) |

---

## 2. Enum-i

Pravilo imena: **enum-i preneti iz v1 zadržavaju srpske vrednosti** (isti kodovi u engine-u i golden fixture-ima), i kad se prošire, nove vrednosti su u istom stilu. **Novi v2 enum-i koriste engleske kodove** kao identifikatori iz PRD v2 (`bridge`, `assessment_required`, `observed`…). UI prikazuje srpske nazive iz string resursa.

### 2.1 Iz v1 (zadržani ili prošireni)
| Enum | Vrednosti | Promena u v2 |
|---|---|---|
| `goal` | `max`, `izdrzljivost`, `izgled` | — |
| `template_id` | `zimski`, `beast`, `letnji` | + `template_version` (otvoren TEXT, registar engine-a: `zimski_maxxing_v2`, `beast_v1`, `letnji_v1`, `letnji_hipertrofija_v1`…), provera `GLOB '[a-z]*_v[0-9]*'` |
| `test_code` | `AZ`, `Z`, `Zs`, `N`, `Ns`, `A`, `P`, `Ps`, `S`, `B`, `BUR`, `BEEP_Z`, `BEEP_S`, `BEEP_P`, `P_GUMA` | — (baza za `training_max_revision.base_code`) |
| `test_method` (v1 `TEST_PROTOCOLS`) | `max`, `max_60s`, `beep`, **`submaks_rir`**, **`kalibracija`** | + submaksimalni test sa RIR-om (F17, F19.2) i kalibracija (Izgled, accessories) |
| `week_kind` | `test`, `trening`, `lakat_deload`, `deload`, `retest`, **`taper`**, **`reaktivni_deload`**, **`bridge`**, **`pauza`**, **`kalibracija`** | + prelazne faze F18 |
| `day_type` | `upper`, `noge`, `odmor`, `test` | — |
| `elbow_phase` | `L0`–`L4` | — |
| `dips_phase` | `P0`–`P4` | — |
| `phase_kind` | `L`, `P` | — |
| `phase_decision_kind` | `napred`, `ponovi`, `nazad`, **`pocetna`**, **`rucno`** | + početna faza pri aktivaciji, ručno pooštrenje |
| `block_kind` | `ravne`, `top_backoff`, `superset`, `kompleks`, `silazne`, `piramida_silazna`, `piramida_puna`, `lestvica`, `emom`, `talas`, `tempo`, `myo`, `jr`, `ladder`, `kruzni`, `active_rest`, `abs`, `hiit`, `tekst`, `test`, `th_bh`, `penalty` | — (Zimski MAXXING `th_bh`/`penalty`, D69/D70) |
| `rest_kind` | `fiksna`, `do`, `minimalna`, `emom`, `po_ponavljanju`, `active_rest`, `nema` | — |
| `pain_moment` | **`pre_treninga`**, `tokom`, **`posle`**, `sutradan` | + check-in pre treninga i odmah posle (F16.1, F17) |
| `side` (v1 `arm`) | `levi`, `desni`, **`obe`** | ime opštije (ne samo ruka) |
| `pain_location` (v1 `elbow_side`) | `spolja`, `unutra`, **`opste`** | `opste` za regije koje nisu lakat; NOT NULL da unique radi (§1.6) |

**Ukinuto iz v1:** `cycle_status` (zamenjen v2), `day_status` (→ `session_status`: `planiran`→`planned`, `delimicno`→`partial`, `zavrsen`→`completed`, `preskocen`→`skipped`), `test_kind` (→ `test_battery_kind`), `max_source` (→ `tm_reason`: `testirano`→`initial_test`, `izvedeno`→`derived`, `rir_korigovano`→`rir_adjusted`, `prenet`→`carried_over`), `plan_version_reason` (→ `reason_code`), `audit_event` (→ `audit_log.event`).

### 2.2 Novi u v2
| Enum | Vrednosti |
|---|---|
| `macrocycle_status` | `draft`, `active`, `review`, `completed`, `archived` |
| `cycle_status` | `proposed`, `testing`, `calibrating`, `training`, `deload`, `taper`, `retesting`, `bridge`, `paused`, `assessment_required`, `completed`, `aborted`, `discarded` |
| `session_status` | `planned`, `ready`, `adjusted`, `in_progress`, `completed`, `partial`, `skipped` |
| `decision_status` | `proposed`, `confirmed`, `rejected`, `expired`, `obsolete` (zamenjen novijim predlogom ili promenom stanja) |
| `change_source` | `engine`, `user`, `safety` (hard stop, odmah), `system` (datum/raspored), `restore` |
| `plan_version_kind` | `baseline`, `revision` |
| `plan_layer` | `plan` (baseline/odobrena revizija), `session` (snapshot sesije) |
| `adjustment_scope` | `set`, `item`, `block`, `session`, `week`, `cycle`, `macrocycle` |
| `adjustment_action` | `reduce_sets`, `reduce_reps`, `reduce_pct`, `extend_rest`, `remove_item`, `remove_block`, `substitute`, `stop_remaining`, `skip_session`, `replace_day`, `add_item`, `change_load`, `change_variant` |
| `day_role` (F15.1) | `performance`, `strength_control`, `volume_hypertrophy`, `volume_endurance`, `density_technique`, `rest`, `test` |
| `item_role` | `main`, `maintenance`, `accessory`, `optional`, `rehab`, `test` |
| `readiness_status` | `green`, `yellow`, `red`, `missing` |
| `skip_reason` | `time`, `equipment`, `fatigue`, `pain`, `safety`, `other` |
| `session_end_reason` | `normal`, `safety_stop`, `user_stop`, `time_limit` |
| `test_battery_kind` | `initial`, `retest`, `partial_retest`, `calibration` |
| `test_battery_status` | `planned`, `in_progress`, `locked`, `cancelled` |
| `test_result_status` | `observed`, `deferred`, `not_tested`, `aborted` |
| `test_comparability` | `comparable`, `not_comparable`, `new_reference`, `unknown` |
| `retest_readiness` | `standard`, `submaximal`, `partial`, `defer`, `bridge` |
| `tm_reason` | `initial_test`, `derived`, `rir_adjusted`, `carried_over`, `retest`, `trend_down`, `trend_up`, `injury_conservative`, `protocol_change`, `manual` |
| `recovery_phase_type` | `planned_deload`, `reactive_deload`, `injury_deload`, `taper`, `bridge`, `pause` |
| `recovery_status` | `proposed`, `scheduled`, `active`, `completed`, `cancelled`, `merged`, `rejected` |
| `injury_status` | `active`, `paused`, `assessment_required`, `resolved` |
| `injury_activation_source` | `wizard`, `report_problem`, `safety_event`, `carried_over` |
| `phase_trigger` | `activation`, `pain_rule`, `immediate_regression`, `user_request` |
| `body_region` | `elbow`, `shoulder`, `wrist`, `knee`, `lower_back`, `other` |
| `rom_status` | `full`, `limited` |
| `function_loss` | `none`, `mild`, `significant` |
| `safety_symptom` | `sharp_pain`, `tingling`, `numbness`, `new_swelling`, `sudden_weakness`, `progressive_pain`, `night_pain`, `chest_pain`, `fainting`, `severe_dyspnea`, `palpitations`, `acute_illness` |
| `safety_action` | `stop_affected`, `stop_session`, `seek_assessment`, `urgent_care` |
| `spec_priority` (F20.1) | `maintain`, `develop`, `high` |
| `muscle_group` | `chest_upper`, `chest`, `delt_front`, `delt_side`, `delt_rear`, `triceps`, `biceps`, `forearm`, `lats`, `upper_back`, `core`, `quads`, `hamstrings`, `glutes`, `calves` (proširiv zajedno sa katalogom engine-a) |
| `accessory_state` | `calibrating`, `progressing`, `holding`, `reduced`, `paused` |
| `equipment_kind` | `pullup_bar`, `dip_bars`, `low_bar`, `dumbbell`, `band`, `support` |
| `restriction_kind` | `forbid_exercise`, `forbid_family`, `forbid_pattern`, `forbid_hang`, `limit_reps_per_set`, `limit_total_per_session` |
| `data_source` (D78) | `manual`, `health_connect` |
| `tolerated_source` | `wizard`, `user`, `session` |
| `thyroid_status` | `stable`, `unregulated`, `unknown` |
| `wizard_step` | `goals`, `priorities`, `state`, `equipment`, `muscles`, `schedule`, `horizon`, `proposal`, `confirm` |
| `rehab_kind` | `rehab`, `prehab` |
| `audit_entity` | `app`, `profile`, `macrocycle`, `macrocycle_revision`, `cycle`, `plan_version`, `session`, `test_battery`, `training_max_revision`, `injury_state`, `phase_decision`, `recovery_phase`, `specialization_target`, `accessory_progress`, `safety_event` |
| `command_status` | `applied`, `rejected_stale`, `rejected_guard` |

### 2.3 `reason_code` (otvoren TEXT sa katalogom)
`reason_code` je TEXT (provera `GLOB '[a-z]*'` i `NOT GLOB '*[^a-z0-9_]*'`), a ne enum, jer katalog raste sa pravilima engine-a. Važeći kodovi su u registru `ReasonCode` u `:engine` (svaki ima srpski tekst objašnjenja i verziju u kojoj je uveden); app odbija upis nepoznatog koda. Inicijalni katalog:

| Kod | Značenje |
|---|---|
| `initial_plan` | Baseline posle zaključavanja testova |
| `readiness_yellow_single` / `readiness_yellow_multi` | Jedan signal (zadrži dozu) / više signala (−15–25% volumena) |
| `readiness_red` | Crveno: bez intenzivnog rada/testa |
| `missing_check_in` | Nema check-in-a: bez povećanja opterećenja |
| `local_pain` | Lokalni bol nezavisno od readiness-a |
| `safety_stop` | Hard stop (crvena zastavica) |
| `injury_activated` / `injury_tightened` / `injury_released` | Aktivacija, pooštrenje, popuštanje režima povrede |
| `phase_forward` / `phase_repeat` / `phase_back` / `phase_immediate_regression` | L/P odluke |
| `planned_deload` / `reactive_deload` / `injury_deload` / `taper` / `deload_merge` | Prelazne faze, spajanje preklopljenih |
| `bridge_entry` / `bridge_exit` / `pause_entry` / `pause_exit` | Pomoćne faze |
| `retest_deferred` / `retest_partial` / `retest_submax` | Ishod spremnosti za retest |
| `tm_initial` / `tm_trend_down` / `tm_trend_up` / `tm_manual` / `tm_protocol_change` | Training max |
| `schedule_change` / `equipment_change` / `equipment_missing` | Promena podešavanja koja menja budućnost |
| `budget_cap` / `weekly_growth_cap` / `rounding_cap` / `dose_zero_omitted` | Budžet, +15%, finalni validator, doza 0 |
| `specialization_rebalance` / `incline_reduced` / `accessory_added` / `accessory_omitted` | F20 |
| `accessory_load_up` / `accessory_reps_up` / `accessory_set_up` / `accessory_reduce` | Double progression |
| `user_reduce` / `user_skip` / `user_choice` | Dodatno smanjenje / preskakanje / ručni izbor challenga |
| `next_cycle_recommendation` / `macrocycle_extend` / `macrocycle_fewer_cycles` | F14.3, AT27 |
| `slot_heavy_cap` | F3.4 plafon dan pre teškog slota / slot 2 bez najtežeg hvata |

---

## 3. Tabele

Notacija kolona: **Null** `ne` = `NOT NULL`. `check:` = trigger provera (§1.5). Sve `version` kolone su `INTEGER NOT NULL DEFAULT 1`; sve `created_at`/`updated_at` su `INTEGER NOT NULL` (epoch ms) i nisu ponavljane u tabelama gde nemaju posebno značenje.

### 3.1 Aplikacija i profil

**`app_meta`** (singleton): podaci o instalaciji baze.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | 1 | PK, check `id = 1` |
| `installation_id` | TEXT | ne | | UUID pri kreiranju baze |
| `created_at` | INTEGER | ne | | |
| `created_schema_version` | INTEGER | ne | | Room verzija pri kreiranju |
| `restored_at` | INTEGER | da | | poslednji restore |
| `restored_from_schema_version` | INTEGER | da | | |
| `restored_backup_created_at` | INTEGER | da | | |

Upisuje se u `onCreate` callback-u (jedini seed, §6.3). Ne ide u backup.

**`training_profile`** (singleton, nastaje pri završetku onboarding-a, F13.3).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | 1 | PK, check `id = 1` |
| `schedule_json` | TEXT | ne | `{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}` | `Schedule` (v1 oblik). App proverava 2–4 upper, 1–2 noge, u lakat režimu bez uzastopnih upper (i preko granice nedelje) |
| `session_minutes_target` | INTEGER | da | | check 15–240 |
| `default_horizon_weeks` | INTEGER | ne | 26 | check `IN (12, 26, 52)` |
| `goal_answer_max` / `goal_answer_izdrzljivost` / `goal_answer_izgled` | INTEGER | ne | 0 | check 0–4 (F13.2) |
| `priority_max_pct` / `priority_izdrzljivost_pct` / `priority_izgled_pct` | INTEGER | ne | 34 / 33 / 33 | check 0–100, zbir = 100 (largest-remainder u engine-u) |
| `priority_tiebreak_goal` | TEXT | da | | `goal`, "najvažniji cilj" kod izjednačenih ocena |
| `hashimoto` | INTEGER | ne | 0 | bool, samo kontekst (F13.3) |
| `thyroid_status` | TEXT | da | | `thyroid_status`; `unregulated` odlaže intenzivan rad/test |
| `medical_training_restriction` | INTEGER | ne | 0 | bool, izričita zabrana treninga → bez intenzivnog rada |
| `rehab_enabled` | INTEGER | ne | 1 | F9 |
| `rehab_text` | TEXT | ne | `'Rehab podlaktice'` | check dužina 1–200 |
| `prehab_enabled` | INTEGER | ne | 1 | |
| `prehab_text` | TEXT | ne | `'Prehab ramena'` | check dužina 1–200 |
| `rule_overrides_json` | TEXT | ne | `'{}'` | korisnički pragovi (F22 "pragovi"); engine ih spaja sa default-ima u `rule_config` |
| `timezone` | TEXT | ne | `'Europe/Belgrade'` | poslednja korišćena zona telefona (informativno); već upisani datumi se ne preračunavaju |
| `created_at` / `updated_at` / `version` | | | | |

Promena rasporeda, opreme ili pragova važi za budućnost: aktivni ciklus dobija predlog `plan_version` (`schedule_change`, `equipment_change`) sa pregledom posledica (F22).

**`equipment_item`**: oprema (F13.3, F20.3). Jedan red po komadu ili opciji.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `kind` | TEXT | ne | | `equipment_kind` |
| `label` | TEXT | da | | npr. "crvena guma", "klupa" |
| `load_g` | INTEGER | da | | samo `dumbbell`: kg **po bučici**, check 250–100000 |
| `quantity` | INTEGER | ne | 1 | check 1–10 (par bučica = 2) |
| `height_cm` | INTEGER | da | | `support`, `low_bar`: check 5–200 |
| `resistance_rank` | INTEGER | da | | `band`: redosled jačine 1–10 |
| `available` | INTEGER | ne | 1 | bool |
| `added_at` | INTEGER | ne | | |
| `retired_at` | INTEGER | da | | izbačeno iz upotrebe; red ostaje (istorija preskripcija) |

Indeksi: `(kind, available)`. check: `kind = 'dumbbell'` ⇔ `load_g IS NOT NULL`. Dostupne težine bučica = `SELECT DISTINCT load_g … WHERE kind='dumbbell' AND available=1 AND retired_at IS NULL`.

**`user_restriction`**: poznata ograničenja koja korisnik unese (F13.3 "imam ograničenja"), pored pravila L/P faza iz engine-a.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `kind` | TEXT | ne | | `restriction_kind` |
| `target_code` | TEXT | da | | kod vežbe / porodice / obrasca iz kataloga engine-a; null za `forbid_hang` |
| `limit_value` | INTEGER | da | | za `limit_*`, check ≥ 0 |
| `region` | TEXT | da | | `body_region` |
| `injury_state_id` | INTEGER | da | | FK → `injury_state`, SET NULL |
| `active_from` | TEXT | ne | | datum |
| `active_to` | TEXT | da | | datum; null = važi |
| `note` | TEXT | da | | ≤ 500 |
| `created_at` | INTEGER | ne | | |

Indeksi: `(active_to)`, `(injury_state_id)`. check: `limit_*` ⇔ `limit_value IS NOT NULL`.

**`tolerated_reference`** (v1 `tolerated_volume`): dosadašnja bezbolna referentna doza, **ne donja granica** (F17). Konačna doza je ≤ najstrožeg plafona.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `exercise_code` | TEXT | ne | | katalog engine-a |
| `variant_code` | TEXT | ne | `'std'` | varijanta/kontekst (guma, visina); NOT NULL zbog unique |
| `reps_per_set` | INTEGER | da | | check 1–200 |
| `total_per_session` | INTEGER | da | | check 1–2000 |
| `source` | TEXT | ne | | `tolerated_source` |
| `source_session_id` | INTEGER | da | | FK → `session`, SET NULL |
| `injury_state_id` | INTEGER | da | | FK → `injury_state`, SET NULL |
| `observed_on` | TEXT | ne | | datum kada je doza bila podneta |
| `context_note` | TEXT | da | | ≤ 2000 |
| `current_marker` | INTEGER | da | 1 | §1.6 |
| `superseded_at` | INTEGER | da | | |
| `created_at` | INTEGER | ne | | |

Unique `(exercise_code, variant_code, current_marker)`. check: bar jedno od `reps_per_set`, `total_per_session`. Izmena = nov red + stari dobija `current_marker = NULL`, `superseded_at`.

**`wizard_draft`** (singleton): autosave wizarda (F13.1). Briše se u transakciji završetka.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | 1 | PK, check `id = 1` |
| `step` | TEXT | ne | `'goals'` | `wizard_step` |
| `payload_json` | TEXT | ne | `'{}'` | sve unete vrednosti (odgovori, prioriteti, stanje, oprema, mišići, raspored, horizont) |
| `macrocycle_id` | INTEGER | da | | FK → `macrocycle` (`draft`) posle koraka `proposal`, SET NULL |
| `completion_key` | TEXT | ne | | UUID za idempotentan završetak |
| `started_at` / `updated_at` / `version` | | | | |

**`body_metric`** (opciono, F19.1): telesna masa ako je korisnik beleži.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `local_date` | TEXT | ne | | unique |
| `mass_g` | INTEGER | ne | | check 30000–250000 |
| `source` | TEXT | ne | `'manual'` | `data_source` |
| `created_at` | INTEGER | ne | | |

**`rule_config`**: efektivna konfiguracija pravila, adresirana sadržajem (dedup).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `config_hash` | TEXT | ne | | unique, SHA-256 `effective_json` |
| `engine_version` | TEXT | ne | | |
| `rule_config_version` | TEXT | ne | | verzija default-a u engine-u |
| `overrides_json` | TEXT | ne | `'{}'` | kopija `training_profile.rule_overrides_json` |
| `effective_json` | TEXT | ne | | default + override, kanonski |
| `created_at` | INTEGER | ne | | |

Svaki zapis odluke engine-a (`plan_version`, `readiness_log`, `recovery_phase`, `phase_decision`, `training_max_revision`, `accessory_progress`, `macrocycle_revision`) pokazuje na `rule_config`, pa je odluka reproducibilna (F21.3). Ne briše se.

### 3.2 Makrociklus

**`macrocycle`**

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `status` | TEXT | ne | `'draft'` | `macrocycle_status` |
| `horizon_weeks` | INTEGER | ne | | check `IN (12, 26, 52)` |
| `start_date` | TEXT | ne | | |
| `target_end_date` | TEXT | ne | | okvirni horizont (nije obaveza) |
| `planned_end_date` | TEXT | da | | iz simulacije važeće revizije |
| `actual_end_date` | TEXT | da | | |
| `current_revision_id` | INTEGER | da | | FK → `macrocycle_revision`, RESTRICT |
| `previous_macrocycle_id` | INTEGER | da | | FK → `macrocycle`, SET NULL (završna evaluacija postaje početak sledećeg) |
| `active_marker` | INTEGER | da | 1 | unique; 1 ⇔ status `draft`/`active`/`review` |
| `created_at` / `activated_at` / `completed_at` | INTEGER | | | poslednja dva nullable |
| `version` | INTEGER | ne | 1 | |

**`macrocycle_revision`**: prioriteti, redosled i okvirni ciklusi (F14.2–F14.3).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `macrocycle_id` | INTEGER | ne | | FK → `macrocycle`, CASCADE (briše se samo nacrt) |
| `revision_no` | INTEGER | ne | | unique `(macrocycle_id, revision_no)`, check ≥ 1 |
| `status` | TEXT | ne | `'proposed'` | `decision_status` |
| `reason_code` | TEXT | ne | | §2.3 |
| `source` | TEXT | ne | | `change_source` |
| `priority_max_pct` / `priority_izdrzljivost_pct` / `priority_izgled_pct` | INTEGER | ne | | zbir 100 |
| `horizon_weeks` | INTEGER | ne | | |
| `planned_end_date` | TEXT | ne | | simulacija trajanja (test, razvoj, prelaz, deljen retest) |
| `planned_cycles_json` | TEXT | ne | | `[{seq, goal, templateVersion, devWeeks, transitionWeeks, plannedStart, plannedEnd}]` |
| `deficit_json` | TEXT | ne | `'{}'` | ostvarene/planirane razvojne nedelje po cilju (F14.3 korak 2) |
| `explanation` | TEXT | ne | | 2–3 rečenice, check ≤ 600 |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config`, RESTRICT |
| `inputs_json` / `inputs_hash` | TEXT | ne | | snapshot ulaza `buildMacrocycle` / `recommendNextCycle` |
| `based_on_version` | INTEGER | ne | | `macrocycle.version` pri računanju |
| `open_marker` | INTEGER | da | 1 | unique `(macrocycle_id, open_marker)`; 1 ⇔ `proposed` |
| `proposed_at` / `decided_at` | INTEGER | | | `decided_at` nullable |
| `version` | INTEGER | ne | 1 | |

Indeks `(macrocycle_id, status)`. Potvrđena revizija je nepromenljiva (`imm_macrocycle_revision_confirmed`). Okvirni ciklusi iz `planned_cycles_json` se materijalizuju kao `cycle` redovi sa `status = 'proposed'` (§3.3); nova potvrđena revizija stare nezapočete okvirne cikluse prebacuje u `discarded` i pravi nove.

### 3.3 Ciklus

**`cycle`** (challenge / mezociklus).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `macrocycle_id` | INTEGER | ne | | FK → `macrocycle`, RESTRICT (D79: nema legacy ciklusa bez makrociklusa) |
| `macrocycle_revision_id` | INTEGER | ne | | FK → `macrocycle_revision`, RESTRICT (revizija koja ga je predložila) |
| `sequence_no` | INTEGER | ne | | check ≥ 1 |
| `plan_marker` | INTEGER | da | 1 | unique `(macrocycle_id, sequence_no, plan_marker)`; NULL ⇔ `discarded` |
| `goal` | TEXT | ne | | `goal` |
| `template_id` | TEXT | ne | | `template_id` |
| `template_version` | TEXT | ne | | registar engine-a (npr. `zimski_maxxing_v2`) |
| `status` | TEXT | ne | `'proposed'` | `cycle_status` |
| `development_weeks` | INTEGER | ne | | 6 / 7 / 6, check 1–12 |
| `template_week_cursor` | INTEGER | da | | indeks šablona; čuva se tokom `bridge`/`paused` (F21.2) |
| `planned_start_date` / `planned_end_date` | TEXT | ne | | okvirno |
| `start_date` / `end_date` | TEXT | da | | stvarno; check `end_date >= start_date` |
| `schedule_snapshot_json` | TEXT | da | | kopija rasporeda pri aktivaciji |
| `initial_battery_id` | INTEGER | da | | FK → `test_battery`, RESTRICT (može biti retest prethodnog ciklusa, §5.6) |
| `retest_battery_id` | INTEGER | da | | FK → `test_battery`, RESTRICT |
| `current_plan_version_id` | INTEGER | da | | FK → `plan_version`, RESTRICT |
| `previous_cycle_id` | INTEGER | da | | FK → `cycle`, SET NULL |
| `engine_version` | TEXT | da | | verzija pri baseline-u |
| `evaluation_json` | TEXT | da | | evaluacija (isti protokoli pre/posle, ostvarenost, oporavak, specijalizacija) |
| `evaluated_at` | INTEGER | da | | |
| `active_marker` | INTEGER | da | | unique; 1 ⇔ status ∉ {`proposed`, `completed`, `aborted`, `discarded`} |
| `created_at` / `activated_at` / `completed_at` | INTEGER | | | poslednja dva nullable |
| `version` | INTEGER | ne | 1 | |

Indeksi: `(macrocycle_id, sequence_no)`, `(status)`. v1 `elbow_mode`, `start_elbow_phase`, `start_dips_phase` i `maxes_locked_at` su uklonjeni: povreda je u `injury_state` (nije zaključana za ciklus, F17), faze dana su snapshot u `plan_day`, zaključavanje je na `test_battery`.

### 3.4 Testovi i training max

**`test_battery`**: jedna test (ili retest) nedelja. Retest ciklusa N je početna baterija ciklusa N+1 (isti red, bez kopije).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT: ciklus u čijem planu su dani baterije |
| `kind` | TEXT | ne | | `test_battery_kind` |
| `status` | TEXT | ne | `'planned'` | `test_battery_status` |
| `start_date` / `end_date` | TEXT | ne | | |
| `readiness_outcome` | TEXT | da | | `retest_readiness` (F18.2) |
| `readiness_evaluated_at` | INTEGER | da | | |
| `required_codes_json` | TEXT | ne | `'[]'` | dinamička lista testova (F19.1) iz `resolveTests` |
| `locked_at` | INTEGER | da | | check `status = 'locked'` ⇔ `locked_at IS NOT NULL` |
| `created_at` / `version` | | | | |

Indeks `(cycle_id, kind)`.

**`test_observation`**: neizmenjiv test zapis (F19.2). Izmena je dozvoljena dok baterija nije `locked`, posle toga ne (`imm_test_observation_locked`). Greška posle zaključavanja se ispravlja revizijom training max-a, ne zapisom.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `battery_id` | INTEGER | ne | | FK → `test_battery`, RESTRICT |
| `session_id` | INTEGER | da | | FK → `session`, SET NULL (dan testa) |
| `plan_block_id` | INTEGER | da | | FK → `plan_block` (test blok snapshot-a), SET NULL |
| `test_code` | TEXT | ne | | `test_code`; unique `(battery_id, test_code)` |
| `protocol_code` | TEXT | ne | | protokol iz engine-a |
| `protocol_version` | INTEGER | ne | | check ≥ 1 |
| `exercise_code` | TEXT | ne | | varijanta vežbe |
| `method` | TEXT | ne | | `test_method` |
| `result_status` | TEXT | ne | | `test_result_status` |
| `observed_reps` | INTEGER | da | | check 0–500 (pravilna ponavljanja; B i BUR = za 60 s) |
| `observed_level` | INTEGER | da | | beep nivo, check 0–100 (nivo ostaje nivo, bez RIR-a) |
| `reported_rir` | INTEGER | da | | check 0–5; null za beep |
| `estimated_max` | INTEGER | da | | `observed_reps + reported_rir` iz engine-a; **nije PR** |
| `band_label` | TEXT | da | | guma (F2.4) |
| `support_height_cm` | INTEGER | da | | |
| `tempo` | TEXT | da | | npr. `30X0` |
| `body_mass_g` | INTEGER | da | | ako je zabeleženo |
| `conditions_hash` | TEXT | ne | | kanonski ključ protokol + verzija + vežba + hvat + tempo + guma + visina + pauza + metod (engine) |
| `reference_observation_id` | INTEGER | da | | FK → `test_observation`, SET NULL: prethodni zapis sa kojim se poredi |
| `comparability` | TEXT | ne | `'unknown'` | `test_comparability` |
| `deferred_reason_code` | TEXT | da | | §2.3, za `deferred`/`not_tested` |
| `note` | TEXT | da | | ≤ 1000 |
| `observed_at` | INTEGER | da | | |
| `created_at` / `updated_at` | INTEGER | ne | | |

check: `result_status = 'observed'` ⇒ tačno jedno od `observed_reps`, `observed_level`; inače oba null. `estimated_max IS NULL OR estimated_max >= observed_reps`. Indeksi: `(battery_id)`, `(test_code, observed_at)` (napredak), `(conditions_hash)`, `(reference_observation_id)`, `(session_id)`, `(plan_block_id)`.

**`training_max_revision`**: konzervativna, verzionisana baza za plan (F19.2–F19.3). Globalna vremenska linija po bazi (prenosi se između ciklusa).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `base_code` | TEXT | ne | | `test_code` |
| `value` | INTEGER | ne | | check 0–500 (beep: nivo) |
| `status` | TEXT | ne | `'proposed'` | `decision_status` |
| `reason` | TEXT | ne | | `tm_reason` |
| `source` | TEXT | ne | | `change_source` |
| `source_observation_id` | INTEGER | da | | FK → `test_observation`, RESTRICT |
| `derived_from_code` | TEXT | da | | izvedeno (F2.5): npr. `Z` za `N` |
| `factor_bp` | INTEGER | da | | npr. 8000 za `N = ⌈0.8 × Z⌉` |
| `conservative_factor_bp` | INTEGER | da | | dodatni faktor u režimu povrede |
| `band_label` | TEXT | da | | guma vezana za bazu |
| `previous_revision_id` | INTEGER | da | | FK → `training_max_revision`, RESTRICT |
| `cycle_id` | INTEGER | da | | FK → `cycle`, SET NULL (kontekst) |
| `effective_from` | TEXT | ne | | |
| `explanation` | TEXT | da | | |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `open_marker` | INTEGER | da | 1 | unique `(base_code, open_marker)` |
| `proposed_at` / `decided_at` / `version` | | | | |

Indeks `(base_code, status, effective_from)`. Važeći TM za bazu na dan D: poslednji `confirmed` sa `effective_from <= D` (`ORDER BY effective_from DESC, id DESC LIMIT 1`). Potvrđen red je nepromenljiv. Pragovi (+5% po reviziji, ne posle rasterećenja) su u engine-u; baza čuva ishod i razlog.

### 3.5 Plan (tri nivoa)

Plan ima tri nivoa (F21.2):
1. **Baseline**: `plan_version.kind = 'baseline'` (revizija 1 ciklusa). Nikad se ne menja.
2. **Odobrene revizije budućih dana**: `plan_version.kind = 'revision'`, `status = 'confirmed'`. Važeći dan za datum je `plan_day` sa `layer = 'plan'` i `current_marker = 1`.
3. **Izvršenje**: session snapshot (`plan_day.layer = 'session'`, kopija važećeg dana sa dnevnim korekcijama) + `set_log`.

Invarijante: `set_log` pokazuje **samo** na stavke `session` sloja (`chk_set_log_session_layer`); revizija nikad ne dira `session` sloj; započet snapshot se ne menja osim bezbednosnog zaustavljanja budućih serija (`cancelled_from_set`). Prikaz razlikuje *baseline*, *planirano* (odobrena revizija), *prilagođeno* (snapshot) i *ostvareno* (F16.3 PK, AT22).

**`plan_version`**

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT |
| `revision_no` | INTEGER | ne | | unique `(cycle_id, revision_no)`, check ≥ 1; baseline = 1 |
| `kind` | TEXT | ne | | `plan_version_kind`; check `kind='baseline'` ⇔ `revision_no = 1` |
| `status` | TEXT | ne | `'proposed'` | `decision_status` |
| `scope` | TEXT | ne | `'cycle'` | `adjustment_scope` (`week`, `cycle`, `macrocycle`) |
| `parent_version_id` | INTEGER | da | | FK → `plan_version`, RESTRICT (revizija koju zamenjuje od `effective_from`) |
| `effective_from` | TEXT | ne | | prvi preračunati dan |
| `effective_to` | TEXT | da | | null = do kraja ciklusa |
| `reason_code` | TEXT | ne | | §2.3 |
| `source` | TEXT | ne | | `change_source`; `safety` revizije su odmah `confirmed` |
| `explanation` | TEXT | da | | ≤ 600 |
| `diff_summary_json` | TEXT | ne | `'{}'` | sažetak razlike (dani, serije, volumen po porodici) za ekran potvrde |
| `engine_version` | TEXT | ne | | |
| `template_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `inputs_json` | TEXT | ne | | sirov snapshot ulaza (TM, raspored, faze, ograničenja, oprema, specijalizacija, istorija potrebna pravilima, datum procene) |
| `inputs_hash` | TEXT | ne | | SHA-256 |
| `output_hash` | TEXT | ne | | SHA-256 izlaza (determinizam, AT26) |
| `based_on_version` | INTEGER | ne | | `cycle.version` pri računanju |
| `open_marker` | INTEGER | da | 1 | unique `(cycle_id, open_marker)`; 1 ⇔ `proposed` |
| `proposed_at` / `decided_at` | INTEGER | | | |
| `decided_by` | TEXT | da | | `change_source` |
| `pruned_at` | INTEGER | da | | dani odbijene/zastarele revizije obrisani (§7.1), zaglavlje ostaje |
| `version` | INTEGER | ne | 1 | |

Indeksi: `(cycle_id, status)`, `(parent_version_id)`, `(rule_config_id)`. `imm_plan_version_confirmed`: posle `confirmed` menjaju se samo `pruned_at` i ništa drugo.

**`plan_version_training_max`**: koje TM revizije je revizija plana koristila (F19, AT21).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `plan_version_id` | INTEGER | ne | | FK → `plan_version`, CASCADE; PK `(plan_version_id, base_code)` |
| `base_code` | TEXT | ne | | `test_code` |
| `training_max_revision_id` | INTEGER | ne | | FK → `training_max_revision`, RESTRICT; indeks |

**`plan_week`**

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `plan_version_id` | INTEGER | ne | | FK → `plan_version`, CASCADE |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT |
| `week_index` | INTEGER | ne | | check ≥ 0; unique `(plan_version_id, week_index)` |
| `week_kind` | TEXT | ne | | `week_kind` |
| `template_week` | INTEGER | da | | |
| `start_date` / `end_date` | TEXT | ne | | |
| `recovery_phase_id` | INTEGER | da | | FK → `recovery_phase`, SET NULL |
| `omitted_json` | TEXT | ne | `'[]'` | dani šablona izostavljeni zbog rasporeda (v1 `OmittedDay`) |

Indeksi: `(cycle_id, week_index)`, `(recovery_phase_id)`. Revizija od sredine nedelje ima svoj red za tu nedelju; prikaz grupiše važeće dane po `week_index`.

**`plan_day`**

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT |
| `plan_version_id` | INTEGER | ne | | FK → `plan_version`, CASCADE |
| `plan_week_id` | INTEGER | ne | | FK → `plan_week`, CASCADE |
| `layer` | TEXT | ne | `'plan'` | `plan_layer` |
| `session_id` | INTEGER | da | | FK → `session`, CASCADE; unique; check `layer='session'` ⇔ not null |
| `source_plan_day_id` | INTEGER | da | | FK → `plan_day`, RESTRICT: odobren dan iz kog je snapshot kopiran |
| `date` | TEXT | ne | | |
| `week_index` | INTEGER | ne | | |
| `day_type` | TEXT | ne | | `day_type` |
| `day_role` | TEXT | ne | | `day_role` |
| `title` | TEXT | ne | | npr. "Teški dan" |
| `template_week` / `template_day` | INTEGER | da | | |
| `elbow_phase` | TEXT | da | | snapshot `elbow_phase` |
| `dips_phase` | TEXT | da | | snapshot `dips_phase` |
| `notes` | TEXT | da | | |
| `provenance_json` | TEXT | ne | `'[]'` | `[{reasonCode, source, before, after}]` modifikatora pipeline-a na nivou dana |
| `current_marker` | INTEGER | da | | samo `layer='plan'`; unique `(cycle_id, date, current_marker)` |
| `superseded_at` | INTEGER | da | | |
| `superseded_by_version_id` | INTEGER | da | | FK → `plan_version`, SET NULL |

Indeksi: `(cycle_id, date)`, `(plan_version_id)`, `(plan_week_id)`, `(source_plan_day_id)`, `(superseded_by_version_id)`. `imm_plan_day_plan_layer`: dan `plan` sloja potvrđene revizije menja samo `current_marker`, `superseded_*`.

**`plan_block`** (v1 + poreklo)

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `plan_day_id` | INTEGER | ne | | FK → `plan_day`, CASCADE |
| `position` | INTEGER | ne | | unique `(plan_day_id, position)` |
| `kind` | TEXT | ne | | `block_kind` |
| `label` | TEXT | da | | |
| `sets` | INTEGER | da | | check ≥ 1 |
| `rest_kind` | TEXT | ne | | `rest_kind` |
| `rest_sec` | INTEGER | da | | check ≥ 0 |
| `rest_per_rep_sec` | INTEGER | da | | check ≥ 0 |
| `emom_interval_sec` | INTEGER | da | | check > 0 |
| `text` | TEXT | da | | tekst/ABS/HIIT opis, rehab/prehab |
| `meta_json` | TEXT | ne | `'{}'` | `BlockMeta` (tempo, peak, holds, penalty, roundOffsets, setFormulas, level, testCode…) |
| `provenance_json` | TEXT | ne | `'[]'` | razlozi izmena bloka (budžet, deload, povreda) |
| `source_block_id` | INTEGER | da | | FK → `plan_block`, SET NULL (snapshot → odobren blok) |

**`plan_item`** (v1 + v2 doziranje)

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `plan_block_id` | INTEGER | ne | | FK → `plan_block`, CASCADE |
| `position` | INTEGER | ne | | unique `(plan_block_id, position)` |
| `exercise_code` | TEXT | ne | | katalog engine-a (`decline_sklek`, `odrucenje_bucicama`…) |
| `variant_code` | TEXT | ne | `'std'` | |
| `role` | TEXT | ne | `'main'` | `item_role` (dnevna redukcija prvo uklanja `optional`/`accessory`) |
| `base_code` | TEXT | da | | `test_code` |
| `base_value` | INTEGER | da | | vrednost TM-a korišćena u formuli |
| `training_max_revision_id` | INTEGER | da | | FK → `training_max_revision`, RESTRICT |
| `pct_bp` | INTEGER | da | | posle plafona |
| `planned_pct_bp` | INTEGER | da | | iz šablona |
| `reps` | INTEGER | da | | check ≥ 0 |
| `reps_scheme_json` | TEXT | da | | JSON niz |
| `duration_sec` | INTEGER | da | | check ≥ 0 |
| `per_leg` | INTEGER | ne | 0 | |
| `unilateral` | INTEGER | ne | 0 | jednostrano (bučica) |
| `band_label` | TEXT | da | | |
| `load_g` | INTEGER | da | | kg po bučici |
| `support_height_cm` | INTEGER | da | | decline/incline |
| `tempo` | TEXT | da | | |
| `target_rir` | INTEGER | da | | check 0–5 |
| `rep_range_min` / `rep_range_max` | INTEGER | da | | double progression; check `min <= max` |
| `substituted_from` | TEXT | da | | |
| `rehab_substitution` | INTEGER | ne | 0 | incline kao P zamena (F20.2): ne pretvara se u decline |
| `note` | TEXT | da | | |
| `provenance_json` | TEXT | ne | `'[]'` | poreklo svake izmene (F21.1) |
| `source_item_id` | INTEGER | da | | FK → `plan_item`, SET NULL (snapshot → odobrena stavka) |
| `cancelled_from_set` | INTEGER | da | | samo `session` sloj: serije ≥ ovog indeksa su prekinute |
| `cancel_reason_code` | TEXT | da | | §2.3; check ⇔ `cancelled_from_set` |

check: tačno jedno od `reps`, `reps_scheme_json`, `duration_sec` (kao v1). Doza 0 se ne upisuje: stavka se izostavlja uz `dose_zero_omitted` u provenance dana/bloka (F19.2). Indeksi: `(exercise_code)` (napredak, accessories), `(training_max_revision_id)`, `(source_item_id)`. `imm_plan_item_session_started`: kad je sesija `in_progress` ili zatvorena, menjaju se samo `cancelled_from_set` i `cancel_reason_code`.

### 3.6 Sesija i izvršenje

**`session`**: jedan trening (ili test) dan. Nastaje kad korisnik prvi put nešto uradi za dan (check-in, start, preskoči) ili lenjo pri prikazu "Danas". Dan bez reda je `planned`.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT |
| `local_date` | TEXT | ne | | **unique** (jedan trening dnevno) |
| `plan_day_id` | INTEGER | ne | | FK → `plan_day` (`plan` sloj), RESTRICT: odobren dan na kom se zasniva |
| `status` | TEXT | ne | `'planned'` | `session_status` |
| `readiness_log_id` | INTEGER | da | | FK → `readiness_log`, SET NULL |
| `readiness_status` | TEXT | da | | `readiness_status` (i `missing` bez check-in-a) |
| `readiness_reasons_json` | TEXT | ne | `'[]'` | reason kodovi evaluacije |
| `engine_version` | TEXT | da | | verzija koja je napravila snapshot |
| `rule_config_id` | INTEGER | da | | FK → `rule_config` |
| `started_at` / `ended_at` | INTEGER | da | | |
| `duration_min` | INTEGER | da | | check 1–600 (post-workout) |
| `session_rpe` | INTEGER | da | | check 1–10 |
| `end_reason` | TEXT | da | | `session_end_reason` |
| `skip_reason` | TEXT | da | | `skip_reason`; check `status='skipped'` ⇒ not null |
| `note` | TEXT | da | | ≤ 2000 |
| `created_at` / `updated_at` / `version` | | | | |

Indeksi: `(cycle_id, local_date)`, `(plan_day_id)`, `(status)`. Prelazi u §5.9.

**`set_log`**: ostvarena serija (v1 bez `client_id`/LWW).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `plan_item_id` | INTEGER | ne | | FK → `plan_item` (`session` sloj), RESTRICT |
| `session_id` | INTEGER | ne | | FK → `session`, RESTRICT (denormalizovano; trigger proverava podudaranje) |
| `set_index` | INTEGER | ne | | check ≥ 0; unique `(plan_item_id, set_index)` |
| `target_reps` | INTEGER | da | | kopija cilja (D44 `setTarget`) |
| `target_duration_sec` | INTEGER | da | | |
| `actual_reps` | INTEGER | da | | check 0–999; null = cilj |
| `actual_duration_sec` | INTEGER | da | | check ≥ 0 |
| `done` | INTEGER | ne | 1 | bool |
| `skip_reason` | TEXT | da | | `skip_reason`; check `done = 0` ⇒ not null (F16.1) |
| `rir` | INTEGER | da | | check 0–10 |
| `is_rir_reference` | INTEGER | ne | 0 | poslednja relevantna radna serija glavne vežbe |
| `technique_ok` | INTEGER | da | | EMOM interval bez gubitka tehnike |
| `load_g` | INTEGER | da | | stvarna težina po bučici |
| `support_height_cm` | INTEGER | da | | stvarna visina |
| `band_label` | TEXT | da | | |
| `logged_at` / `updated_at` | INTEGER | ne | | |

Indeksi: `(session_id)`, `(plan_item_id)`. Upis je upsert po `(plan_item_id, set_index)` (§5.3).

**`plan_adjustment`**: vidljiva izmena doze sa razlogom (F16.2, F21.1).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `session_id` | INTEGER | da | | FK → `session`, CASCADE |
| `plan_version_id` | INTEGER | da | | FK → `plan_version`, CASCADE; check tačno jedno od `session_id`, `plan_version_id` |
| `scope` | TEXT | ne | | `adjustment_scope` |
| `action` | TEXT | ne | | `adjustment_action` |
| `plan_day_id` / `plan_block_id` / `plan_item_id` | INTEGER | da | | FK → cilj izmene (u snapshot-u ili novoj reviziji), CASCADE |
| `set_index` | INTEGER | da | | |
| `reason_code` | TEXT | ne | | §2.3 |
| `source` | TEXT | ne | | `change_source` |
| `before_json` / `after_json` | TEXT | da | | prethodna i nova doza (`{sets, reps, repsScheme, durationSec, pctBp, restSec, loadG, exercise, supportHeightCm}`); `after_json` null = uklonjeno |
| `explanation` | TEXT | da | | "2 serije manje zbog umora" |
| `created_at` | INTEGER | ne | | |

Indeksi na sve FK kolone. Kad se neodrađen snapshot regeneriše, njegove izmene se brišu kaskadno (nikad nisu izvršene), a regeneracija se beleži u `audit_log`.

**`readiness_log`**: dnevni check-in (F16.1, D78). Bol po regiji je u `pain_log` (`moment = 'pre_treninga'`).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `local_date` | TEXT | ne | | **unique** (jedan po danu; ispravka menja isti red dok sesija nije započeta) |
| `sleep_min` | INTEGER | da | | ručno, check 0–960 |
| `sleep_quality` | INTEGER | da | | check 1–5 |
| `sleep_source` | TEXT | ne | `'manual'` | `data_source` |
| `energy` / `fatigue` / `stress` | INTEGER | da | | check 1–5 |
| `new_symptoms` | INTEGER | da | | bool |
| `symptoms_note` | TEXT | da | | ≤ 1000 |
| `morning_hr_bpm` | INTEGER | da | | opciono, check 30–220 |
| `hr_source` | TEXT | da | | `data_source` |
| `extended_json` | TEXT | da | | prošireni upitnik samo pri signalu |
| `status` | TEXT | ne | | `readiness_status` (evaluacija engine-a) |
| `status_reasons_json` | TEXT | ne | `'[]'` | svi signali, bez prosečnog skora |
| `input_completeness_pct` | INTEGER | ne | | check 0–100 |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `created_at` / `updated_at` | INTEGER | ne | | |

**`rehab_log`**: tekstualni rehab/prehab (F9, F17: doza se beleži ako je uneta).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `local_date` | TEXT | ne | | unique `(local_date, kind)` |
| `kind` | TEXT | ne | | `rehab_kind` |
| `done` | INTEGER | ne | 1 | |
| `minutes` | INTEGER | da | | check 1–180 |
| `dose_note` | TEXT | da | | ≤ 500 |
| `created_at` | INTEGER | ne | | |

### 3.7 Povreda i bezbednost

**`injury_state`**: režim povrede, nezavisan od ciklusa (F17). L i P faze se prenose između ciklusa.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `region` | TEXT | ne | `'elbow'` | `body_region` (MVP: lakat) |
| `status` | TEXT | ne | `'active'` | `injury_status` |
| `activation_source` | TEXT | ne | | `injury_activation_source` |
| `previous_injury_state_id` | INTEGER | da | | FK → `injury_state`, SET NULL (prenos ranije faze samo kad je bezbedno) |
| `safety_event_id` | INTEGER | da | | FK → `safety_event`, SET NULL |
| `activated_on` | TEXT | ne | | |
| `activated_at` | INTEGER | ne | | |
| `resolved_on` / `resolved_at` | TEXT / INTEGER | da | | |
| `current_l_phase` | TEXT | da | | `elbow_phase`; keš poslednje primenjene odluke |
| `current_p_phase` | TEXT | da | | `dips_phase` |
| `l_phase_since` / `p_phase_since` | TEXT | da | | datum (minimum 2 nedelje) |
| `active_marker` | INTEGER | da | 1 | unique `(region, active_marker)`; 1 ⇔ status ≠ `resolved` |
| `note` | TEXT | da | | |
| `created_at` / `updated_at` / `version` | | | | |

Invarijanta (test): `current_*_phase` = `to_phase` poslednje `confirmed` odluke te vrste; menja se u istoj transakciji kao odluka.

**`phase_decision`** (v1, vezano za epizodu umesto ciklusa)

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `injury_state_id` | INTEGER | ne | | FK → `injury_state`, RESTRICT |
| `phase_kind` | TEXT | ne | | `phase_kind` |
| `from_phase` | TEXT | da | | null za `pocetna`; check vrednost po `phase_kind` (kao v1) |
| `to_phase` | TEXT | ne | | |
| `decision` | TEXT | ne | | `phase_decision_kind` |
| `trigger` | TEXT | ne | | `phase_trigger` |
| `status` | TEXT | ne | `'proposed'` | `decision_status`; `immediate_regression`/`activation` sa `source='safety'` su odmah `confirmed` |
| `evidence_json` | TEXT | ne | `'{}'` | `{painLogIds, worst, windowStart, trainings, completeness, reason}` |
| `explanation` | TEXT | da | | |
| `effective_from` | TEXT | da | | |
| `plan_version_id` | INTEGER | da | | FK → `plan_version`, SET NULL (revizija koju je pokrenula) |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `based_on_version` | INTEGER | ne | | `injury_state.version` |
| `open_marker` | INTEGER | da | 1 | unique `(injury_state_id, phase_kind, open_marker)` |
| `proposed_at` / `decided_at` | INTEGER | | | |
| `decided_by` | TEXT | da | | `change_source` |
| `version` | INTEGER | ne | 1 | |

Indeks `(injury_state_id, phase_kind, status, decided_at)`.

**`pain_log`** (v1 `pain_log` proširen): bol tokom, posle, sutradan i u check-in-u, plus ROM/funkcija.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `reference_date` | TEXT | ne | | dan treninga na koji se odnosi (za `pre_treninga` = dan check-in-a) |
| `moment` | TEXT | ne | | `pain_moment` |
| `region` | TEXT | ne | | `body_region` |
| `side` | TEXT | ne | | `side` |
| `location` | TEXT | ne | `'opste'` | `pain_location`; za `elbow` check `IN ('spolja','unutra')` |
| `score` | INTEGER | ne | | check 0–10 |
| `rom` | TEXT | da | | `rom_status` |
| `function_loss` | TEXT | da | | `function_loss` |
| `session_id` | INTEGER | da | | FK → `session`, SET NULL |
| `readiness_log_id` | INTEGER | da | | FK → `readiness_log`, SET NULL |
| `injury_state_id` | INTEGER | da | | FK → `injury_state`, SET NULL |
| `exercise_code` | TEXT | da | | |
| `note` | TEXT | da | | ≤ 1000 |
| `logged_at` / `updated_at` | INTEGER | ne | | `logged_at` = prvi unos, izmena ga ne menja (D45) |

Unique `(reference_date, moment, region, side, location)` (lakat: do 2 ruke × 2 strane po momentu). Indeksi: `(injury_state_id, reference_date)`, `(session_id)`, `(readiness_log_id)`. `sutradan` se ne prima za trening u budućnosti (app).

**`safety_event`**: hard stop (F17, AT11). Nema override-a.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `occurred_at` | INTEGER | ne | | |
| `local_date` | TEXT | ne | | |
| `session_id` | INTEGER | da | | FK → `session`, SET NULL |
| `symptoms_json` | TEXT | ne | | niz `safety_symptom`, check neprazan |
| `region` / `side` | TEXT | da | | |
| `action` | TEXT | ne | | `safety_action` |
| `advice_code` | TEXT | ne | | tekst uputstva iz engine-a |
| `injury_state_id` | INTEGER | da | | FK → `injury_state`, SET NULL (ako je aktivirao režim) |
| `acknowledged_at` | INTEGER | da | | korisnik video uputstvo |
| `resolved_at` | INTEGER | da | | |
| `note` | TEXT | da | | |

Indeksi: `(local_date)`, `(resolved_at)`. Nerešen događaj blokira intenzivan rad i testove (§5.1).

### 3.8 Prelazne faze

**`recovery_phase`**: planned/reactive/injury deload, taper, bridge, pauza (F18).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `cycle_id` | INTEGER | ne | | FK → `cycle`, RESTRICT |
| `type` | TEXT | ne | | `recovery_phase_type` |
| `status` | TEXT | ne | | `recovery_status` |
| `planned_start_date` / `planned_end_date` | TEXT | ne | | |
| `actual_start_date` / `actual_end_date` | TEXT | da | | |
| `paused_template_week` | INTEGER | da | | indeks šablona pri ulasku |
| `resume_template_week` | INTEGER | da | | ponavljanje prethodne podnošljive ili naredne modifikovane nedelje |
| `merged_into_id` | INTEGER | da | | FK → `recovery_phase`, RESTRICT; check `status='merged'` ⇔ not null |
| `constraints_json` | TEXT | ne | `'{}'` | najstroži modifikatori po dimenziji (L/P, tolerisano, deload plafon) |
| `reasons_json` | TEXT | ne | `'[]'` | reason kodovi i dokazi (trend F16.3) |
| `readiness_outcome` | TEXT | da | | `retest_readiness` pri izlazu iz bridge/pauze/tapera |
| `plan_version_id` | INTEGER | da | | FK → `plan_version`, SET NULL |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `based_on_version` | INTEGER | ne | | `cycle.version` |
| `open_marker` | INTEGER | da | | unique `(cycle_id, open_marker)`; 1 ⇔ `proposed` |
| `proposed_at` / `decided_at` | INTEGER | | | |
| `decided_by` | TEXT | da | | |
| `version` | INTEGER | ne | 1 | |

Indeksi: `(cycle_id, planned_start_date)`, `(merged_into_id)`. Preklapanje: dve faze u stanju `scheduled`/`active` istog ciklusa ne smeju imati preklopljene datume (provera u transakciji, §5.7).

### 3.9 Specijalizacija i accessories

**`specialization_target`** (F20.1). Promena prioriteta = nov red, stari se deaktivira (istorija ostaje).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `muscle_group` | TEXT | ne | | `muscle_group` |
| `priority` | TEXT | ne | | `spec_priority` |
| `source` | TEXT | ne | | `change_source` (`engine` za podrazumevani profil: `chest_upper` i `delt_side` = `high`, prepopunjeno u wizardu) |
| `active_marker` | INTEGER | da | 1 | unique `(muscle_group, active_marker)` |
| `activated_at` | INTEGER | ne | | |
| `deactivated_at` | INTEGER | da | | |
| `note` | TEXT | da | | |
| `version` | INTEGER | ne | 1 | |

**`accessory_progress`**: trenutna preskripcija dodatne vežbe i double progression (F20.3). Kontinuirano kroz cikluse.

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `exercise_code` | TEXT | ne | | npr. `decline_sklek`, `odrucenje_bucicama` |
| `variant_code` | TEXT | ne | `'std'` | |
| `status` | TEXT | ne | `'proposed'` | `decision_status` |
| `state` | TEXT | ne | | `accessory_state` |
| `load_g` | INTEGER | da | | kg po bučici, iz dostupnih težina |
| `support_height_cm` | INTEGER | da | | |
| `band_label` | TEXT | da | | |
| `unilateral` | INTEGER | ne | 0 | |
| `sets` | INTEGER | ne | | check 0–10 (0 = privremeno izostavljeno) |
| `rep_min` / `rep_max` | INTEGER | ne | | check 1 ≤ min ≤ max ≤ 50 |
| `target_rir_min` / `target_rir_max` | INTEGER | ne | | check 0–5 |
| `rest_sec` | INTEGER | da | | |
| `tempo` | TEXT | da | | |
| `exposures_per_week` | INTEGER | ne | | check 0–3 |
| `reason_code` | TEXT | ne | | §2.3 (`accessory_load_up` …) |
| `source` | TEXT | ne | | |
| `source_session_id` | INTEGER | da | | FK → `session`, SET NULL |
| `previous_revision_id` | INTEGER | da | | FK → self, RESTRICT |
| `effective_from` | TEXT | ne | | |
| `explanation` | TEXT | da | | |
| `engine_version` | TEXT | ne | | |
| `rule_config_id` | INTEGER | ne | | FK → `rule_config` |
| `open_marker` | INTEGER | da | 1 | unique `(exercise_code, variant_code, open_marker)` |
| `proposed_at` / `decided_at` / `version` | | | | |

Indeks `(exercise_code, variant_code, status, effective_from)`. Istorija reps/RIR/kg = `set_log` ⋈ `plan_item` po `exercise_code`. check (app + engine): skok menja samo jednu dimenziju (`load_g` ili `support_height_cm` ili `sets`) u odnosu na prethodnu reviziju.

### 3.10 Audit i idempotentnost

Dve tabele: `state_transition` je **jedan red po komandi** (prelaz stanja sa idempotency key-em, guard-om i rezultatom), a `audit_log` beleži **svaku promenu pojedinog entiteta i odluku** koju je ta komanda napravila (jedna komanda, npr. potvrda revizije, menja reviziju, ciklus, sesije i uzrok). Obe su append-only (`imm_state_transition`, `imm_audit_log`: `UPDATE` i `DELETE` zabranjeni, osim brisanja cele baze).

**`state_transition`**

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `idempotency_key` | TEXT | ne | | **unique** (§1.9) |
| `command` | TEXT | ne | | npr. `ConfirmPlanVersion`, `LockTestBattery`, `ActivateInjury` |
| `status` | TEXT | ne | | `command_status` |
| `entity_type` | TEXT | ne | | `audit_entity`: glavni entitet komande |
| `entity_id` | INTEGER | ne | | bez FK (polimorfno) |
| `from_state` / `to_state` | TEXT | da | | glavni prelaz |
| `reason_code` | TEXT | da | | §2.3 |
| `source` | TEXT | ne | | `change_source` |
| `result_json` | TEXT | ne | `'{}'` | rezultat koji se vraća pri ponovljenom ključu; razlog odbijanja (`stale`, guard) |
| `occurred_at` | INTEGER | ne | | |

Indeksi: `(entity_type, entity_id, occurred_at)`, `(occurred_at)`.

**`audit_log`**: promene entiteta i odluke (F21.2).

| Kolona | Tip | Null | Default | Ograničenja / napomena |
|---|---|---|---|---|
| `id` | INTEGER | ne | | PK |
| `state_transition_id` | INTEGER | da | | FK → `state_transition`, RESTRICT (null za lenje sistemske upise bez komande) |
| `entity_type` | TEXT | ne | | `audit_entity` |
| `entity_id` | INTEGER | ne | | bez FK (polimorfno) |
| `event` | TEXT | ne | | `<entitet>_<glagol>`, npr. `cycle_status_changed`, `plan_version_confirmed`, `session_started`, `safety_stop`, `backup_exported`, `backup_restored` |
| `from_state` / `to_state` | TEXT | da | | |
| `reason_code` | TEXT | da | | |
| `source` | TEXT | ne | | `change_source` |
| `details_json` | TEXT | ne | `'{}'` | bez tajni; id-jevi povezanih redova, guard koji je odbio |
| `engine_version` | TEXT | da | | |
| `occurred_at` | INTEGER | ne | | |
| `local_date` | TEXT | ne | | |

Indeksi: `(entity_type, entity_id, occurred_at)`, `(occurred_at)`, `(state_transition_id)`.

---

## 4. ER dijagram

```mermaid
erDiagram
  training_profile ||--o{ equipment_item : "oprema (logički)"
  macrocycle ||--o{ macrocycle_revision : ima
  macrocycle ||--o| macrocycle : "previous"
  macrocycle_revision ||--o{ cycle : predlaze
  macrocycle ||--o{ cycle : sadrzi
  cycle ||--o| cycle : "previous_cycle_id"
  cycle ||--o{ test_battery : planira
  test_battery ||--o{ test_observation : ima
  test_battery ||--o| cycle : "initial_battery_id (N+1)"
  test_observation ||--o{ training_max_revision : "source_observation"
  training_max_revision ||--o| training_max_revision : previous
  cycle ||--o{ plan_version : ima
  plan_version ||--o{ plan_version_training_max : koristi
  training_max_revision ||--o{ plan_version_training_max : ""
  plan_version ||--o{ plan_week : sadrzi
  plan_week ||--o{ plan_day : sadrzi
  plan_day ||--o{ plan_block : sadrzi
  plan_block ||--o{ plan_item : sadrzi
  cycle ||--o{ session : ima
  plan_day ||--o{ session : "odobren dan"
  session ||--o| plan_day : "snapshot (layer=session)"
  session ||--o{ set_log : beleži
  plan_item ||--o{ set_log : "samo session sloj"
  session ||--o{ plan_adjustment : "dnevne korekcije"
  plan_version ||--o{ plan_adjustment : "izmene revizije"
  readiness_log ||--o| session : "readiness"
  readiness_log ||--o{ pain_log : "bol po regiji"
  session ||--o{ pain_log : "tokom/posle/sutradan"
  injury_state ||--o{ phase_decision : "L/P istorija"
  injury_state ||--o{ pain_log : ""
  phase_decision ||--o| plan_version : pokrece
  safety_event ||--o| injury_state : aktivira
  cycle ||--o{ recovery_phase : ima
  recovery_phase ||--o| recovery_phase : "merged_into"
  recovery_phase ||--o{ plan_week : ""
  recovery_phase ||--o| plan_version : pokrece
  specialization_target }o--|| training_profile : "profil (logički)"
  accessory_progress ||--o| accessory_progress : previous
  rule_config ||--o{ plan_version : ""
  state_transition ||--o{ audit_log : ""
```

---

## 5. Ključni tokovi i upiti

Svi upiti su SQLite sa Room parametrima (`:x`). `:today` je lokalni dan iz `Clock`-a (Europe/Belgrade).

### 5.1 "Danas": jedna sledeća akcija (F13.1, F22)
App ide redom i prikazuje **prvu** akciju čiji uslov važi. Baza daje činjenice, odluku donosi `NextActionResolver` (čista funkcija nad rezultatima ovih upita).

| # | Akcija | Uslov (izvor) |
|---|---|---|
| 1 | Bezbednosno uputstvo | `safety_event` sa `resolved_at IS NULL` |
| 2 | Nastavi wizard | nema `macrocycle.active_marker = 1` u `active`/`review`, ili postoji `wizard_draft` |
| 3 | Procena (assessment) | `injury_state.status = 'assessment_required'` ili `cycle.status = 'assessment_required'` |
| 4 | Nastavi trening | `session.status = 'in_progress'` za `:today` |
| 5 | Potvrdi promenu | otvoren predlog (upit ispod), najviše jedan prikazan, po prioritetu |
| 6 | Jutarnji bol log | aktivna epizoda i odrađena sesija juče/prekjuče bez `sutradan` unosa |
| 7 | Check-in | trening/test dan bez `readiness_log` za `:today` |
| 8 | Test / trening / odmor | važeći `plan_day` za `:today` (`day_type`, `session.status`) |
| 9 | Evaluacija i sledeći ciklus | `cycle.status = 'completed'` bez potvrđenog sledećeg, ili `macrocycle.status = 'review'` |

```sql
-- aktivni makrociklus i ciklus
SELECT * FROM macrocycle WHERE active_marker = 1;
SELECT * FROM cycle WHERE active_marker = 1;

-- važeći dan danas i sutra + sesija + snapshot (ako postoji)
SELECT d.*, s.id AS session_id, s.status AS session_status, snap.id AS snapshot_day_id
FROM plan_day d
LEFT JOIN session s     ON s.local_date = d.date
LEFT JOIN plan_day snap ON snap.session_id = s.id AND snap.layer = 'session'
WHERE d.cycle_id = :cycleId AND d.layer = 'plan' AND d.current_marker = 1
  AND d.date IN (:today, :tomorrow)
ORDER BY d.date;

-- otvoreni predlozi (prioritet: bezbednost/faza > deload > TM > plan > accessory > makrociklus)
SELECT 1 AS prio, 'phase_decision' AS kind, id, proposed_at FROM phase_decision WHERE open_marker = 1
UNION ALL SELECT 2, 'recovery_phase', id, proposed_at FROM recovery_phase WHERE open_marker = 1
UNION ALL SELECT 3, 'training_max_revision', id, proposed_at FROM training_max_revision WHERE open_marker = 1
UNION ALL SELECT 4, 'plan_version', id, proposed_at FROM plan_version WHERE open_marker = 1
UNION ALL SELECT 5, 'accessory_progress', id, proposed_at FROM accessory_progress WHERE open_marker = 1
UNION ALL SELECT 6, 'macrocycle_revision', id, proposed_at FROM macrocycle_revision WHERE open_marker = 1
ORDER BY prio, proposed_at
LIMIT 1;

-- nedostaje jutarnji bol log (AT12: bez njega nema automatske L/P progresije)
SELECT s.local_date FROM session s
WHERE s.status IN ('completed','partial')
  AND s.local_date BETWEEN date(:today, '-2 day') AND date(:today, '-1 day')
  AND EXISTS (SELECT 1 FROM injury_state e WHERE e.active_marker = 1 AND e.status = 'active')
  AND NOT EXISTS (SELECT 1 FROM pain_log p
                  WHERE p.reference_date = s.local_date AND p.moment = 'sutradan');
```

Pre ovih upita `StateReconciler` (u transakciji, idempotentno ključem `auto:…:{date}`) primenjuje prelaze koji zavise samo od datuma (npr. `training → deload` na prvi dan planiranog deloada, `macrocycle active → review` posle poslednjeg ciklusa) i predlozima sa isteklim osnovama daje `expired`.

### 5.2 Check-in → session snapshot
1. Upsert `readiness_log` po `local_date` + `pain_log` (`pre_treninga`) po prirodnom ključu.
2. Engine `evaluateReadiness` (ulaz: check-in, bol, aktivne faze, istorija, `rule_config`) vraća status, razloge i prilagođen dan.
3. Transakcija: upsert `session` za datum (`plan_day_id` = važeći dan). Ako je sesija `planned`/`ready`/`adjusted`: obriši postojeći snapshot (`plan_day` `layer='session'`, kaskadno blokovi, stavke, izmene; set logova nema po invarijanti), upiši nov snapshot i `plan_adjustment` redove, `status = 'ready'` (bez izmena) ili `'adjusted'`. `audit_log` `session_readied`.
4. Bez check-in-a, "Počni trening" pravi snapshot sa `readiness_status = 'missing'` (bez povećanja opterećenja).

### 5.3 Upis serije
```sql
INSERT INTO set_log (plan_item_id, session_id, set_index, target_reps, target_duration_sec,
                     actual_reps, actual_duration_sec, done, skip_reason, rir, is_rir_reference,
                     technique_ok, load_g, support_height_cm, band_label, logged_at, updated_at)
VALUES (:itemId, :sessionId, :setIndex, :targetReps, :targetSec, :reps, :sec, :done, :skip, :rir,
        :rirRef, :techOk, :loadG, :heightCm, :band, :now, :now)
ON CONFLICT (plan_item_id, set_index) DO UPDATE SET
  actual_reps = excluded.actual_reps, actual_duration_sec = excluded.actual_duration_sec,
  done = excluded.done, skip_reason = excluded.skip_reason, rir = excluded.rir,
  is_rir_reference = excluded.is_rir_reference, technique_ok = excluded.technique_ok,
  load_g = excluded.load_g, support_height_cm = excluded.support_height_cm,
  band_label = excluded.band_label, updated_at = excluded.updated_at;
```
U istoj transakciji: guard da je stavka iz snapshot-a sesije koja nije zatvorena i da je `set_index` u opsegu (D44 `itemSetCount`) i ispod `cancelled_from_set`; prva serija prebacuje sesiju u `in_progress` (`started_at`, `audit_log`). Kada ekran još prikazuje plan, prvi tap u istoj transakciji formira sesiju i snapshot važećeg dana. Ponovljeni tap sa ID-jem iz plana nalazi istu snapshot stavku preko `source_item_id`. Upsert je prirodno idempotentan (dupli tap = isti red). Završetak (`completed`/`partial`) računa D44 pravilo nad snapshot-om; post-workout polja (`session_rpe`, `duration_min`, bol `posle`) se upisuju na istu sesiju.

### 5.4 Generisanje i potvrda revizije (jedna transakcija)
**Predlog** (van transakcije računa engine, upis je jedna transakcija): nova `plan_version` (`proposed`, `revision_no = max + 1`, `based_on_version = cycle.version`, `inputs_json`, hash-evi, `rule_config_id`) sa svojim `plan_week`/`plan_day`/`plan_block`/`plan_item` za dane `>= effective_from` (bez `current_marker`), `plan_version_training_max`, `plan_adjustment` sažetak. Prethodni otvoren predlog istog ciklusa → `obsolete` (marker NULL).

**`effective_from`** = najraniji važeći dan `>= :today` za koji ne postoji sesija u `in_progress`/`completed`/`partial`/`skipped`, i koji je posle poslednjeg takvog dana `>= :today` (D46 pravilo, uopšteno). Započeto i čekirano se nikad ne zamenjuje.

**Potvrda** (`confirm:plan_version:{id}:v{version}`):
1. `state_transition` provera ključa; ako postoji → vrati rezultat.
2. `UPDATE cycle SET version = version + 1 WHERE id = :c AND version = :basedOn` → 0 redova = `rejected_stale` (predlog `obsolete`, engine računa ponovo).
3. Ponovna provera `effective_from` (ništa na datumu `>= effective_from` nije započeto u međuvremenu), inače `rejected_guard`.
4. `UPDATE plan_day SET current_marker = NULL, superseded_at = :now, superseded_by_version_id = :rev WHERE cycle_id = :c AND layer = 'plan' AND current_marker = 1 AND date >= :from`.
5. `UPDATE plan_day SET current_marker = 1 WHERE plan_version_id = :rev AND layer = 'plan'`.
6. `UPDATE plan_version SET status = 'confirmed', open_marker = NULL, decided_at, decided_by, version = version + 1 WHERE id = :rev AND version = :v`.
7. Sesije na datumima `>= :from` u `planned`/`ready`/`adjusted`: obriši snapshot, `plan_day_id` → nov dan, `status = 'planned'` (check-in ostaje, readiness se ponovo računa pri otvaranju).
8. `cycle.current_plan_version_id`, `planned_end_date` / `end_date` iz rezultata; posledice na makrociklus (`planned_end_date`) kroz `macrocycle.version`.
9. Uzrok predloga (faza, deload, TM) dobija `plan_version_id` i `confirmed` u istoj transakciji.
10. `audit_log` (revizija, ciklus, uzrok) + `state_transition` (`applied`).

Odbijanje: `status = 'rejected'`, plan ostaje; ostaje samo plan koji prolazi hard stop (F16.3).

### 5.5 Aktivacija lakat režima usred ciklusa (F17, AT04)
1. "Prijavi problem" (ili `safety_event`) → transakcija: `injury_state` (`active`, `activation_source`, L0/P0 ili poslednja bezbedna faza prethodne epizode), `phase_decision` `pocetna`/`activation` odmah `confirmed` (`source = 'safety'`).
2. Ako je sesija `in_progress`: pogođene stavke snapshot-a dobijaju `cancelled_from_set` = prva nečekirana serija, `cancel_reason_code = 'injury_activated'`, `plan_adjustment` `stop_remaining`. Čekirane serije ostaju.
3. Engine preračunava samo budućnost: `plan_version` (`reason_code = 'injury_activated'`, `source = 'safety'`) se upisuje **odmah kao `confirmed`** (§5.4 koraci 2–10 bez korisničke potvrde), od `effective_from` po pravilu iz §5.4. Prošli dani, set logovi i testovi se ne diraju.
4. Popuštanje režima ili viša faza (`napred`) su obični predlozi koji traže potvrdu i ispunjene kriterijume.

### 5.6 Retest kao početni test sledećeg ciklusa (F18.2, AT14)
1. Retest baterija ciklusa N (`kind = 'retest'` ili `partial_retest`) se zaključava (`lock:test_battery:{id}:v{v}`): `status = 'locked'`, posmatranja postaju nepromenljiva, engine računa `comparability` prema `reference_observation_id` (početni test N).
2. TM revizije za N+1: `reason = 'retest'` za `observed`, `carried_over` (konzervativno) za `deferred`, `derived` gde Sistem dozvoljava; nikad procena kao PR.
3. Ciklus N+1 (do tada `proposed`): `initial_battery_id = <retest N>`, status `training` (ili `bridge` bez baze) bez nove test nedelje. Isti datum se ne testira dva puta.

```sql
SELECT o.* FROM cycle c
JOIN test_observation o ON o.battery_id = c.initial_battery_id
WHERE c.id = :nextCycleId;
```

### 5.7 Spajanje preklopljenih deloadova (F18.1, AT20)
Kad engine predloži fazu koja se preklapa sa postojećom `scheduled`/`active` fazom istog ciklusa (npr. `injury_deload` posle 3 razvojne nedelje pada u završni `planned_deload`):
1. Engine vraća jednu spojenu fazu sa `constraints_json` = najstroži plafon po dimenziji (L0 nikad ne dobija L1 dozu).
2. Transakcija: preživela faza dobija nove datume/ograničenja; druga faza `status = 'merged'`, `merged_into_id`; jedna `plan_version` (`deload_merge`) za pogođene nedelje; `plan_week.recovery_phase_id` pokazuje na preživelu.
3. Guard pre commit-a:
```sql
SELECT COUNT(*) FROM recovery_phase a JOIN recovery_phase b
  ON a.cycle_id = b.cycle_id AND a.id < b.id
WHERE a.cycle_id = :c AND a.status IN ('scheduled','active') AND b.status IN ('scheduled','active')
  AND a.planned_start_date <= b.planned_end_date AND b.planned_start_date <= a.planned_end_date;
-- mora biti 0
```

### 5.8 Promena training max-a (F19.3, AT21)
1. Predlog (engine iz više uporedivih sesija, ili korisnik ručno): `training_max_revision` `proposed` (`previous_revision_id` = važeći, `based_on_version` ciklusa) + pripremljena `plan_version` sa novim TM-om (§5.4 predlog).
2. Potvrda jedne komande: TM `confirmed` + revizija plana `confirmed` (§5.4) u istoj transakciji; `plan_version_training_max` pokazuje na novi TM.
3. Prethodni test zapisi, stari TM redovi, izvršene serije i baseline ostaju isti; buduće stavke koriste novu bazu.

### 5.9 Prelazi stanja i guard-i (F21.2)
| Entitet | Prelaz | Guard (u transakciji) |
|---|---|---|
| macrocycle | `draft → active` | potvrđena revizija, prvi ciklus postoji |
| | `active → review → completed` / `archived` | poslednji ciklus `completed`/`aborted`; `archived` ručno |
| cycle | `proposed → testing` / `calibrating` | jedini aktivan (`active_marker`), baterija postoji |
| | `testing → training` | baterija `locked` i baseline `confirmed`, ili eksplicitna izvedena/prenesena baza; inače samo `bridge` |
| | `training → deload` / `taper → retesting → completed` | datumi važeće revizije (lenjo, `system`) |
| | `* → bridge` / `paused` / `assessment_required` i nazad | `recovery_phase` sa `paused_template_week`; povratak traži ispunjene kriterijume |
| | `* → aborted`; `proposed → discarded` | ručno; nova revizija makrociklusa |
| session | `planned → ready`/`adjusted → in_progress → completed`/`partial`/`skipped` | §5.2–5.3; `skipped` traži `skip_reason`; zatvorena sesija se ne vraća u `planned` |
| plan_version i ostali predlozi | `proposed → confirmed`/`rejected`/`expired`/`obsolete` | `based_on_version` se poklapa; samo jedan otvoren (marker) |
| injury_state | `active ↔ paused`, `→ assessment_required`, `→ resolved` | `resolved` traži potvrdu i kriterijume; pooštrenje uvek dozvoljeno |
| test_battery | `planned → in_progress → locked` / `cancelled` | posle `locked` nema izmene posmatranja |

Svaki prelaz: `state_transition` + `audit_log` (`from_state`, `to_state`, `reason_code`, `source`).

---

## 6. Migracije i seed

### 6.1 Room šema i migracije
- `@Database(version = N, exportSchema = true)`; Room Gradle plugin: `room { schemaDirectory("$projectDir/schemas") }` u `android/data/build.gradle.kts`. JSON šeme (`android/data/schemas/<AppDatabase FQCN>/<N>.json`) se **commituju** i ne menjaju posle izdavanja verzije.
- Verzija 1 = ova šema. Nema migracije iz web baze (D79).
- **Auto migracije** (`@AutoMigration(from, to, spec)`) za aditivne izmene (nova tabela, nova nullable kolona ili kolona sa default-om). **Ručne** `Migration` za preimenovanje, promenu tipa, deljenje tabela i pretvaranje podataka (rekreiranje tabele `CREATE new → INSERT SELECT → DROP → RENAME` po SQLite preporuci, sa `PRAGMA foreign_keys` isključenim samo unutar migracije i `foreign_key_check` na kraju).
- Svaka migracija (i `AutoMigrationSpec.onPostMigrate`) završava sa `DbConstraints.reinstall(db)` (§1.5).
- `fallbackToDestructiveMigration` je **zabranjen** (zdravstvena istorija). Pre svake migracije app pravi kopiju fajla `trening.db.pre-v<n>` (rollback: vrati kopiju i stariji APK, TECH); kopija se briše posle uspešnog otvaranja nove verzije i prvog izvoza. Downgrade bez kopije nije podržan; stariji APK odbija noviju bazu.
- **Testovi:** `MigrationTestHelper` za svaki par `N → N+1` i ceo lanac `1 → poslednja`: pravi bazu iz izvezenog JSON-a, ubaci reprezentativne redove, migrira, Room validira šemu; dodatno se proverava skup `chk_*`/`imm_*` triggera, `PRAGMA foreign_key_check` i `PRAGMA integrity_check`. Bar jedan instrumentovani test otvara pravu SQLCipher bazu (native biblioteke), ostali mogu na nešifrovanoj (TECH). Test round-trip backup-a (§7.2) za svaku verziju šeme.

### 6.2 Šta je seed, a šta engine
| Podatak | Gde | Odluka |
|---|---|---|
| Katalog vežbi, mišićne oznake, oprema, klasifikacija tkiva/zabrana | engine | nije u bazi; baza čuva kodove |
| Test protokoli (`protocol_code`, verzija, uslovi uporedivosti) | engine | nije u bazi |
| Šabloni i `template_version` registar, ABS/HIIT | engine | nije u bazi |
| Default pragovi (`rule_config_version`) | engine | u bazu ulazi samo efektivna kopija u `rule_config` kad se koristi |
| `reason_code` katalog | engine | |
| Podrazumevani raspored, rehab/prehab tekst, horizont 26 | default kolona `training_profile` | |
| Podrazumevani profil specijalizacije (`chest_upper`, `delt_side` = `high`) | prepopuna wizarda | upisuje se tek potvrdom |

### 6.3 Početni seed
Jedini seed je `app_meta` u `onCreate` callback-u (plus triggeri). Baza je inače prazna (D79); `training_profile`, makrociklus i ostalo nastaju kroz wizard. `legacy` šabloni i golden fixture-i ostaju reproducibilni preko `engine_version` / `template_version` kolona, ne kao podaci.

---

## 7. Retencija, backup i brisanje

### 7.1 Retencija
| Podatak | Retencija |
|---|---|
| Ciklusi, testovi, TM revizije, plan potvrđenih revizija (i zamenjeni dani), sesije, serije, check-in, bol, odluke, faze, `audit_log`, `rule_config` | trajno |
| Dani/blokovi/stavke `rejected`/`expired`/`obsolete` revizija plana | brišu se posle 30 dana (zaglavlje sa `inputs_json` ostaje, `pruned_at`); reproducibilni iz ulaza + verzije engine-a |
| Regenerisan neodrađen session snapshot | odmah (nikad izvršen) |
| `state_transition`, `audit_log` | trajno (append-only, mali; idempotency key-evi ostaju jedinstveni zauvek) |
| `wizard_draft` | briše se pri završetku ili odbacivanju wizarda |

Retencija radi kao nedeljni WorkManager posao (zajedno sa automatskim izvozom), u transakciji; posle većeg brisanja `VACUUM` kad je uređaj na punjaču.

### 7.2 Backup i restore (D75)
**Format:** fajl `.tgbak` = gzip JSON svih tabela, šifrovan AES-256-GCM ključem iz backup lozinke (Argon2id); detalji šifrovanja i zaglavlja su u TECH-u. Sadržaj JSON-a:
```json
{
  "format": "trening-backup",
  "format_version": 1,
  "schema_version": 1,
  "app_version": "1.0.0 (1)",
  "engine_version": "2.0.0",
  "created_at": 1763100000000,
  "source_installation_id": "…",
  "preferences": { "sound_enabled": true, "vibration_enabled": true, "lock_timeout_min": 5, "reminders": {…} },
  "tables": { "training_profile": [ { "id": 1, "schedule_json": "{…}", … } ], "…": [] }
}
```
- Redovi su objekti sa imenima kolona baze i **sirovim vrednostima** (INTEGER/TEXT/null). `*_json` kolone su stringovi (ne ugnježden JSON), da hash-evi i snapshot-i ostanu bajt-identični.
- Izvoz čita sve tabele u **jednoj read transakciji** (konzistentan snapshot), redom po `id`.
- **Redosled tabela** (roditelji pre dece): `rule_config`, `training_profile`, `equipment_item`, `body_metric`, `wizard_draft`, `macrocycle`, `macrocycle_revision`, `cycle`, `test_battery`, `injury_state`, `safety_event`, `user_restriction`, `readiness_log`, `plan_version`, `recovery_phase`, `plan_week`, `plan_day` (`plan` sloj), `session`, `plan_day` (`session` sloj), `plan_block`, `plan_item`, `test_observation`, `training_max_revision`, `plan_version_training_max`, `set_log`, `plan_adjustment`, `pain_log`, `phase_decision`, `tolerated_reference`, `rehab_log`, `specialization_target`, `accessory_progress`, `state_transition`, `audit_log`. Ciklične i nullable reference se razrešavaju odloženim FK proverama (ispod).
- **Isključeno:** `room_master_table` i `sqlite_sequence` (Room/SQLite ih prave sami), `app_meta` (pravi se nov na cilju), ključevi iz `noBackupFilesDir/keys/` i Keystore-a (ključ baze, escrow, backup lozinka), SAF URI, stanje tajmera i ostala uređajska DataStore stanja.

**Restore** (uz potvrdu, biometriju i unos lozinke; prikazuje datum, verziju i broj ciklusa iz zaglavlja):
1. Dešifruj i proveri `format`. `schema_version > trenutne` → odbij ("ažuriraj aplikaciju").
2. Napravi **privremenu** SQLCipher bazu (isti ključ kao trenutna ili nov) sa šemom verzije `schema_version` iz izvezenog JSON-a šeme koji je uključen u APK (`assets/schemas/<N>.json`: `createSql` tabela i indeksa, `user_version = N`, Room identity hash), pa `DbConstraints.reinstall` za tu verziju.
3. U jednoj transakciji sa `PRAGMA defer_foreign_keys = ON`: umetni redove po redosledu, **sa očuvanim id-jevima** (`sqlite_sequence` se sam ažurira). Validacioni triggeri proveravaju svaki red.
4. `PRAGMA foreign_key_check` i `integrity_check` moraju biti prazni, inače odbaci privremenu bazu (trenutna ostaje netaknuta).
5. Otvori privremenu bazu Room-om: Room izvršava iste migracije `N → trenutna` kao pri ažuriranju aplikacije i validira šemu.
6. Atomska zamena fajlova (zatvori trenutnu bazu, preimenuj), nov `app_meta` sa `restored_*`, `audit_log` `backup_restored` (`source = 'restore'`), primeni `preferences`. Korisnik ponovo bira odredište izvoza (SAF dozvola ne prelazi na drugi telefon).

### 7.3 Brisanje svih lokalnih podataka
Podešavanja → "Obriši sve podatke": prvo ponudi izvoz, zatim dijalog sa jasnim tekstom da se ne može vratiti, ukucavanje potvrde i biometrija. Zatim: otkaži WorkManager poslove i servis tajmera, zatvori bazu, obriši fajl baze sa `-wal`/`-shm`, obriši Keystore alias-e (ključ baze, backup lozinka), obriši DataStore i umotane blobove, oslobodi persistable SAF dozvole. Fajlovi backupa na Google Drive-u se ne brišu (korisnikovi su). Sledeće pokretanje je prazna instalacija.

---

## 8. Procena veličine (52 nedelje na uređaju)

Pretpostavke: ~5 ciklusa godišnje, ~4 treninga nedeljno (~210 sesija), ~6 blokova i ~18 stavki po trening danu, ~15 potvrđenih revizija godišnje (prosečno 30 budućih dana), odbijene revizije se čiste posle 30 dana.

| Tabela | Redova / god. | ~B po redu (sa indeksima) | ~MB |
|---|---:|---:|---:|
| `plan_day` (`plan` sloj, baseline + revizije) | ~820 | 300 | 0,25 |
| `plan_day` (`session` sloj) | ~210 | 300 | 0,06 |
| `plan_block` | ~4.200 | 400 (`meta_json`) | 1,7 |
| `plan_item` | ~12.600 | 500 (`provenance_json`) | 6,3 |
| `set_log` | ~9.500 | 150 | 1,4 |
| `plan_version` (+ `inputs_json` ~30 KB) | ~25 | 32.000 | 0,8 |
| `plan_adjustment` | ~700 | 300 | 0,2 |
| `readiness_log` + `pain_log` | ~365 + ~3.000 | 250 / 150 | 0,5 |
| `audit_log` + `state_transition` | ~3.000 + ~1.500 | 300 | 1,4 |
| ostalo (testovi, TM, faze, profil, accessories) | < 2.000 | 300 | 0,5 |
| **Ukupno podaci** | | | **≈ 13 MB** |

Sa SQLite stranicama i slobodnim prostorom ≈ 15–18 MB godišnje, plus WAL do nekoliko MB između checkpoint-a. Pet godina ≈ 80 MB, zanemarljivo za telefon. Backup JSON je ≈ 15 MB nekompresovan, posle gzip-a ≈ 2–3 MB po izvozu. Najveći deo su stavke plana; ako zatreba, `provenance_json` se može sažeti (kodovi umesto teksta) bez promene šeme.
