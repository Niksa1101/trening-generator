// Kalendarska aritmetika bez `Date` i vremenske zone.
import { describe, expect, it } from "vitest"

import {
  addDays,
  diffDays,
  EngineError,
  fromDayNumber,
  toDayNumber,
  weekdayIndex,
  weekdayOf,
} from "@/lib/engine"

describe("calendar", () => {
  it("broj dana od epohe i nazad", () => {
    expect(toDayNumber("1970-01-01")).toBe(0)
    expect(toDayNumber("2000-03-01")).toBe(11017)
    expect(fromDayNumber(11017)).toBe("2000-03-01")
    expect(fromDayNumber(-1)).toBe("1969-12-31")
  })

  it("prelazi meseca, godine i prestupne godine", () => {
    expect(addDays("2026-12-28", 7)).toBe("2027-01-04")
    expect(addDays("2028-02-28", 1)).toBe("2028-02-29")
    expect(addDays("2027-02-28", 1)).toBe("2027-03-01")
    expect(addDays("2100-02-28", 1)).toBe("2100-03-01")
    expect(addDays("2000-02-28", 1)).toBe("2000-02-29")
    expect(addDays("2026-03-29", 1)).toBe("2026-03-30") // DST u Evropi ne utiče
    expect(diffDays("2026-11-16", "2027-01-24")).toBe(69)
  })

  it("kružni test za 1600–2400 (svaki 97. dan)", () => {
    for (let n = toDayNumber("1600-01-01"); n < toDayNumber("2400-12-31"); n += 97) {
      expect(toDayNumber(fromDayNumber(n))).toBe(n)
    }
  })

  it("dan u nedelji (pon = 0)", () => {
    expect(weekdayOf("2026-11-16")).toBe("pon")
    expect(weekdayOf("2026-11-11")).toBe("sre")
    expect(weekdayOf("1970-01-01")).toBe("cet")
    expect(weekdayIndex("2026-11-22")).toBe(6)
    expect(weekdayOf("1969-12-29")).toBe("pon")
  })

  it.each(["2026-1-01", "2026-13-01", "2026-02-29", "2026-04-31", "2026-00-10", "2026-01-00", "x"])(
    "odbija %s",
    (d) => {
      expect(() => toDayNumber(d)).toThrow(EngineError)
    }
  )
})
