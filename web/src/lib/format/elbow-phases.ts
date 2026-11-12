import {
  byWeek,
  DIPS_PHASE_TABLE,
  ELBOW_PHASE_TABLE,
  pullCapFor,
} from "@/lib/engine/elbow/phases"
import type { DipsPhase, ElbowPhase } from "@/lib/engine/types"

import { exerciseName } from "./notation"

// Opis L i P faza za /lakat (Sistem 13.2 / 13.6, PRD F7.3–F7.6) iz tabela engine-a (samo podaci,
// ništa se ne računa za plan). Uvozi engine tabele, pa je za serverske komponente.

const pct = (p: number) => `${Math.round(p * 100)}%`
const factor = (f: number) => `× ${String(f).replace(".", ",")}`

export interface PhaseInfo {
  phase: string
  title: string
  lines: string[]
}

/** Šta znači L faza: V, plafon (za nedelju u fazi), F, pauze i zabrane. */
export function elbowPhaseInfo(phase: ElbowPhase, weekInPhase = 0): PhaseInfo {
  const p = ELBOW_PHASE_TABLE[phase]
  const lines: string[] = []
  lines.push(
    `Volumen (V): vuča ${pct(p.volume.vuca)}, sklek ${pct(p.volume.potisak)}, noge ${pct(p.volume.noge)} plana.`
  )
  const caps =
    p.pullCap.length > 1
      ? ` (${p.pullCap.map(pct).join(" → ")} po nedelji)`
      : ""
  lines.push(
    `Plafon (I): vuča ${pct(pullCapFor(phase, weekInPhase))}${caps}, sklek ${pct(p.pushCap)}.`
  )
  lines.push(
    `Vuča najviše ${p.maxPullDays} dana nedeljno, nikad dva dana zaredom.`
  )
  if (p.restFactor !== 1) lines.push(`Pauze ${factor(p.restFactor)}.`)
  const f = p.forbidden
  const banned: string[] = []
  if (f.az)
    banned.push(phase === "L4" ? "AZ dok L4 ne prođe" : "apsolutni zgib")
  if (f.max) banned.push("MAX i lestvice do otkaza")
  if (f.top === "sve") banned.push("top serije")
  if (f.top === "od90") banned.push("top serije ≥ 90%")
  if (f.myo) banned.push("myo")
  if (f.chinUp) banned.push("chin-up")
  if (f.skullcrusher) banned.push("skullcrusher")
  if (banned.length) lines.push(`Bez: ${banned.join(", ")}.`)
  if (f.emomUnder60) lines.push("EMOM interval najmanje 60s.")
  if (p.substitutions)
    lines.push(
      "Zamene: chin-up i široki hvat → neutralni, skullcrusher → incline sklek, zgib < 8 → sa gumom."
    )
  if (p.reserve) lines.push(`Bez otkaza: ${p.reserve}.`)
  return { phase, title: p.title, lines }
}

/** Šta znači P faza: zamena samostalnih serija, zamena u kombinacijama, plafon. */
export function dipsPhaseInfo(phase: DipsPhase, weekInPhase = 0): PhaseInfo {
  const p = DIPS_PHASE_TABLE[phase]
  const lines: string[] = []
  const dose = p.standalone.dose
  const doseText =
    dose.kind === "sec"
      ? `${dose.values.join("–")}s`
      : dose.kind === "reps"
        ? `${dose.values.join("–")} pon.`
        : "po formuli iz plana"
  if (phase === "P4") {
    lines.push("Propadanje se vraća u plan.")
  } else {
    lines.push(
      `Samostalne serije propadanja → ${exerciseName(p.standalone.exercise).toLowerCase()} (${doseText}).`
    )
  }
  if (p.standalone.note)
    lines.push(`Uz to: ${p.standalone.note.replace(/^uz to: /, "")}.`)
  if (phase !== "P4")
    lines.push(
      `U supersetu, EMOM-u i šemama → ${exerciseName(p.combined.exercise).toLowerCase()}${
        p.combined.pctFactor !== 1
          ? ` (${pct(p.combined.pctFactor)} od skleka)`
          : ""
      }.`
    )
  if (p.cap)
    lines.push(
      `Plafon propadanja ${pct(byWeek(p.cap, weekInPhase))}${
        p.cap.length > 1 ? ` (${p.cap.map(pct).join(" → ")} po nedelji)` : ""
      }.`
    )
  if (p.restFactor !== 1) lines.push(`Pauze ${factor(p.restFactor)}.`)
  if (phase === "P4")
    lines.push(
      "Bench dips i propadanje na šipci tek kad je P4 stabilan 2 nedelje."
    )
  else lines.push("Skullcrusher se vraća u P4.")
  return { phase, title: p.title, lines }
}
