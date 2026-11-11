import type { TestKind } from "@/lib/db/schema/enums"
import type { TestCode, TestProtocol } from "@/lib/engine/types"
import { maxSourceText, testName } from "@/lib/format/notation"
import {
  type CycleSummary,
  getCycleOverview,
  getTestOverview,
  getWeek,
  type TestOverview,
} from "@/server/services"

// Podaci za vođenu test nedelju i retest (PRD F2): dani iz sačuvanog plana + stanje rezultata.
// Koristi se samo u serverskim stranicama (/test-nedelja, /danas u retestu).

export interface TestItemData {
  code: TestCode
  name: string
  instructions: string
  protocol: TestProtocol
  beepIntervalSec: number | null
  /** Lakat: test sa 2 u rezervi, računa se rezultat + rir. */
  rir: number | null
  perLeg: boolean
  /** Retest: prethodni efektivni max. */
  previous: number | null
}

export interface TestDayData {
  date: string
  title: string
  rest: boolean
  restText: string | null
  tests: TestItemData[]
}

export interface PreviewMax {
  code: TestCode
  name: string
  value: number
  raw: number | null
  source: string
  derived: boolean
  band: string | null
}

export interface TestResultData {
  rawValue: number | null
  effectiveValue: number
  band: string | null
  source: string
}

export interface TestWeekData {
  cycle: CycleSummary
  kind: TestKind
  editable: boolean
  days: TestDayData[]
  results: Partial<Record<TestCode, TestResultData>>
  preview: {
    maxes: PreviewMax[]
    missing: { code: TestCode; name: string }[]
    bandRetest: { code: TestCode; name: string; value: number; min: number }[]
    bezAZ: boolean
    noDipsMax: boolean
  }
  expected: TestCode[]
}

function previewOf(o: TestOverview): TestWeekData["preview"] {
  return {
    maxes: Object.values(o.preview.values)
      .filter((v) => !!v)
      .map((v) => ({
        code: v.code,
        name: testName(v.code),
        value: v.value,
        raw: v.raw,
        source: maxSourceText(v.code, v),
        derived: v.source === "izvedeno",
        band: v.band,
      })),
    missing: o.preview.missing.map((code) => ({ code, name: testName(code) })),
    bandRetest: o.preview.bandRetest.map((b) => ({
      ...b,
      name: testName(b.code),
    })),
    bezAZ: o.preview.bezAZ,
    noDipsMax: o.preview.noDipsMax,
  }
}

/** Test nedelja (pre zaključavanja) ili retest aktivnog ciklusa; null bez ciklusa. */
export async function loadTestWeek(
  userId: string
): Promise<TestWeekData | null> {
  const overview = await getTestOverview(userId)
  if (!overview) return null
  const cycleOverview = await getCycleOverview(userId, {
    cycleId: overview.cycleId,
  })
  if (!cycleOverview) return null
  const weekIndex =
    overview.kind === "pocetni"
      ? 0
      : cycleOverview.weeks.find((w) => w.weekKind === "retest")?.weekIndex
  const week =
    weekIndex === undefined
      ? null
      : await getWeek(userId, weekIndex, { cycleId: overview.cycleId })
  // Ciklus nastao iz retesta nema sopstvenu test nedelju (retest prethodnog je njegova).
  const ownWeek =
    week && (week.week.weekKind === "test" || week.week.weekKind === "retest")
      ? week
      : null

  const days: TestDayData[] = (ownWeek?.days ?? []).map((d) => {
    const tests = d.blocks
      .filter((b) => b.kind === "test" && typeof b.meta.testCode === "string")
      .map((b) => {
        const code = b.meta.testCode as TestCode
        return {
          code,
          name: testName(code),
          instructions: b.text ?? "",
          protocol: (b.meta.protocol as TestProtocol | undefined) ?? "max",
          beepIntervalSec:
            typeof b.meta.beepIntervalSec === "number"
              ? b.meta.beepIntervalSec
              : null,
          rir: typeof b.meta.rir === "number" ? b.meta.rir : null,
          perLeg: b.meta.perLeg === true,
          previous:
            typeof b.meta.previous === "number" ? b.meta.previous : null,
        }
      })
    const restText = d.blocks.find((b) => b.kind === "tekst")?.text ?? null
    return {
      date: d.date,
      title: d.title,
      rest: tests.length === 0,
      restText,
      tests,
    }
  })

  const results: TestWeekData["results"] = {}
  for (const r of overview.results) {
    results[r.code] = {
      rawValue: r.rawValue,
      effectiveValue: r.effectiveValue,
      band: r.band,
      source: r.source,
    }
  }

  return {
    cycle: cycleOverview.cycle,
    kind: overview.kind,
    editable: overview.editable,
    days,
    results,
    preview: previewOf(overview),
    expected: overview.expected,
  }
}
