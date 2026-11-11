// Katalog vežbi: Sistem 3 (baze), 4, 7, 9, 12.1 (obrasci), 13.5–13.6 (zamene), PRD F8 (ABS/HIIT).

import type {
  DoseUnit,
  ExerciseCode,
  ExerciseFamily,
  Grip,
  Pattern,
  TestCode,
} from "./types"

export interface ExerciseDef {
  code: ExerciseCode
  /** Naziv za UI (sr, latinica). */
  name: string
  /** Obrazac (Sistem 12.1); null za tekstualne stavke. */
  pattern: Pattern | null
  family: ExerciseFamily
  /** Podrazumevana baza (Sistem 3); null = fiksno / vreme / tekst. */
  defaultBase: TestCode | null
  /** Hvat, gde je bitan za zamene 13.5. */
  grip: Grip | null
  /** Vis na šipci (PRD F8.4: bez visa pre L3). */
  hang: boolean
  /** Koristi šipku (vis, australijski, propadanje na šipci). */
  bar: boolean
  /** "/n" podrazumevano (Sistem 7: bugarski, zakorak, iskorak…). */
  perLeg: boolean
  unit: DoseUnit
}

type Def = Omit<ExerciseDef, "code">

const pull = (name: string, base: TestCode, grip: Grip, hang = true): Def => ({
  name,
  pattern: "vuca",
  family: hang ? "zgib" : "australijski",
  defaultBase: base,
  grip,
  hang,
  bar: true,
  perLeg: false,
  unit: "reps",
})

const push = (
  name: string,
  base: TestCode | null,
  family: ExerciseFamily,
  unit: DoseUnit = "reps",
  bar = false
): Def => ({
  name,
  pattern: "potisak",
  family,
  defaultBase: base,
  grip: null,
  hang: false,
  bar,
  perLeg: false,
  unit,
})

const legs = (
  name: string,
  perLeg = false,
  base: TestCode | null = "B",
  unit: DoseUnit = "reps"
): Def => ({
  name,
  pattern: "noge",
  family: "noge",
  defaultBase: base,
  grip: null,
  hang: false,
  bar: false,
  perLeg,
  unit,
})

const core = (
  name: string,
  family: ExerciseFamily,
  unit: DoseUnit = "reps",
  base: TestCode | null = null,
  hang = false
): Def => ({
  name,
  pattern: "core",
  family,
  defaultBase: base,
  grip: null,
  hang,
  bar: hang,
  perLeg: false,
  unit,
})

const text = (name: string): Def => ({
  name,
  pattern: null,
  family: "tekst",
  defaultBase: null,
  grip: null,
  hang: false,
  bar: false,
  perLeg: false,
  unit: "tekst",
})

const DEFS: Record<ExerciseCode, Def> = {
  // vuča
  zgib: pull("Zgib", "Z", "pronacija"),
  neutralni_zgib: pull("Neutralni zgib", "N", "neutralni"),
  siroki_neutralni_zgib: pull("Široki neutralni zgib", "N", "siroki"),
  chin_up: pull("Chin-up (podhvat)", "N", "chin"),
  apsolutni_zgib: pull("Apsolutni zgib", "AZ", "pronacija"),
  australijski_zgib: pull("Australijski zgib", "A", "pronacija", false),
  australijski_chin_up: pull("Australijski chin-up", "A", "chin", false),
  // porodica propadanja (13.6)
  propadanje: push("Propadanje", "P", "propadanje"),
  propadanje_na_sipci: push(
    "Propadanje na šipci",
    "P",
    "propadanje",
    "reps",
    true
  ),
  bench_dips: push("Bench dips (propadanje na klupi)", "S", "propadanje"),
  skullcrusher: push("Skullcrusher", "P", "propadanje"),
  // sklek varijante
  sklek: push("Sklek", "S", "sklek"),
  incline_sklek: push("Incline sklek", "S", "sklek"),
  decline_sklek: push("Decline sklek", "S", "sklek"),
  pike_sklek: push("Pike sklek", "S", "sklek"),
  uski_sklek: push("Uski sklek", "S", "sklek"),
  uski_incline_sklek: push("Uski incline sklek", "S", "sklek"),
  // pred-vežbe P0–P3
  zadrzaj_gore_propadanje: push(
    "Zadržaj u gornjoj poziciji propadanja",
    null,
    "p_prevezba",
    "sec"
  ),
  zadrzaj_pola_puta_propadanje: push(
    "Zadržaj na pola puta (propadanje)",
    null,
    "p_prevezba",
    "sec"
  ),
  ekstenzija_tricepsa_guma: push(
    "Ekstenzija tricepsa sa gumom",
    null,
    "p_prevezba"
  ),
  negativ_propadanje: push(
    "Negativno propadanje (sporo spuštanje)",
    null,
    "p_prevezba"
  ),
  propadanje_guma: push("Propadanje sa gumom", "P_GUMA", "p_prevezba"),
  // burpi
  burpi: core("Burpi", "burpi", "reps", "BUR"),
  burpi_sa_sklekom: core("Burpi sa sklekom", "burpi", "reps", "BUR"),
  polu_burpi: core("Polu-burpi", "burpi", "reps", "BUR"),
  polu_burpi_bez_skleka: core("Polu-burpi bez skleka", "burpi", "reps", "BUR"),
  // noge
  bugarski_cucanj: legs("Bugarski čučanj", true),
  cucanj: legs("Čučanj"),
  skok_cucanj: legs("Skok čučanj"),
  zakorak: legs("Zakorak", true),
  iskorak: legs("Iskorak", true),
  skok_iskorak: legs("Skok iskorak", true),
  glute_bridge: legs("Glute bridge"),
  glute_bridge_1n: legs("Jednonožni glute bridge", true),
  glute_lever: legs("Glute lever"),
  hamstring_lever: legs("Hamstring lever"),
  hamstring_lever_1n: legs("Jednonožni hamstring lever", true),
  wall_sit: legs("Wall sit", false, null, "sec"),
  // ABS
  crunch: core("Crunch", "abs"),
  reverse_crunch: core("Reverse crunch", "abs"),
  plank_podlaktice: core("Plank na podlakticama", "abs", "sec"),
  bocni_plank: core("Bočni plank", "abs", "sec"),
  dead_bug: core("Dead bug", "abs"),
  hollow_hold: core("Hollow hold", "abs", "sec"),
  russian_twist: core("Russian twist", "abs"),
  podizanje_nogu_lezeci: core("Podizanje nogu (ležeći)", "abs"),
  podizanje_nogu_vis: core("Podizanje nogu u visu", "abs", "reps", null, true),
  toes_to_bar: core("Toes-to-bar", "abs", "reps", null, true),
  // HIIT
  jumping_jacks: core("Jumping jacks", "hiit", "sec"),
  high_knees: core("High knees", "hiit", "sec"),
  mountain_climbers: core("Mountain climbers", "hiit", "sec"),
  skater: core("Skater", "hiit", "sec"),
  // tekst
  rehab_podlaktice: text("Rehab podlaktice"),
  prehab_ramena: text("Prehab ramena"),
  mobilnost: text("Mobilnost"),
}

export const EXERCISES: Readonly<Record<ExerciseCode, ExerciseDef>> =
  Object.freeze(
    Object.fromEntries(
      (Object.keys(DEFS) as ExerciseCode[]).map((code) => [
        code,
        Object.freeze({ code, ...DEFS[code] }),
      ])
    ) as Record<ExerciseCode, ExerciseDef>
  )

export function isExerciseCode(value: string): value is ExerciseCode {
  return Object.prototype.hasOwnProperty.call(EXERCISES, value)
}

export function getExercise(code: ExerciseCode): ExerciseDef {
  const def = EXERCISES[code]
  if (!def) throw new RangeError(`Nepoznata vežba: ${code}`)
  return def
}

/** Porodica propadanja (Sistem 13.6): propadanje, na šipci, bench dips, skullcrusher. */
export function isDipsFamily(code: ExerciseCode): boolean {
  return getExercise(code).family === "propadanje"
}

export function exercisesByFamily(family: ExerciseFamily): ExerciseCode[] {
  return (Object.keys(EXERCISES) as ExerciseCode[]).filter(
    (c) => EXERCISES[c].family === family
  )
}

export function exercisesByPattern(pattern: Pattern): ExerciseCode[] {
  return (Object.keys(EXERCISES) as ExerciseCode[]).filter(
    (c) => EXERCISES[c].pattern === pattern
  )
}
