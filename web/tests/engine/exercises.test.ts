import { describe, expect, it } from "vitest"

import {
  EXERCISE_CODES,
  type ExerciseCode,
  EXERCISES,
  exercisesByFamily,
  exercisesByPattern,
  getExercise,
  isDipsFamily,
  isExerciseCode,
  TEST_CODES,
} from "@/lib/engine"

describe("katalog vežbi", () => {
  it("svaki kod ima definiciju, ascii snake_case, naziv i ispravnu bazu", () => {
    expect(Object.keys(EXERCISES).sort()).toEqual([...EXERCISE_CODES].sort())
    for (const code of EXERCISE_CODES) {
      const d = EXERCISES[code]
      expect(d.code).toBe(code)
      expect(code).toMatch(/^[a-z0-9]+(_[a-z0-9]+)*$/)
      expect(d.name.length).toBeGreaterThan(0)
      if (d.defaultBase) expect(TEST_CODES).toContain(d.defaultBase)
    }
  })

  it("baze po Sistemu 3", () => {
    const base = (codes: ExerciseCode[]) =>
      codes.map((c) => getExercise(c).defaultBase)
    expect(
      base(["zgib", "neutralni_zgib", "siroki_neutralni_zgib", "chin_up"])
    ).toEqual(["Z", "N", "N", "N"])
    expect(
      base(["apsolutni_zgib", "australijski_zgib", "australijski_chin_up"])
    ).toEqual(["AZ", "A", "A"])
    expect(
      base(["propadanje", "propadanje_na_sipci", "skullcrusher", "bench_dips"])
    ).toEqual(["P", "P", "P", "S"])
    expect(base(["incline_sklek", "decline_sklek", "pike_sklek"])).toEqual([
      "S",
      "S",
      "S",
    ])
    expect(base(["burpi", "polu_burpi", "burpi_sa_sklekom"])).toEqual([
      "BUR",
      "BUR",
      "BUR",
    ])
    expect(
      base(["bugarski_cucanj", "glute_lever", "hamstring_lever_1n", "wall_sit"])
    ).toEqual(["B", "B", "B", null])
    expect(base(["propadanje_guma"])).toEqual(["P_GUMA"])
  })

  it("porodica propadanja (13.6), obrasci (12.1), hvat (13.5), vis (F8.4)", () => {
    expect(exercisesByFamily("propadanje").sort()).toEqual([
      "bench_dips",
      "propadanje",
      "propadanje_na_sipci",
      "skullcrusher",
    ])
    expect(isDipsFamily("bench_dips")).toBe(true)
    expect(isDipsFamily("sklek")).toBe(false)
    expect(exercisesByPattern("vuca")).toContain("australijski_chin_up")
    expect(exercisesByPattern("potisak")).toContain("bench_dips")
    expect(exercisesByPattern("noge")).toContain("wall_sit")
    expect(getExercise("chin_up").grip).toBe("chin")
    expect(getExercise("siroki_neutralni_zgib").grip).toBe("siroki")
    expect(getExercise("podizanje_nogu_vis").hang).toBe(true)
    expect(getExercise("propadanje_na_sipci")).toMatchObject({
      bar: true,
      hang: false,
    })
    expect(getExercise("rehab_podlaktice")).toMatchObject({
      pattern: null,
      unit: "tekst",
    })
    expect(getExercise("bugarski_cucanj").perLeg).toBe(true)
  })

  it("isExerciseCode i nepoznat kod", () => {
    expect(isExerciseCode("zgib")).toBe(true)
    expect(isExerciseCode("toString")).toBe(false)
    expect(() => getExercise("nema" as ExerciseCode)).toThrow(RangeError)
  })
})
