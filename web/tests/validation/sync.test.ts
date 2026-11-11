import { describe, expect, it } from "vitest"

import { upsertPainLogSchema } from "@/lib/validation/pain"
import { upsertSetLogSchema } from "@/lib/validation/sets"
import {
  SYNC_MAX_ITEMS,
  syncEnvelopeSchema,
  syncItemSchema,
} from "@/lib/validation/sync"

const id = "3f1c0a52-8b7e-4d2a-9c11-5e2f6a7b8c9d"
const ts = "2026-11-23T18:00:00.000Z"

describe("validacija outbox stavki (TECH §6.7)", () => {
  it("set_log: stvarni broj 0–999, uuid, ISO vreme sa zonom", () => {
    const ok = syncItemSchema.parse({
      type: "set_log",
      clientId: id,
      clientUpdatedAt: ts,
      payload: { planItemId: id, setIndex: 0, actualReps: 12, done: true },
    })
    expect(ok.clientUpdatedAt).toBeInstanceOf(Date)
    for (const actualReps of [-1, 1000, 1.5]) {
      expect(
        upsertSetLogSchema.safeParse({
          clientId: id,
          clientUpdatedAt: ts,
          planItemId: id,
          setIndex: 0,
          actualReps,
          done: true,
        }).success
      ).toBe(false)
    }
    expect(
      upsertSetLogSchema.safeParse({
        clientId: "x",
        clientUpdatedAt: "juče",
        planItemId: id,
        setIndex: 0,
        done: true,
      }).success
    ).toBe(false)
  })

  it("pain_log: skor 0–10, beleška ≤ 2000, vežba iz kataloga", () => {
    const base = {
      clientId: id,
      clientUpdatedAt: ts,
      planDayId: id,
      moment: "tokom",
      arm: "levi",
      side: "spolja",
      score: 3,
    }
    expect(upsertPainLogSchema.parse({ ...base, note: "  " }).note).toBeNull()
    expect(upsertPainLogSchema.safeParse({ ...base, score: 11 }).success).toBe(
      false
    )
    expect(
      upsertPainLogSchema.safeParse({ ...base, note: "x".repeat(2001) }).success
    ).toBe(false)
    expect(
      upsertPainLogSchema.safeParse({ ...base, exerciseCode: "nema" }).success
    ).toBe(false)
    expect(
      upsertPainLogSchema.safeParse({ ...base, exerciseCode: "zgib" }).success
    ).toBe(true)
  })

  it("omotač: najviše 200 stavki", () => {
    expect(syncEnvelopeSchema.safeParse({ items: [] }).success).toBe(true)
    expect(
      syncEnvelopeSchema.safeParse({
        items: Array(SYNC_MAX_ITEMS + 1).fill({}),
      }).success
    ).toBe(false)
    expect(syncEnvelopeSchema.safeParse([]).success).toBe(false)
  })
})
