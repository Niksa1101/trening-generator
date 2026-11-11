// Registar šablona (PRD §3, TECH §4.2). Šabloni su podaci; računica je u `blocks.ts`.

import { EngineError } from "../errors"
import type { Goal, TemplateId, TemplateWeek } from "../types"
import { BEAST_WEEKS } from "./beast"
import { LETNJI_WEEKS } from "./letnji"
import { ZIMSKI_WEEKS } from "./zimski"

/** PRD §3: cilj → šablon (D1: max → Zimski). */
export const TEMPLATE_BY_GOAL: Readonly<Record<Goal, TemplateId>> = Object.freeze({
  max: "zimski",
  izdrzljivost: "beast",
  izgled: "letnji",
})

/** PRD §3 / D3: broj trening nedelja (Letnji 6, Beast 7, Zimski 6). */
export const TRAINING_WEEKS: Readonly<Record<TemplateId, number>> = Object.freeze({
  zimski: 6,
  beast: 7,
  letnji: 6,
})

const TEMPLATES: Readonly<Record<TemplateId, readonly TemplateWeek[]>> = {
  zimski: ZIMSKI_WEEKS,
  beast: BEAST_WEEKS,
  letnji: LETNJI_WEEKS,
}

/** Trening nedelje šablona, redom (indeks = nedelja ciklusa po Sistemu 7; test nedelja je 1). */
export function getTemplate(templateId: TemplateId): TemplateWeek[] {
  const weeks = TEMPLATES[templateId] as readonly TemplateWeek[] | undefined
  if (!weeks) {
    throw new EngineError("unknown_template", `Nepoznat šablon: ${String(templateId)}`)
  }
  return [...weeks]
}

export { LETNJI_WEEKS } from "./letnji"
export { BEAST_WEEKS } from "./beast"
export { ZIMSKI_WEEKS } from "./zimski"
export { getDeload } from "./deload"
export {
  ELBOW_EXCLUDED_TESTS,
  getTestWeek,
  TEST_DEFS,
  type TestDef,
  testInstructions,
  type TestWeekOptions,
} from "./test-week"
