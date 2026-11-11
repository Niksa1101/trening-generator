// Deload 1 i 2 (Sistem 9.2–9.3) + prilagođavanja po šablonu (9.4). Računa se iz maxeva ciklusa
// (PRD F3.3): isti `expandBlocks` kao trening nedelje, sa maxevima iz test nedelje pre ciklusa.

import type {
  BlockSpec,
  ExerciseCode,
  ItemSpec,
  Pct,
  RestSpec,
  TemplateDay,
  TemplateId,
  TemplateWeek,
} from "../types"
import { absPlaceholder, at, hiitPlaceholder, sec } from "./common"

const straight = (
  sets: number,
  exercise: ExerciseCode,
  pct: Pct,
  rest: RestSpec
): BlockSpec => ({ kind: "ravne", sets, item: at(exercise, pct), rest })

const superset = (
  sets: number,
  items: ItemSpec[],
  rest: RestSpec
): BlockSpec => ({
  kind: "superset",
  sets,
  items,
  rest,
})

const upper = (
  day: number,
  priority: number,
  title: string,
  blocks: BlockSpec[],
  heavyGrip = false
): TemplateDay => ({ day, role: "upper", priority, heavyGrip, title, blocks })

const legs = (
  day: number,
  title: string,
  blocks: BlockSpec[]
): TemplateDay => ({
  day,
  role: "noge",
  priority: 1,
  heavyGrip: false,
  title,
  blocks,
})

/** Deload nedelja 1 (Sistem 9.2): D1, D2, D4, D6; D3, D5, D7 odmor. */
function deload1(template: TemplateId): TemplateWeek {
  const beast = template === "beast"
  // 9.4 Beast: D1 sve vežbe po 2 serije, D6 samo 1 krug.
  const d1Sets = beast ? 2 : 3
  return {
    index: 1,
    phase: "Deload 1",
    rounding: "ceil",
    days: [
      upper(
        1,
        1,
        "Deload: AZ, zgib, propadanje",
        [
          straight(2, "apsolutni_zgib", 0.5, sec(150)),
          straight(d1Sets, "zgib", 0.5, sec(180)),
          straight(d1Sets, "propadanje", 0.5, sec(180)),
        ],
        true
      ),
      legs(2, "Deload: noge + ABS lagano", [
        straight(3, "bugarski_cucanj", 0.3, sec(60)),
        straight(3, "cucanj", 0.4, sec(60)),
        straight(3, "glute_bridge", 0.4, sec(60)),
        absPlaceholder(1, {
          template: "deload",
          templateWeek: 1,
          intensity: "lagano",
        }),
      ]),
      upper(4, 2, "Deload: superseti", [
        superset(3, [at("neutralni_zgib", 0.3), at("sklek", 0.3)], sec(120)),
        superset(
          3,
          [at("australijski_zgib", 0.3), at("incline_sklek", 0.3)],
          sec(120)
        ),
      ]),
      upper(6, 3, "Deload: EMOM 60s", [
        {
          kind: "emom",
          label: beast ? "EMOM 60s, 1 krug" : "EMOM 60s, 2 kruga",
          intervalSec: 60,
          rounds: beast ? 1 : 2,
          items: [
            at("zgib", 0.2),
            at("sklek", 0.2),
            at("propadanje", 0.2),
            at("australijski_zgib", 0.2),
          ],
          // Svaki interval sledeća vežba (krug = 4 intervala), D20-engine.
          meta: { rotate: true },
        },
      ]),
    ],
  }
}

/** Deload nedelja 2 (Sistem 9.3): D8, D9, D11, D12; D10, D13, D14 odmor. */
function deload2(template: TemplateId): TemplateWeek {
  // 9.4 Zimski: u D8 jedna serija više na 60% (Z i P).
  const d8Sets = template === "zimski" ? 4 : 3
  const d9: BlockSpec[] = [
    straight(3, "bugarski_cucanj", 0.4, sec(60)),
    straight(3, "skok_cucanj", 0.4, sec(60)),
    straight(3, "glute_bridge", 0.45, sec(60)),
  ]
  if (template === "beast") {
    // 9.4 Beast: burpi se vraća u deload nedelji 2, 1 krug EMOM-a sa 20% BUR (D20-engine).
    d9.push({
      kind: "emom",
      label: "EMOM 60s, burpi 1 krug",
      intervalSec: 60,
      rounds: 1,
      items: [at("burpi", 0.2)],
    })
  }
  d9.push(
    hiitPlaceholder(1, {
      template: "deload",
      templateWeek: 2,
      intensity: "pola",
    })
  )
  return {
    index: 2,
    phase: "Deload 2",
    rounding: "ceil",
    days: [
      upper(
        1,
        1,
        "Deload: AZ, zgib, propadanje, sklek",
        [
          straight(2, "apsolutni_zgib", 0.6, sec(150)),
          straight(d8Sets, "zgib", 0.6, sec(240)),
          straight(d8Sets, "propadanje", 0.6, sec(240)),
          straight(2, "sklek", 0.5, sec(180)),
        ],
        true
      ),
      legs(2, "Deload: noge + ½ HIIT", d9),
      upper(4, 2, "Otvarač", [
        straight(2, "zgib", 0.7, sec(240, 300)),
        straight(2, "propadanje", 0.7, sec(240, 300)),
        straight(2, "sklek", 0.6, sec(240, 300)),
        straight(2, "australijski_zgib", 0.6, sec(240, 300)),
        {
          kind: "tekst",
          text: "Proba beep ritma: zgib EMOM 60s, nivoi 1 → 5 (1 ponavljanje u 1. intervalu, 2 u 2. … 5 u 5.).",
          exercise: "zgib",
          meta: { beepIntervalSec: 60, levels: 5 },
        },
      ]),
      upper(5, 3, "Lagano + mobilnost", [
        straight(2, "zgib", 0.3, sec(90)),
        straight(2, "propadanje", 0.3, sec(90)),
        straight(2, "sklek", 0.3, sec(90)),
        straight(2, "australijski_zgib", 0.3, sec(90)),
        { kind: "tekst", text: "Mobilnost", exercise: "mobilnost" },
      ]),
    ],
  }
}

/**
 * Deload posle šablona (Sistem 9.2–9.4): dve nedelje po 4 dana treninga.
 * Letnji: standardno (AZ ostaje u oba dana). Beast: D1 po 2 serije, D6 1 krug, burpi u nedelji 2.
 * Zimski: D8 jedna serija više na 60%. Guma se prenosi kroz maxeve (`band`).
 */
export function getDeload(templateId: TemplateId): TemplateWeek[] {
  return [deload1(templateId), deload2(templateId)]
}
