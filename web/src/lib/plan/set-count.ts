// Broj "serija" za čekiranje po stavci plana (PRD F5.1–F5.3) i ciljni broj po seriji.
// Čist TypeScript bez I/O: deli ga server (status dana, `set_log.target_reps`, napredak) i UI
// (koliko kvadratića za čekiranje prikazati). Vidi DECISIONS (D44-server).
//
// `set_log` je po (plan_item, set_index), pa se serije broje po stavci:
//  - stavka sa šemom (`reps_scheme`: piramide, lestvice, silazne, top + back-off, myo, talas,
//    active rest) → jedan stepenik = jedna serija, `set_index` = indeks u šemi;
//  - JR / ladder (i piramida 1-N-N-1) i TH/BH (`th_bh`, šema = delovi jedne serije): blok ima
//    `sets` serija, svaka sa šemom → `sets × dužina šeme` (`set_index` = serija × dužina + deo);
//  - HIIT (`meta.rotate`): `sets` su intervali (runde) koje se smenjuju po vežbama, × `meta.circuits`;
//    stavka i dobija intervale i, i + n, i + 2n…;
//  - sve ostalo (ravne, tempo, superset, kompleks, kružni, EMOM, ABS, fiksna stavka talasa) →
//    `plan_block.sets` po stavci (EMOM: runde × stavke ukupno u bloku, F5.3);
//  - `tekst` i `test` blokovi nemaju stavki i ne ulaze u status dana (rezultat testa je u `test_result`);
//  - penalty serija (`meta.penalty.position`) je opciona: ima `sets` mesta (`set_index` = serija glavne
//    vežbe, `actual_reps` = broj kaznenih serija posle nje), ali se ne broji u status dana (D70-ui).

export interface SetCountBlock {
  kind: string
  sets: number | null
  meta: Record<string, unknown>
}

export interface SetCountItem {
  position: number
  reps: number | null
  repsScheme: number[] | null
  durationSec: number | null
}

const LADDER_KINDS = new Set(["jr", "ladder", "th_bh"])

function circuits(block: SetCountBlock): number {
  const c = block.meta.circuits
  return typeof c === "number" && Number.isInteger(c) && c > 1 ? c : 1
}

/** Broj serija koje se čekiraju za stavku (0 = stavka se ne čekira). */
export function itemSetCount(
  block: SetCountBlock,
  item: SetCountItem,
  itemCount: number
): number {
  if (block.kind === "tekst" || block.kind === "test") return 0
  const sets = block.sets ?? 1
  if (block.kind === "hiit" && block.meta.rotate === true && itemCount > 0) {
    const total = sets * circuits(block)
    const i = item.position
    return i < total ? Math.floor((total - 1 - i) / itemCount) + 1 : 0
  }
  if (item.repsScheme) {
    const len = item.repsScheme.length
    return LADDER_KINDS.has(block.kind) ? sets * len : len
  }
  return sets
}

export interface SetTarget {
  /** Ciljni broj ponavljanja (null za vremensku stavku). */
  reps: number | null
  /** Ciljno trajanje u sekundama (null za stavku sa ponavljanjima). */
  durationSec: number | null
}

/** Penalty serija (Zimski MAXXING): opciona stavka bloka, broj zavisi od sečenja glavne serije. */
export function isOptionalItem(
  block: Pick<SetCountBlock, "meta">,
  item: Pick<SetCountItem, "position">
): boolean {
  const p = block.meta.penalty as { position?: unknown } | undefined
  return typeof p?.position === "number" && p.position === item.position
}

/** Broj serija stavke koje ulaze u status dana i napredak (opciona penalty stavka = 0). */
export function statusSetCount(
  block: SetCountBlock,
  item: SetCountItem,
  itemCount: number
): number {
  return isOptionalItem(block, item) ? 0 : itemSetCount(block, item, itemCount)
}

/** Cilj za seriju `setIndex` (iz plana; server ne prima izračunate brojeve, TECH §6.7). */
export function setTarget(item: SetCountItem, setIndex: number): SetTarget {
  if (item.repsScheme && item.repsScheme.length > 0) {
    const scheme = item.repsScheme
    return { reps: scheme[setIndex % scheme.length] ?? null, durationSec: null }
  }
  if (item.durationSec !== null) {
    return { reps: null, durationSec: item.durationSec }
  }
  return { reps: item.reps, durationSec: null }
}

/** Ukupan broj serija bloka za status (zbir po stavkama, bez opcione penalty stavke). */
export function blockSetCount(
  block: SetCountBlock & { items: readonly SetCountItem[] }
): number {
  return block.items.reduce(
    (sum, it) => sum + statusSetCount(block, it, block.items.length),
    0
  )
}

/** Ukupan broj serija dana. */
export function daySetCount(day: {
  blocks: readonly (SetCountBlock & { items: readonly SetCountItem[] })[]
}): number {
  return day.blocks.reduce((sum, b) => sum + blockSetCount(b), 0)
}

export type AutoDayStatus = "planiran" | "delimicno" | "zavrsen"

/** F5.2: status dana po čekiranim serijama (null = dan nema serija za čekiranje). */
export function autoDayStatus(
  done: number,
  total: number
): AutoDayStatus | null {
  if (total <= 0) return null
  if (done <= 0) return "planiran"
  return done >= total ? "zavrsen" : "delimicno"
}

// ---------------------------------------------------------------------------
// Prikaz kvadratića (JR/ladder, piramida 1-N-N-1, TH/BH): grupe po seriji
// ---------------------------------------------------------------------------

/** Kvadratići po seriji: [[indeksi prve serije], [druge]…] (bez grupa: jedna grupa). */
export function setGroups(
  kind: string,
  count: number,
  repsScheme: readonly number[] | null
): number[][] {
  const all = Array.from({ length: count }, (_, i) => i)
  const len = repsScheme?.length ?? 0
  if (!LADDER_KINDS.has(kind) || len < 2 || count <= len) return [all]
  const out: number[][] = []
  for (let i = 0; i < count; i += len) out.push(all.slice(i, i + len))
  return out
}

/** Natpis kvadratića: "Serija 3" ili u grupi "Serija 2, deo 1" (TH/BH) / "Serija 2, stepenik 4". */
export function setSquareLabel(
  kind: string,
  setIndex: number,
  groupSize: number | null
): string {
  if (groupSize === null) return `Serija ${setIndex + 1}`
  const part = kind === "th_bh" ? "deo" : "stepenik"
  return `Serija ${Math.floor(setIndex / groupSize) + 1}, ${part} ${(setIndex % groupSize) + 1}`
}
