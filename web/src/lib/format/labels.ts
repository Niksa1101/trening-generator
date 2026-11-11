import type {
  DayType,
  Goal,
  MaxSource,
  ScheduleDay,
  ScheduleSlot,
  TemplateId,
  WeekKind,
} from "@/lib/engine/types"

// Nazivi za UI (srpski). Samo tipovi iz engine-a, pa modul sme u klijentske komponente.

export const GOAL_LABEL: Record<Goal, string> = {
  max: "Povećanje maxa",
  izdrzljivost: "Izdržljivost",
  izgled: "Izgled",
}

export const TEMPLATE_LABEL: Record<TemplateId, string> = {
  zimski: "Zimski",
  beast: "Beast",
  letnji: "Letnji",
}

export const WEEK_KIND_LABEL: Record<WeekKind, string> = {
  test: "Test nedelja",
  trening: "Trening",
  lakat_deload: "Lakat deload",
  deload: "Deload",
  retest: "Retest",
}

export const DAY_TYPE_LABEL: Record<DayType, string> = {
  upper: "Gornji deo",
  noge: "Noge",
  odmor: "Odmor",
  test: "Testovi",
}

export const MAX_SOURCE_LABEL: Record<MaxSource, string> = {
  testirano: "testirano",
  izvedeno: "izvedeno",
  rir_korigovano: "rezultat + 2 (lakat)",
  prenet: "iz retesta",
}

export const SCHEDULE_DAY_LABEL: Record<ScheduleDay, string> = {
  pon: "Ponedeljak",
  uto: "Utorak",
  sre: "Sreda",
  cet: "Četvrtak",
  pet: "Petak",
  sub: "Subota",
  ned: "Nedelja",
}

export const SCHEDULE_SLOT_LABEL: Record<ScheduleSlot, string> = {
  upper: "Gornji",
  noge: "Noge",
  odmor: "Odmor",
}
