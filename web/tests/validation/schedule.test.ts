import { describe, expect, it } from "vitest"

import { DEFAULT_SCHEDULE, type Schedule } from "@/lib/db/schema/enums"
import {
  consecutiveUpperPairs,
  elbowScheduleSchema,
  scheduleSchema,
  scheduleSchemaFor,
} from "@/lib/validation/schedule"

const make = (slots: string): Schedule => {
  // "UNOUNUO" → pon..ned; U = upper, N = noge, O = odmor
  const map = { U: "upper", N: "noge", O: "odmor" } as const
  const days = ["pon", "uto", "sre", "cet", "pet", "sub", "ned"] as const
  return Object.fromEntries(
    days.map((d, i) => [d, map[slots[i] as keyof typeof map]])
  ) as Schedule
}

describe("scheduleSchema", () => {
  it("prihvata podrazumevani raspored", () => {
    expect(scheduleSchema.safeParse(DEFAULT_SCHEDULE).success).toBe(true)
  })

  it.each([
    ["UNOUOOO", "2 upper, 1 noge"],
    ["UNUNUOU", "4 upper, 2 noge"],
    ["UUOONOO", "2 upper zaredom (nije lakat)"],
  ])("prihvata %s (%s)", (slots) => {
    expect(scheduleSchema.safeParse(make(slots)).success).toBe(true)
  })

  it.each([
    ["UNOOOOO", "1 upper"],
    ["UUUUUNO", "5 upper"],
    ["UOUOUOO", "0 noge"],
    ["UNUNNOO", "3 noge"],
  ])("odbija %s (%s)", (slots) => {
    expect(scheduleSchema.safeParse(make(slots)).success).toBe(false)
  })

  it("odbija nedostajući dan, višak ključa i nepoznatu vrednost", () => {
    const { ned: _ned, ...missing } = DEFAULT_SCHEDULE
    void _ned
    expect(scheduleSchema.safeParse(missing).success).toBe(false)
    expect(
      scheduleSchema.safeParse({ ...DEFAULT_SCHEDULE, xyz: "odmor" }).success
    ).toBe(false)
    expect(
      scheduleSchema.safeParse({ ...DEFAULT_SCHEDULE, sre: "trcanje" }).success
    ).toBe(false)
  })
})

describe("elbowScheduleSchema", () => {
  it("prihvata raspored bez uzastopnih upper dana", () => {
    // pon U, uto N, sre O, cet U, pet N, sub U, ned O → nema parova
    expect(elbowScheduleSchema.safeParse(DEFAULT_SCHEDULE).success).toBe(true)
  })

  it("odbija dva upper dana zaredom", () => {
    const r = elbowScheduleSchema.safeParse(make("UUONOOO"))
    expect(r.success).toBe(false)
    expect(r.error?.issues[0]?.path).toEqual(["uto"])
  })

  it("odbija prelaz ned → pon", () => {
    const s = make("UNOUOON".replace(/N$/, "U"))
    // pon U … ned U
    expect(consecutiveUpperPairs(s)).toEqual([["ned", "pon"]])
    expect(elbowScheduleSchema.safeParse(s).success).toBe(false)
    expect(scheduleSchema.safeParse(s).success).toBe(true)
  })

  it("i dalje primenjuje osnovna pravila", () => {
    expect(elbowScheduleSchema.safeParse(make("UOOOOON")).success).toBe(false)
  })

  it("scheduleSchemaFor bira šemu po režimu", () => {
    const s = make("UUONOOO")
    expect(scheduleSchemaFor(false).safeParse(s).success).toBe(true)
    expect(scheduleSchemaFor(true).safeParse(s).success).toBe(false)
  })
})
