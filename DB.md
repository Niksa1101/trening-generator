# DB: Model podataka

| | |
|---|---|
| Status | Odobreno za implementaciju (v1) |
| Datum | 2026-11-11 |
| Baza | Neon Postgres, Drizzle ORM (`src/lib/db/schema/*.ts`), migracije `drizzle-kit` |
| Povezani dokumenti | [PRD.md](PRD.md) · [TECH.md](TECH.md) |

---

## 1. Konvencije

- **Imena:** tabele i kolone u `snake_case`, jednina (`cycle`, `plan_day`). Drizzle polja u `camelCase` (`casing: "snake_case"`).
- **Primarni ključevi:**
  - app tabele: `uuid` (`gen_random_uuid()`),
  - Better Auth tabele: `text` id (generiše Better Auth). Zato su FK `user_id` tipa `text`.
- **Vreme:** svi trenuci su `timestamptz` (UTC). Kalendarski dani su `date` u zoni **Europe/Belgrade** (dan treninga ne zavisi od servera).
- **Vlasništvo:** svaka app tabela ima `user_id` direktno ili preko roditelja (`cycle`). Svaki upit filtrira po korisniku (TECH.md §5).
- **Brisanje:** `ON DELETE CASCADE` od `user` naniže. Ciklusi se ne brišu iz UI-a, samo se završavaju ili prekidaju.
- **Enum-i** su Postgres `enum` tipovi (Drizzle `pgEnum`). Isti nazivi se koriste u engine-u (`src/lib/engine/types.ts`).
- **Šta NIJE u bazi:** katalog vežbi, šabloni (Letnji/Beast/Zimski/deload/test), tabele L/P faza i ABS/HIIT biblioteka žive u kodu (`src/lib/engine`). Oni su deo verzionisanog engine-a (`engine_version`), a plan u bazi je **snapshot** sa svim izračunatim brojevima. Zato promena koda ne menja već generisane planove.

---

## 2. Enum-i

| Enum | Vrednosti |
|---|---|
| `goal` | `max`, `izdrzljivost`, `izgled` |
| `template_id` | `zimski`, `beast`, `letnji` |
| `cycle_status` | `testiranje`, `trening`, `deload`, `retest`, `zavrsen`, `prekinut` |
| `test_kind` | `pocetni`, `retest` |
| `test_code` | `AZ`, `Z`, `Zs`, `N`, `Ns`, `A`, `P`, `Ps`, `S`, `B`, `BUR`, `BEEP_Z`, `BEEP_S`, `BEEP_P`, `P_GUMA` |
| `max_source` | `testirano`, `izvedeno`, `rir_korigovano`, `prenet` |
| `week_kind` | `test`, `trening`, `lakat_deload`, `deload`, `retest` |
| `day_type` | `upper`, `noge`, `odmor`, `test` |
| `day_status` | `planiran`, `delimicno`, `zavrsen`, `preskocen` |
| `elbow_phase` | `L0`, `L1`, `L2`, `L3`, `L4` |
| `dips_phase` | `P0`, `P1`, `P2`, `P3`, `P4` |
| `block_kind` | `ravne`, `top_backoff`, `superset`, `kompleks`, `silazne`, `piramida_silazna`, `piramida_puna`, `lestvica`, `emom`, `talas`, `tempo`, `myo`, `jr`, `ladder`, `kruzni`, `active_rest`, `abs`, `hiit`, `tekst`, `test`, `th_bh` (serija u delovima sa izdržajem TH/BH, Zimski MAXXING), `penalty` (silazne serije + opciona kaznena serija posle sečenja) |
| `rest_kind` | `fiksna`, `do`, `minimalna`, `emom`, `po_ponavljanju`, `active_rest`, `nema` |
| `plan_version_reason` | `inicijalno`, `promena_faze` |
| `pain_moment` | `tokom`, `sutradan` |
| `arm` | `levi`, `desni` |
| `elbow_side` | `spolja`, `unutra` |
| `phase_kind` | `L`, `P` |
| `phase_decision_kind` | `napred`, `ponovi`, `nazad` |
| `audit_event` | vidi TECH.md §6.8 |

---

## 3. Tabele

### 3.1 Better Auth (generiše `@better-auth/cli generate`)
Kolone se ne pišu ručno. Šema se generiše iz konfiguracije (TECH.md §6.1) i commituje u `src/lib/db/schema/auth.ts`. Očekivani sadržaj:

| Tabela | Ključne kolone |
|---|---|
| `user` | `id` text PK, `name`, `email` unique (placeholder `<username>@local.invalid`), `email_verified`, `image`, `username` unique, `display_username`, `two_factor_enabled` bool, `created_at`, `updated_at` |
| `session` | `id`, `user_id` FK, `token` unique, `expires_at`, `ip_address`, `user_agent`, `created_at`, `updated_at` (aktivne sesije su i u Redis `secondaryStorage`) |
| `account` | `id`, `user_id` FK, `account_id`, `provider_id` (`credential`), `password` (Argon2id hash), `created_at`, `updated_at` |
| `verification` | `id`, `identifier`, `value`, `expires_at` |
| `two_factor` | `id`, `user_id` FK, `secret` (šifrovan), `backup_codes` (šifrovano) |

### 3.2 Bezbednost

**`login_lockout`**: brojač neuspelih pokušaja (TECH.md §6.2).

| Kolona | Tip | Ograničenja |
|---|---|---|
| `username_key` | text | **PK**, normalizovan (lowercase, trim). Postoji i za nepostojeće naloge |
| `failed_count` | int | not null, default 0 |
| `lockouts` | int | not null, default 0 (za eksponencijalno vreme) |
| `locked_until` | timestamptz | null |
| `last_failed_at` | timestamptz | null |
| `updated_at` | timestamptz | not null, default now() |

**`audit_log`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `user_id` | text | FK → user, **null** (neuspeli login nepostojećeg korisnika), `ON DELETE SET NULL` |
| `event` | `audit_event` | not null |
| `username_key` | text | null |
| `ip` | inet | null |
| `user_agent` | text | null, ≤ 512 |
| `metadata` | jsonb | not null, default `{}`, bez tajni |
| `created_at` | timestamptz | not null, default now() |

Indeksi: `(user_id, created_at desc)`, `(event, created_at desc)`, `(created_at)` za retenciju.

### 3.3 Podešavanja

**`user_settings`** (1:1 sa `user`)

| Kolona | Tip | Ograničenja / default |
|---|---|---|
| `user_id` | text | **PK**, FK → user |
| `schedule` | jsonb | not null, default `{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"noge","sub":"upper","ned":"odmor"}`. Vrednosti `upper` / `noge` / `odmor`, validacija Zod-om (2–4 upper, 1–2 noge) |
| `rehab_enabled` | bool | default true |
| `rehab_text` | text | default `'Rehab podlaktice'` |
| `prehab_enabled` | bool | default true |
| `prehab_text` | text | default `'Prehab ramena'` |
| `sound_enabled` | bool | default true |
| `vibration_enabled` | bool | default true |
| `timezone` | text | default `'Europe/Belgrade'` |
| `updated_at` | timestamptz | not null |

**`tolerated_volume`**: trenutni bezbolni volumen (PRD F7.4). Pri generisanju se kopira u `cycle.inputs`.

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `user_id` | text | FK → user |
| `exercise_code` | text | not null, validira se prema katalogu u kodu |
| `reps_per_set` | int | null, check 1–200 |
| `total_per_session` | int | null, check 1–2000 |
| `note` | text | null |
| `updated_at` | timestamptz | not null |

Unique `(user_id, exercise_code)`. Check: bar jedno od `reps_per_set`, `total_per_session` nije null.

### 3.4 Ciklus i maxevi

**`cycle`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `user_id` | text | FK → user, not null |
| `goal` | `goal` | not null |
| `template` | `template_id` | not null (izvodi se iz `goal`, čuva se radi istorije) |
| `elbow_mode` | bool | not null. **Ne menja se posle kreiranja** (PRD F7.1) |
| `status` | `cycle_status` | not null, default `testiranje` |
| `start_date` | date | not null (prvi dan test nedelje) |
| `end_date` | date | null, popunjava se pri generisanju (poslednji dan retesta) |
| `training_weeks` | smallint | not null (6 / 7 / 6) |
| `schedule_snapshot` | jsonb | not null, kopija `user_settings.schedule` |
| `inputs` | jsonb | not null, default `{}`: tolerisano, guma, startne faze, `next_goal` za retest |
| `start_elbow_phase` | `elbow_phase` | null (null ako nije lakat) |
| `start_dips_phase` | `dips_phase` | null |
| `engine_version` | text | null dok se ne generiše |
| `previous_cycle_id` | uuid | FK → cycle, null |
| `maxes_locked_at` | timestamptz | null |
| `created_at` / `completed_at` | timestamptz | |

- **Jedan aktivan ciklus:** `CREATE UNIQUE INDEX cycle_one_active ON cycle(user_id) WHERE status NOT IN ('zavrsen','prekinut');`
- Check: `elbow_mode = (start_elbow_phase IS NOT NULL)`.

**`test_result`**: rezultati test nedelje i retesta, plus efektivni maxevi za računanje.

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `cycle_id` | uuid | FK → cycle, cascade |
| `kind` | `test_kind` | not null |
| `test_code` | `test_code` | not null |
| `raw_value` | int | null (null = nije testirano), check 0–500 |
| `effective_value` | int | not null, vrednost koju engine koristi (posle +2 RIR, izvođenja, prenosa) |
| `source` | `max_source` | not null |
| `band` | text | null, oznaka gume (PRD F2.4) |
| `plan_day_id` | uuid | FK → plan_day, null (test dan na kom je urađeno) |
| `tested_on` | date | null |
| `updated_at` | timestamptz | not null |

Unique `(cycle_id, kind, test_code)`. Posle `cycle.maxes_locked_at` red `pocetni` je samo za čitanje (provera u servisu). Pri prelasku u novi ciklus se `retest` redovi kopiraju kao `pocetni` sa `source = 'prenet'`.

### 3.5 Plan (snapshot)

**`plan_version`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `cycle_id` | uuid | FK → cycle, cascade |
| `version` | int | not null, unique `(cycle_id, version)` |
| `reason` | `plan_version_reason` | not null |
| `from_date` | date | not null (od kog dana važi) |
| `engine_version` | text | not null |
| `inputs_hash` | text | not null (SHA-256) |
| `phase_decision_id` | uuid | FK → phase_decision, null |
| `created_at` | timestamptz | not null |

**`plan_day`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `cycle_id` | uuid | FK → cycle, cascade |
| `plan_version_id` | uuid | FK → plan_version |
| `date` | date | not null |
| `week_index` | smallint | not null (0 = test, 1… kalendarske nedelje ciklusa) |
| `week_kind` | `week_kind` | not null |
| `template_week` | smallint | null (nedelja šablona, npr. 2–7 Letnji; ponavlja se posle lakat deloada) |
| `template_day` | smallint | null (dan šablona koji je mapiran na ovaj slot) |
| `day_type` | `day_type` | not null |
| `title` | text | not null (npr. "Teški dan", "Noge + HIIT") |
| `elbow_phase` | `elbow_phase` | null |
| `dips_phase` | `dips_phase` | null |
| `status` | `day_status` | not null, default `planiran` |
| `completed_at` | timestamptz | null |
| `superseded_at` | timestamptz | null (zamenjen novom verzijom) |
| `notes` | text | null |

- `CREATE UNIQUE INDEX plan_day_current ON plan_day(cycle_id, date) WHERE superseded_at IS NULL;`
- Indeks `(cycle_id, week_index)`.

**`plan_block`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `plan_day_id` | uuid | FK → plan_day, cascade |
| `position` | smallint | not null, unique `(plan_day_id, position)` |
| `kind` | `block_kind` | not null |
| `label` | text | null (npr. "Superset ×6") |
| `sets` | smallint | null (serije / krugovi / runde) |
| `rest_kind` | `rest_kind` | not null |
| `rest_sec` | int | null (`fiksna`, `do`) |
| `rest_per_rep_sec` | smallint | null (`po_ponavljanju`, npr. 5) |
| `emom_interval_sec` | smallint | null |
| `text` | text | null (`tekst`, `active_rest`, opis ABS/HIIT nivoa) |
| `meta` | jsonb | not null, default `{}` (npr. tempo, ABS nivo, "izostavljeno zbog rasporeda") |

**`plan_item`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `plan_block_id` | uuid | FK → plan_block, cascade |
| `position` | smallint | not null, unique `(plan_block_id, position)` |
| `exercise_code` | text | not null (katalog u kodu) |
| `base_code` | `test_code` | null (null za fiksne/vremenske stavke) |
| `base_value` | int | null (max koji je korišćen, radi prikaza formule) |
| `pct` | numeric(4,2) | null (posle plafona, npr. 0.60) |
| `planned_pct` | numeric(4,2) | null (iz šablona, pre plafona) |
| `reps` | int | null (ravne serije: isti broj u svakoj seriji) |
| `reps_scheme` | int[] | null (silazne, piramide, lestvice, top + back-off, myo: broj po seriji/stepeniku) |
| `duration_sec` | int | null (wall sit, zadržaji, HIIT interval) |
| `per_leg` | bool | not null, default false |
| `band` | text | null |
| `substituted_from` | text | null (originalna vežba pre zamene 13.5 / P faze) |
| `note` | text | null |

Check: tačno jedno od `reps`, `reps_scheme`, `duration_sec` nije null.

### 3.6 Izvršenje

**`set_log`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `plan_item_id` | uuid | FK → plan_item, cascade |
| `set_index` | smallint | not null (0-based; za piramide = stepenik) |
| `target_reps` | int | null (kopija za istoriju) |
| `actual_reps` | int | null, check 0–999 (null = čekirano bez promene → target) |
| `actual_duration_sec` | int | null |
| `done` | bool | not null, default true |
| `client_id` | uuid | not null, **unique** (idempotencija offline sync-a) |
| `client_updated_at` | timestamptz | not null (last-write-wins) |
| `created_at` / `updated_at` | timestamptz | not null |

Unique `(plan_item_id, set_index)`. Upsert: `ON CONFLICT (plan_item_id, set_index) DO UPDATE ... WHERE excluded.client_updated_at > set_log.client_updated_at`.

### 3.7 Lakat režim

**`pain_log`**

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `user_id` | text | FK → user |
| `cycle_id` | uuid | FK → cycle, cascade |
| `plan_day_id` | uuid | FK → plan_day, not null (trening na koji se odnosi) |
| `moment` | `pain_moment` | not null |
| `arm` | `arm` | not null |
| `side` | `elbow_side` | not null |
| `score` | smallint | not null, check 0–10 |
| `exercise_code` | text | null |
| `note` | text | null |
| `client_id` | uuid | not null, unique |
| `client_updated_at` | timestamptz | not null |
| `logged_at` | timestamptz | not null |

Unique `(plan_day_id, moment, arm, side)`. Jedan trening ima do 8 unosa (2 momenta × 2 ruke × 2 strane). Indeks `(cycle_id, logged_at)`.

**`phase_decision`**: predlozi i potvrde promene faze (PRD F7.8–F7.9).

| Kolona | Tip | Ograničenja |
|---|---|---|
| `id` | uuid | PK |
| `cycle_id` | uuid | FK → cycle, cascade |
| `phase_kind` | `phase_kind` | not null |
| `from_phase` | text | not null (`L0`–`L4` / `P0`–`P4`, check po `phase_kind`) |
| `to_phase` | text | not null |
| `decision` | `phase_decision_kind` | not null |
| `evidence` | jsonb | not null (id-jevi `pain_log` unosa, najgori skorovi) |
| `proposed_at` | timestamptz | not null |
| `confirmed_at` | timestamptz | null |
| `dismissed_at` | timestamptz | null |
| `effective_from` | date | null (prvi preračunati dan) |

- Najviše jedan otvoren predlog po vrsti: `UNIQUE (cycle_id, phase_kind) WHERE confirmed_at IS NULL AND dismissed_at IS NULL`.
- **Trenutna faza** = `to_phase` poslednje potvrđene odluke te vrste, inače `cycle.start_*_phase`.

---

## 4. ER dijagram

```mermaid
erDiagram
  user ||--|| user_settings : ima
  user ||--o{ session : ima
  user ||--o{ account : ima
  user ||--o| two_factor : ima
  user ||--o{ tolerated_volume : ima
  user ||--o{ audit_log : generise
  user ||--o{ cycle : ima
  cycle ||--o| cycle : "previous_cycle_id"
  cycle ||--o{ test_result : ima
  cycle ||--o{ plan_version : ima
  cycle ||--o{ plan_day : ima
  plan_version ||--o{ plan_day : kreira
  plan_day ||--o{ plan_block : sadrzi
  plan_block ||--o{ plan_item : sadrzi
  plan_item ||--o{ set_log : beleži
  cycle ||--o{ pain_log : ima
  plan_day ||--o{ pain_log : "odnosi se na"
  cycle ||--o{ phase_decision : ima
  phase_decision ||--o| plan_version : pokrece
```

---

## 5. Ključni tokovi i upiti

### 5.1 "Danas" (`GET /api/today`)
```sql
SELECT d.*, b.*, i.*, s.*
FROM cycle c
JOIN plan_day d   ON d.cycle_id = c.id AND d.superseded_at IS NULL
LEFT JOIN plan_block b ON b.plan_day_id = d.id
LEFT JOIN plan_item  i ON i.plan_block_id = b.id
LEFT JOIN set_log    s ON s.plan_item_id = i.id
WHERE c.user_id = $user
  AND c.status NOT IN ('zavrsen','prekinut')
  AND d.date IN ($danas, $sutra)      -- Europe/Belgrade
ORDER BY d.date, b.position, i.position, s.set_index;
```
Plan se samo čita. Ništa se ne računa (PRD F4).

### 5.2 Preračun posle potvrde faze (jedna transakcija)
1. `UPDATE phase_decision SET confirmed_at = now(), effective_from = $from`.
2. `$from` = najraniji `plan_day.date >= danas` (tekući) sa `status = 'planiran'` i bez `set_log` redova.
3. `INSERT plan_version (version = max+1, reason = 'promena_faze', from_date = $from, phase_decision_id)`.
4. `UPDATE plan_day SET superseded_at = now() WHERE cycle_id = $c AND date >= $from AND superseded_at IS NULL`.
5. `INSERT` novih `plan_day` / `plan_block` / `plan_item` iz `recomputeFrom`.
6. `UPDATE cycle SET end_date = …` (lakat deload može da pomeri kraj).
7. `audit_log`: `faza_potvrdjena`.

Prošli dani, `set_log` i `pain_log` se ne diraju. Zamenjeni dani ostaju za istoriju (vidljivi u "Istorija → verzije plana").

### 5.3 Zaključavanje maxeva → generisanje
`test_result` (`pocetni`) → `resolveMaxes` → `generateCycle` → u transakciji:
- dopuna `plan_version` v1 (`inicijalno`): ažuriraju se `engine_version` i `inputs_hash`,
- svi dani od prvog dana posle test nedelje do kraja retesta (u v1),
- `cycle.status = 'trening'`, `maxes_locked_at`, `engine_version`, `end_date`.

Dani test nedelje se upisuju već pri kreiranju ciklusa (`week_kind = 'test'`, `plan_version` v1 se pravi tada, a generisanje dodaje ostatak u istu verziju).

### 5.4 Prelazi statusa ciklusa
`testiranje` → (zaključaj maxeve) → `trening` → (prvi deload dan) → `deload` → (prvi retest dan) → `retest` → (zaključaj nove maxeve) → `zavrsen` + novi ciklus. Prelazi `trening → deload → retest` se izvode iz datuma pri čitanju ("Danas") i upisuju se lenjo. `prekinut` je ručna akcija.

---

## 6. Migracije i seed

- Šema u `src/lib/db/schema/{auth,security,settings,cycle,plan,log,elbow}.ts`. `pnpm db:generate` pravi SQL u `drizzle/`, a `pnpm db:migrate` ga primenjuje (TECH.md §10). Migracije se commituju i ne menjaju se posle primene.
- Parcijalni unique indeksi i check ograničenja idu kroz Drizzle (`uniqueIndex().where(...)`, `check()`). Gde Drizzle ne podržava, ide ručna SQL migracija.
- `pnpm db:seed`: kreira korisnika (Better Auth API), `user_settings` sa default rasporedom. Idempotentno: ako korisnik postoji, ne radi ništa.

## 7. Retencija i backup

| Podatak | Retencija |
|---|---|
| `audit_log` | 12 meseci (mesečno brisanje starijih kroz cron rutu ili GitHub Action) |
| `login_lockout` | redovi bez neuspeha 30 dana se brišu istim poslom |
| Zamenjeni `plan_day` (`superseded_at`) | trajno (istorija verzija) |
| Ciklusi, logovi, testovi | trajno |

Backup: Neon PITR + noćni šifrovani `pg_dump` + JSON izvoz iz aplikacije (TECH.md §6.9).

## 8. Procena veličine
Jedan ciklus ima ~70 dana × ~6 blokova × ~3 stavke ≈ 1.300 `plan_item` redova i ~4.000 `set_log` redova. Ni posle više godina ne prelazi nekoliko desetina MB, pa je Neon free tier dovoljan.
