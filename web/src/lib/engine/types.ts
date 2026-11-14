// Tipovi engine-a. Enum vrednosti su iste kao Postgres enum-i (DB.md §2);
// engine ih ne uvozi iz `lib/db`, jer je čist TypeScript bez I/O.

// ---------------------------------------------------------------------------
// Enum-i (DB.md §2)
// ---------------------------------------------------------------------------

export const TEST_CODES = [
  "AZ",
  "Z",
  "Zs",
  "N",
  "Ns",
  "A",
  "P",
  "Ps",
  "S",
  "B",
  "BUR",
  "BEEP_Z",
  "BEEP_S",
  "BEEP_P",
  "P_GUMA",
] as const
export type TestCode = (typeof TEST_CODES)[number]

export const GOALS = ["max", "izdrzljivost", "izgled"] as const
export type Goal = (typeof GOALS)[number]

export const TEMPLATE_IDS = ["zimski", "beast", "letnji"] as const
export type TemplateId = (typeof TEMPLATE_IDS)[number]

export const MAX_SOURCES = [
  "testirano",
  "izvedeno",
  "rir_korigovano",
  "prenet",
] as const
export type MaxSource = (typeof MAX_SOURCES)[number]

export const ELBOW_PHASES = ["L0", "L1", "L2", "L3", "L4"] as const
export type ElbowPhase = (typeof ELBOW_PHASES)[number]

export const DIPS_PHASES = ["P0", "P1", "P2", "P3", "P4"] as const
export type DipsPhase = (typeof DIPS_PHASES)[number]

export const BLOCK_KINDS = [
  "ravne",
  "top_backoff",
  "superset",
  "kompleks",
  "silazne",
  "piramida_silazna",
  "piramida_puna",
  "lestvica",
  "emom",
  "talas",
  "tempo",
  "myo",
  "jr",
  "ladder",
  "kruzni",
  "active_rest",
  "abs",
  "hiit",
  "tekst",
  "test",
  // Zimski MAXXING (D69-engine): delovi serije sa izdržajem (TH/BH) i penalty serije.
  "th_bh",
  "penalty",
] as const
export type BlockKind = (typeof BLOCK_KINDS)[number]

export const REST_KINDS = [
  "fiksna",
  "do",
  "minimalna",
  "emom",
  "po_ponavljanju",
  "active_rest",
  "nema",
] as const
export type RestKind = (typeof REST_KINDS)[number]

export const WEEK_KINDS = [
  "test",
  "trening",
  "lakat_deload",
  "deload",
  "retest",
] as const
export type WeekKind = (typeof WEEK_KINDS)[number]

export const DAY_TYPES = ["upper", "noge", "odmor", "test"] as const
export type DayType = (typeof DAY_TYPES)[number]

/** Uloga šablonskog dana (TECH §4.3). */
export const DAY_ROLES = ["upper", "noge"] as const
export type DayRole = (typeof DAY_ROLES)[number]

/** Obrazac pokreta (Sistem 12.1). `core` = stomak, HIIT i burpi (van V/I/F vuče, potiska i nogu). */
export const PATTERNS = ["vuca", "potisak", "noge", "core"] as const
export type Pattern = (typeof PATTERNS)[number]

/**
 * Raspored nedelje (isti oblik kao `Schedule` u `lib/db/schema/enums.ts`, `cycle.schedule_snapshot`).
 * Engine ga ne uvozi iz `lib/db`, jer je čist TypeScript bez I/O.
 */
export const SCHEDULE_DAYS = [
  "pon",
  "uto",
  "sre",
  "cet",
  "pet",
  "sub",
  "ned",
] as const
export type ScheduleDay = (typeof SCHEDULE_DAYS)[number]
export const SCHEDULE_SLOTS = ["upper", "noge", "odmor"] as const
export type ScheduleSlot = (typeof SCHEDULE_SLOTS)[number]
export type Schedule = Record<ScheduleDay, ScheduleSlot>

/** Protokol testa (Sistem 2.1, 2.3): 1 × MAX, MAX za 60s, beep (EMOM +1 po intervalu). */
export const TEST_PROTOCOLS = ["max", "max_60s", "beep"] as const
export type TestProtocol = (typeof TEST_PROTOCOLS)[number]

// ---------------------------------------------------------------------------
// Katalog vežbi (kodovi; definicije su u `exercises.ts`)
// ---------------------------------------------------------------------------

export const EXERCISE_CODES = [
  // vuča (Sistem 3, 12.1)
  "zgib",
  "neutralni_zgib",
  "siroki_neutralni_zgib",
  "chin_up",
  "apsolutni_zgib",
  "australijski_zgib",
  "australijski_chin_up",
  // porodica propadanja (Sistem 13.6)
  "propadanje",
  "propadanje_na_sipci",
  "bench_dips",
  "skullcrusher",
  // sklek varijante
  "sklek",
  "incline_sklek",
  "decline_sklek",
  "pike_sklek",
  "uski_sklek",
  "uski_incline_sklek",
  // pred-vežbe za propadanje P0–P3 (Sistem 13.6)
  "zadrzaj_gore_propadanje",
  "zadrzaj_pola_puta_propadanje",
  "ekstenzija_tricepsa_guma",
  "negativ_propadanje",
  "propadanje_guma",
  // burpi (BUR)
  "burpi",
  "burpi_sa_sklekom",
  "polu_burpi",
  "polu_burpi_bez_skleka",
  // noge (B)
  "bugarski_cucanj",
  "cucanj",
  "skok_cucanj",
  "zakorak",
  "iskorak",
  "skok_iskorak",
  "glute_bridge",
  "glute_bridge_1n",
  "glute_lever",
  "hamstring_lever",
  "hamstring_lever_1n",
  "wall_sit",
  // ABS (PRD F8.1)
  "crunch",
  "reverse_crunch",
  "plank_podlaktice",
  "bocni_plank",
  "dead_bug",
  "hollow_hold",
  "russian_twist",
  "podizanje_nogu_lezeci",
  "podizanje_nogu_vis",
  "toes_to_bar",
  // HIIT (PRD F8.1)
  "jumping_jacks",
  "high_knees",
  "mountain_climbers",
  "skater",
  // tekstualne stavke (PRD F3.5, F9; Sistem 9.2)
  "rehab_podlaktice",
  "prehab_ramena",
  "mobilnost",
] as const
export type ExerciseCode = (typeof EXERCISE_CODES)[number]

/** Porodica vežbi: grupe na koje deluju zamene (Sistem 13.5, 13.6). */
export const EXERCISE_FAMILIES = [
  "zgib",
  "australijski",
  "propadanje",
  "sklek",
  "p_prevezba",
  "burpi",
  "noge",
  "abs",
  "hiit",
  "tekst",
] as const
export type ExerciseFamily = (typeof EXERCISE_FAMILIES)[number]

/** Hvat (bitno za zamene iz Sistema 13.5). */
export const GRIPS = ["chin", "pronacija", "siroki", "neutralni"] as const
export type Grip = (typeof GRIPS)[number]

/** Podrazumevana jedinica doziranja vežbe. */
export type DoseUnit = "reps" | "sec" | "tekst"

// ---------------------------------------------------------------------------
// Šabloni (TECH §4.3)
// ---------------------------------------------------------------------------

/** Procenat maxa kao razlomak: 0.05 … 1.05 (korak 0.05, osim izvedenih). */
export type Pct = number

/**
 * Jedna vežba u bloku. Doziranje je tačno jedno od: `pct`, `max`, `fixedReps`,
 * `durationSec`. Izuzetak: u piramidama, lestvicama i JR/ladder blokovima šema
 * dolazi iz vrha bloka, pa stavka ne mora imati doziranje.
 */
export interface ItemSpec {
  exercise: ExerciseCode
  /** Override baze (npr. "Zs" za top seriju, "Z" za N u Beast-u). */
  base?: TestCode
  /** ⌈pct × MAX⌉ */
  pct?: Pct
  /** "× MAX": cilj je trenutni max baze (pct = 1). */
  max?: boolean
  /** Fiksan broj ponavljanja (npr. AZ 1 u talasu). */
  fixedReps?: number
  /** Vreme (wall sit, zadržaji, plank). */
  durationSec?: number
  /** "/n" = po nozi; podrazumevano iz kataloga. */
  perLeg?: boolean
  /** Samo za šeme (piramide/lestvice): množi svaki stepenik, ceil (npr. Šir. N = pola skleka). */
  schemeFactor?: number
  note?: string
  /** Lakat zamena (Sistem 13.5, 13.6): originalna vežba (→ `GeneratedItem.substitutedFrom`). */
  substitutedFrom?: ExerciseCode
  /** Lakat zamena: množi procenat stavke, i iz šablona i iz grupe talasa (P0: % × 0.8 od S). */
  pctFactor?: number
}

/**
 * Pauza u šablonu. `sec`–`maxSec` je opseg ("120–150s").
 * `auto` = pravilo iz Sistema 5 (`rest.ts`, `defaultRest`).
 */
export type RestSpec =
  | { kind: "fiksna"; sec: number; maxSec?: number }
  | { kind: "do"; sec: number; maxSec?: number }
  | { kind: "minimalna" }
  | { kind: "emom" }
  | { kind: "po_ponavljanju"; perRepSec: number; extraSec?: number }
  | { kind: "active_rest"; sec?: number; text?: string }
  | { kind: "nema" }
  | { kind: "auto" }

/**
 * Vrh piramide, lestvice ili JR/ladder serije (Sistem 4D, 4G; PRD 3.2):
 * - `pct`: vrh = ⌈pct × MAX⌉,
 * - `volumeX`: ukupni zbir ≈ volumeX × MAX (najbliži zbir),
 * - `sumPct`: najveći n za koji je zbir ≤ ⌈sumPct × MAX⌉ (JR/ladder),
 * - `fixed`: zadat vrh.
 * `plus` = dodatni stepenici na vrhu (+1 nedeljno), `repeatPeak` = vrh 2× (puna piramida, "pola koraka").
 * `base` je podrazumevano baza prve stavke bloka.
 */
export type PeakSpec =
  | { pct: Pct; base?: TestCode; plus?: number; repeatPeak?: boolean }
  | { volumeX: number; base?: TestCode; plus?: number; repeatPeak?: boolean }
  | { sumPct: Pct; base?: TestCode; plus?: number; repeatPeak?: boolean }
  | { fixed: number; plus?: number; repeatPeak?: boolean }

/** Cilj lestvice: vrh (PeakSpec) ili "do otkaza" (AZ 1, 2, 3… dok ne staneš). */
export type LadderTarget = PeakSpec | { toFailure: true }

export type TempoCode = "30X0" | "20X0"

/** Izdržaj između delova serije (Zimski MAXXING): TH = top hold (gore), BH = bottom hold (dole). */
export type HoldCode = "TH" | "BH"

/** Oblik serije JR/ladder bloka: lestvica 1…n ili puna piramida 1…n…1 (MAXXING "1-N-N-1"). */
export type SeriesShape = "lestvica" | "piramida"

interface BlockSpecBase {
  /** Natpis za prikaz; podrazumevano se pravi iz tipa bloka. */
  label?: string
  /** Dodatni podaci koji se prepisuju u `plan_block.meta`. */
  meta?: Record<string, unknown>
}

export type BlockSpec =
  | (BlockSpecBase & {
      kind: "ravne"
      sets: number
      item: ItemSpec
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "top_backoff"
      top: ItemSpec
      backoff: Pct[]
      /** Baza back-off serija; podrazumevano baza vežbe iz kataloga. */
      backoffBase?: TestCode
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "superset" | "kompleks"
      sets: number
      items: ItemSpec[]
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "silazne"
      /** Gornji (nominalni) procenat. */
      from: Pct
      /** Donji procenat: od njega se gradi (Sistem 1.3). */
      to: Pct
      /** Korak u procentima; podrazumevano 0.05. */
      stepPct?: Pct
      /** Broj serija; podrazumevano (from − to) / step + 1. */
      sets?: number
      item: ItemSpec
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "piramida_silazna" | "piramida_puna"
      peak: PeakSpec
      items: ItemSpec[]
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "lestvica"
      target: LadderTarget
      step?: 1 | 2
      items: ItemSpec[]
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "emom"
      intervalSec: number
      rounds: number
      items: ItemSpec[]
      /**
       * Opadajuća ponavljanja po krugovima (Zimski MAXXING kružni EMOM): pomeraj procenta
       * stavke po krugu (npr. [0, −0.05, −0.10, −0.15, −0.20]), dužina = `rounds`.
       */
      roundOffsets?: Pct[]
    })
  | (BlockSpecBase & {
      kind: "talas"
      /** Broj serija po grupi, npr. [5, 4, 3, 2, 1]. */
      groups: number[]
      /** Procenat po grupi, npr. [0.2, 0.3, 0.4, 0.5, 0.6]. */
      pcts: Pct[]
      /** Stavke bez doziranja dobijaju procenat grupe; fiksne (AZ 1) ostaju. */
      items: ItemSpec[]
      rest: {
        perRepSec: number
        /** Dodatak po grupi (sekunde), broj ili niz po grupi. */
        extraSec?: number | number[]
      }
    })
  | (BlockSpecBase & {
      kind: "tempo"
      tempo: TempoCode
      sets: number
      item: ItemSpec
      rest: RestSpec
    })
  | (BlockSpecBase & {
      kind: "myo"
      pcts: Pct[]
      tail: number[]
      item: ItemSpec
      /** Pauza posle myo serije; podrazumevano Sistem 5 (`auto`). */
      rest?: RestSpec
    })
  | (BlockSpecBase & {
      kind: "jr" | "ladder"
      sets: number
      peak: PeakSpec
      item: ItemSpec
      rest: RestSpec
      /** Podrazumevano lestvica; "piramida" = 1…n…1 (sa `peak.repeatPeak`: 1…n, n…1). */
      shape?: SeriesShape
    })
  | (BlockSpecBase & {
      kind: "kruzni"
      rounds: number
      items: ItemSpec[]
      rest?: RestSpec
    })
  | (BlockSpecBase & {
      kind: "active_rest"
      text: string
      exercise?: ExerciseCode
      scheme?: number[]
      windowSec?: number
    })
  | (BlockSpecBase & {
      kind: "abs" | "hiit"
      level: number
      /** Placeholder (`meta.placeholder === true`, `items: []`): 0, broj krugova bira biblioteka. */
      rounds: number
      /** Prazno samo u placeholderu (D17-engine); popunjava ga `abs-hiit.ts`. */
      items: ItemSpec[]
      /** HIIT: rad/odmor u sekundama (npr. 30/30). */
      workSec?: number
      restSec?: number
      rest?: RestSpec
    })
  | (BlockSpecBase & {
      kind: "tekst"
      text: string
      exercise?: ExerciseCode
    })
  | (BlockSpecBase & {
      /**
       * Serija iz delova sa izdržajem između (Zimski MAXXING `4 + 5s TH + 3 + 5s TH + 2`).
       * Delovi su silazni, grade se odozdo (Sistem 1.3) od `to` do `from`; broj delova se
       * ne menja sa V (V menja broj serija).
       */
      kind: "th_bh"
      sets: number
      hold: HoldCode
      holdSec: number
      from: Pct
      to: Pct
      stepPct?: Pct
      /** Broj delova; podrazumevano (from − to) / step + 1. */
      parts?: number
      item: ItemSpec
      rest: RestSpec
    })
  | (BlockSpecBase & {
      /**
       * Penalty serije (Zimski MAXXING): silazne serije iznad maxa, građene odozdo (Sistem 1.3);
       * svako sečenje serije = jedna kaznena serija `penalty` (odmah), pa nastavak serije.
       */
      kind: "penalty"
      from: Pct
      to: Pct
      stepPct?: Pct
      sets?: number
      item: ItemSpec
      penalty: ItemSpec
      rest: RestSpec
    })
  | (BlockSpecBase & {
      /** Jedan test test nedelje / retesta (Sistem 2; D18-engine): blok bez stavki. */
      kind: "test"
      test: TestCode
      exercise: ExerciseCode
      protocol: TestProtocol
      /** Beep: interval EMOM-a (Z 60s, S 30s, P 45s, Sistem 2.3). */
      intervalSec?: number
      /** Sa zastajanjem (Zs, Ns, Ps). */
      paused?: boolean
      perLeg?: boolean
      /** Lakat: do tehničkog otkaza sa `rir` ponavljanja u rezervi (upisuje se rezultat, engine dodaje `rir`). */
      rir?: number
      /** Uputstvo (PRD F2.1). */
      text: string
    })

export interface TemplateDay {
  role: DayRole
  /** Redosled važnosti upper dana pri mapiranju na raspored (PRD F3.4). */
  priority: number
  /** Dan sa najtežim hvatom (AZ, top ≥ 80%, MAX, myo) ide samo na slot 1. */
  heavyGrip: boolean
  /** Redni broj dana u nedelji šablona (1–6). */
  day: number
  title: string
  blocks: BlockSpec[]
}

export interface TemplateWeek {
  index: number
  phase: string
  rounding: "ceil"
  days: TemplateDay[]
}

/** Dan test nedelje ili retesta (Sistem 2.2, 9.5; PRD F2.1, F2.6). */
export interface TestDaySpec {
  /** 1–7 (normalna varijanta: dan test nedelje; lakat varijanta: pon = 1 … ned = 7). */
  day: number
  /** Samo lakat varijanta: dan rasporeda na koji je test vezan. */
  weekday?: ScheduleDay
  dayType: "test" | "odmor"
  title: string
  tests: TestCode[]
  /** Jedan `test` blok po testu; dan odmora ima jedan `tekst` blok ili nijedan. */
  blocks: BlockSpec[]
}

// ---------------------------------------------------------------------------
// Maxevi
// ---------------------------------------------------------------------------

export interface EffectiveMax {
  code: TestCode
  value: number
  source: MaxSource
  /** Upisani rezultat (null ako je izveden). */
  raw: number | null
  /** Oznaka gume (PRD F2.4), nasleđuje se i na izvedene baze. */
  band: string | null
  /** Za izvedene: iz koje baze i kojim faktorom. */
  derivedFrom?: TestCode
  factor?: number
}

export type MaxTable = Partial<Record<TestCode, EffectiveMax>>

// ---------------------------------------------------------------------------
// Izlaz (snapshot): 1:1 sa `plan_day` / `plan_block` / `plan_item` (DB.md §3.5)
// ---------------------------------------------------------------------------

/** Formula jedne serije u šemi (za prikaz F4.4 kad serije nemaju isti % ili bazu). */
export interface SetFormula {
  base: TestCode
  baseValue: number
  pct: Pct
  plannedPct: Pct
}

export interface GeneratedItem {
  position: number
  exerciseCode: ExerciseCode
  baseCode: TestCode | null
  baseValue: number | null
  /** Posle plafona (korak 6) i zamene (korak 10). */
  pct: Pct | null
  /** Iz šablona, pre plafona. */
  plannedPct: Pct | null
  /** Tačno jedno od `reps`, `repsScheme`, `durationSec` nije null. */
  reps: number | null
  repsScheme: number[] | null
  durationSec: number | null
  perLeg: boolean
  band: string | null
  substitutedFrom: ExerciseCode | null
  note: string | null
}

/** `plan_block.meta` (jsonb). Ključevi su opcioni; nepoznati se prenose iz šablona. */
export interface BlockMeta {
  [key: string]: unknown
  /** Gornja granica opsega pauze ("120–150s"). */
  restMaxSec?: number
  /** Talas: dodatak na pauzu po ponavljanju. */
  restExtraSec?: number | number[]
  /** Talas: pauza po grupi (max), izračunata. */
  groupRestSec?: number[]
  groups?: number[]
  tempo?: TempoCode
  myoTail?: number[]
  /** Silazne: parametri gradnje odozdo (Sistem 1.3). */
  descending?: {
    pTop: Pct
    pBottom: Pct
    stepPct: Pct
    stepReps: number
    /** Plafon spustio gornji procenat: serije su najviše ovoliko (⌈pTop × MAX⌉). */
    capReps?: number
  }
  /** Vrh piramide/lestvice i kako je dobijen. */
  peak?: {
    value: number
    source: "pct" | "volumeX" | "sumPct" | "fixed" | "toFailure"
    target?: number
    plus?: number
    step?: 1 | 2
    repeatPeak?: boolean
    /** Oblik šeme (JR/ladder piramida: "puna"); izostavljeno = podrazumevani oblik bloka. */
    shape?: "silazna" | "puna" | "lestvica"
  }
  /** th_bh: izdržaj između delova serije (delovi su `repsScheme` stavke). */
  holds?: { code: HoldCode; sec: number; position: "gore" | "dole" }
  /** penalty: koja stavka je kaznena serija i kada se radi. */
  penalty?: { position: number; trigger: "secenje" }
  /** EMOM po krugovima: pomeraj procenta po krugu. */
  roundOffsets?: Pct[]
  /** Formule po seriji za stavke sa šemom (ključ = `position` stavke). */
  setFormulas?: Record<string, SetFormula[]>
  /** HIIT/ABS nivo i interval. */
  level?: number
  workSec?: number
  exerciseCode?: ExerciseCode
  /** ABS/HIIT placeholder koji popunjava biblioteka (D17-engine). */
  placeholder?: boolean
  /** Test blok (D18-engine). */
  testCode?: TestCode
  protocol?: TestProtocol
  beepIntervalSec?: number
  paused?: boolean
  perLeg?: boolean
  rir?: number
  /** Prethodni efektivni max (retest), za prikaz. */
  previous?: number | null
  band?: string | null
}

export interface GeneratedBlock {
  position: number
  kind: BlockKind
  label: string | null
  /** Serije / krugovi / runde. */
  sets: number | null
  restKind: RestKind
  restSec: number | null
  restPerRepSec: number | null
  emomIntervalSec: number | null
  text: string | null
  meta: BlockMeta
  items: GeneratedItem[]
}

export interface GeneratedDay {
  /** ISO datum `YYYY-MM-DD` (Europe/Belgrade). */
  date: string
  weekIndex: number
  weekKind: WeekKind
  templateWeek: number | null
  templateDay: number | null
  dayType: DayType
  title: string
  elbowPhase: ElbowPhase | null
  dipsPhase: DipsPhase | null
  notes: string | null
  blocks: GeneratedBlock[]
}

/** Šablonski dan koji raspored te nedelje nije dobio (PRD F3.4: "izostavljeno zbog rasporeda"). */
export interface OmittedDay {
  templateDay: number
  title: string
  role: DayRole
  /** Slot koji je te nedelje dobio drugi dan. */
  slot: number
  weekday: ScheduleDay
  reason: string
}

/** Pregled kalendarske nedelje ciklusa (nije tabela; za prikaz F4.3 i servis). */
export interface GeneratedWeek {
  weekIndex: number
  weekKind: WeekKind
  templateWeek: number | null
  startDate: string
  endDate: string
  omitted: OmittedDay[]
}

export interface GeneratedPlan {
  engineVersion: string
  inputsHash: string
  days: GeneratedDay[]
  /** Poslednji dan retesta (`cycle.end_date`). */
  endDate: string
  /** Broj trening nedelja šablona (`cycle.training_weeks`, bez lakat deload nedelja). */
  trainingWeeks: number
  weeks: GeneratedWeek[]
}
