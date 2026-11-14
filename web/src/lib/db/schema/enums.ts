import { pgEnum } from "drizzle-orm/pg-core"

// Postgres enum-i (DB.md §2). Vrednosti su iste kao u engine-u (`src/lib/engine/types.ts`).
// Uz svaki enum se izvozi niz vrednosti (za Zod `z.enum(...)`) i TS union tip (za servise).

export const GOALS = ["max", "izdrzljivost", "izgled"] as const
export type Goal = (typeof GOALS)[number]
export const goalEnum = pgEnum("goal", GOALS)

export const TEMPLATE_IDS = ["zimski", "beast", "letnji"] as const
export type TemplateId = (typeof TEMPLATE_IDS)[number]
export const templateIdEnum = pgEnum("template_id", TEMPLATE_IDS)

export const CYCLE_STATUSES = [
  "testiranje",
  "trening",
  "deload",
  "retest",
  "zavrsen",
  "prekinut",
] as const
export type CycleStatus = (typeof CYCLE_STATUSES)[number]
export const cycleStatusEnum = pgEnum("cycle_status", CYCLE_STATUSES)
/** Statusi koji ciklus čine neaktivnim (van `cycle_one_active`). */
export const CLOSED_CYCLE_STATUSES = [
  "zavrsen",
  "prekinut",
] as const satisfies readonly CycleStatus[]

export const TEST_KINDS = ["pocetni", "retest"] as const
export type TestKind = (typeof TEST_KINDS)[number]
export const testKindEnum = pgEnum("test_kind", TEST_KINDS)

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
export const testCodeEnum = pgEnum("test_code", TEST_CODES)

export const MAX_SOURCES = [
  "testirano",
  "izvedeno",
  "rir_korigovano",
  "prenet",
] as const
export type MaxSource = (typeof MAX_SOURCES)[number]
export const maxSourceEnum = pgEnum("max_source", MAX_SOURCES)

export const WEEK_KINDS = [
  "test",
  "trening",
  "lakat_deload",
  "deload",
  "retest",
] as const
export type WeekKind = (typeof WEEK_KINDS)[number]
export const weekKindEnum = pgEnum("week_kind", WEEK_KINDS)

export const DAY_TYPES = ["upper", "noge", "odmor", "test"] as const
export type DayType = (typeof DAY_TYPES)[number]
export const dayTypeEnum = pgEnum("day_type", DAY_TYPES)

export const DAY_STATUSES = [
  "planiran",
  "delimicno",
  "zavrsen",
  "preskocen",
] as const
export type DayStatus = (typeof DAY_STATUSES)[number]
export const dayStatusEnum = pgEnum("day_status", DAY_STATUSES)

export const ELBOW_PHASES = ["L0", "L1", "L2", "L3", "L4"] as const
export type ElbowPhase = (typeof ELBOW_PHASES)[number]
export const elbowPhaseEnum = pgEnum("elbow_phase", ELBOW_PHASES)

export const DIPS_PHASES = ["P0", "P1", "P2", "P3", "P4"] as const
export type DipsPhase = (typeof DIPS_PHASES)[number]
export const dipsPhaseEnum = pgEnum("dips_phase", DIPS_PHASES)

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
  // Zimski MAXXING (D69-engine): serije sa izdržajem (TH/BH) i penalty serije.
  "th_bh",
  "penalty",
] as const
export type BlockKind = (typeof BLOCK_KINDS)[number]
export const blockKindEnum = pgEnum("block_kind", BLOCK_KINDS)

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
export const restKindEnum = pgEnum("rest_kind", REST_KINDS)

export const PLAN_VERSION_REASONS = ["inicijalno", "promena_faze"] as const
export type PlanVersionReason = (typeof PLAN_VERSION_REASONS)[number]
export const planVersionReasonEnum = pgEnum(
  "plan_version_reason",
  PLAN_VERSION_REASONS
)

export const PAIN_MOMENTS = ["tokom", "sutradan"] as const
export type PainMoment = (typeof PAIN_MOMENTS)[number]
export const painMomentEnum = pgEnum("pain_moment", PAIN_MOMENTS)

export const ARMS = ["levi", "desni"] as const
export type Arm = (typeof ARMS)[number]
export const armEnum = pgEnum("arm", ARMS)

export const ELBOW_SIDES = ["spolja", "unutra"] as const
export type ElbowSide = (typeof ELBOW_SIDES)[number]
export const elbowSideEnum = pgEnum("elbow_side", ELBOW_SIDES)

export const PHASE_KINDS = ["L", "P"] as const
export type PhaseKind = (typeof PHASE_KINDS)[number]
export const phaseKindEnum = pgEnum("phase_kind", PHASE_KINDS)

export const PHASE_DECISION_KINDS = ["napred", "ponovi", "nazad"] as const
export type PhaseDecisionKind = (typeof PHASE_DECISION_KINDS)[number]
export const phaseDecisionKindEnum = pgEnum(
  "phase_decision_kind",
  PHASE_DECISION_KINDS
)

// TECH.md §6.8
export const AUDIT_EVENTS = [
  "login_uspeh",
  "login_neuspeh",
  "login_zakljucan",
  "2fa_neuspeh",
  "2fa_ukljucen",
  "backup_kodovi_novi",
  "lozinka_promenjena",
  "sesija_opozvana",
  "odjava_sve",
  "ciklus_kreiran",
  "maxevi_zakljucani",
  "faza_potvrdjena",
  "izvoz",
] as const
export type AuditEvent = (typeof AUDIT_EVENTS)[number]
export const auditEventEnum = pgEnum("audit_event", AUDIT_EVENTS)

// Raspored nedelje (user_settings.schedule, cycle.schedule_snapshot). Nije Postgres enum, već jsonb.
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

export const DEFAULT_SCHEDULE: Schedule = {
  pon: "upper",
  uto: "noge",
  sre: "odmor",
  cet: "upper",
  pet: "noge",
  sub: "upper",
  ned: "odmor",
}
