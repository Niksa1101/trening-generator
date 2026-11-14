import { createHash } from "node:crypto"

import { describe, expect, it } from "vitest"

import {
  canonicalJson,
  ENGINE_VERSION,
  inputsHash,
  sha256Bytes,
  sha256Hex,
} from "@/lib/engine"

describe("kanonski JSON", () => {
  it("sortira ključeve rekurzivno, izostavlja undefined, bez razmaka", () => {
    expect(
      canonicalJson({
        b: 1,
        a: { d: [3, { z: 1, y: 2 }], c: "x" },
        u: undefined,
      })
    ).toBe('{"a":{"c":"x","d":[3,{"y":2,"z":1}]},"b":1}')
    expect(canonicalJson({ a: 1, b: 2 })).toBe(canonicalJson({ b: 2, a: 1 }))
    expect(canonicalJson([1, undefined, null, true, false, "š"])).toBe(
      '[1,null,null,true,false,"š"]'
    )
    expect(canonicalJson(-0)).toBe("0")
    expect(canonicalJson(0.6)).toBe("0.6")
    expect(canonicalJson(Object.create(null))).toBe("{}")
  })

  it("odbija ne-JSON vrednosti", () => {
    expect(() => canonicalJson(Number.NaN)).toThrow(TypeError)
    expect(() => canonicalJson(Infinity)).toThrow(TypeError)
    expect(() => canonicalJson(new Date(0))).toThrow(TypeError)
    expect(() => canonicalJson(() => 1)).toThrow(TypeError)
    expect(() => canonicalJson(BigInt(1))).toThrow(TypeError)
  })
})

describe("SHA-256 (bez node:crypto)", () => {
  it.each([
    ["", "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"],
    ["abc", "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"],
    [
      "abcdbcdecdefdefgefghfghighijhijkijkljklmklmnlmnomnopnopq",
      "248d6a61d20638b8e5c026930c3e6039a33ce45964ff2167f6ecedd419db06c1",
    ],
  ])("vektor %#", (input, expected) => {
    expect(sha256Hex(input)).toBe(expected)
  })

  it("poklapa se sa node:crypto za razne dužine i UTF-8", () => {
    for (const len of [1, 55, 56, 63, 64, 65, 119, 120, 1000]) {
      const s = "ž".repeat(len) + "a".repeat(len)
      expect(sha256Hex(s)).toBe(
        createHash("sha256").update(s, "utf8").digest("hex")
      )
    }
    const bytes = new Uint8Array(200).map((_, i) => i)
    expect(sha256Bytes(bytes)).toBe(
      createHash("sha256").update(bytes).digest("hex")
    )
  })

  it("inputsHash: isti ulaz (bilo koji redosled ključeva) → isti hash", () => {
    const a = {
      maxes: { Z: 45, P: 60 },
      goal: "izgled",
      engineVersion: ENGINE_VERSION,
    }
    const b = {
      engineVersion: ENGINE_VERSION,
      goal: "izgled",
      maxes: { P: 60, Z: 45 },
    }
    expect(inputsHash(a)).toBe(inputsHash(b))
    expect(inputsHash(a)).toMatch(/^[0-9a-f]{64}$/)
    expect(inputsHash({ ...a, goal: "max" })).not.toBe(inputsHash(a))
    // 1.1.0: Zimski MAXXING iz podataka umesto dizajnirane faze Intenzitet (D69-engine).
    expect(ENGINE_VERSION).toBe("1.1.0")
  })
})
