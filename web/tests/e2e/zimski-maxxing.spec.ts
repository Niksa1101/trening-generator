import { expect, type Page, test } from "@playwright/test"

import {
  type BlockSpec,
  expandBlock,
  getTemplate,
  maxTable,
  type TestCode,
} from "../../src/lib/engine"

import { seedCredentials } from "./support/env"
import {
  activeCycleMaxes,
  closeE2ePool,
  injectPenaltyBlock,
  penaltyLogs,
  resetE2eState,
  shiftActiveCycleToTemplateDay,
  todayBelgrade,
} from "./support/state"
import {
  collectConsoleErrors,
  setupTwoFactor,
  shot,
  submitLogin,
  writeLayoutReport,
} from "./support/ui"

// Zimski MAXXING (D69-engine, D70-ui): ciklus "Povećanje maxa" kroz UI, datumi pomereni tako da
// je danas Dan 4 ned. 6 (penalty), pa vizuelna provera TH/BH, penalty (sa kaznenim serijama),
// piramida/JR i kružnog EMOM-a (sa pokrenutim tajmerom) na 375px.

const creds = seedCredentials()

/** Zimski maxevi iz Sistema 7.3 (isti kao golden fixture). */
const ZIMSKI: [code: string, value: number][] = [
  ["AZ", 3],
  ["Z", 16],
  ["Zs", 21],
  ["N", 15],
  ["A", 38],
  ["P", 40],
  ["Ps", 47],
  ["S", 58],
  ["B", 30],
]

test.describe.configure({ mode: "serial" })

test.beforeAll(async () => {
  await resetE2eState()
})

test.afterAll(async () => {
  writeLayoutReport()
  await closeE2ePool()
})

function testSection(page: Page, code: string) {
  return page.locator("section").filter({
    has: page.locator("h3 > span.font-mono", {
      hasText: new RegExp(`^${code}$`),
    }),
  })
}

function blockSection(page: Page, title: string | RegExp) {
  return page
    .locator("section")
    .filter({ has: page.getByRole("heading", { level: 3, name: title }) })
}

/** Penalty blok kakav engine daje na slotu 1 (Zimski ned. 6, Dan 4), sa maxevima ciklusa. */
function penaltyBlock(maxes: Record<string, number>) {
  const spec = getTemplate("zimski")
    .find((w) => w.index === 6)!
    .days.find((d) => d.day === 4)!
    .blocks.find((b): b is BlockSpec => b.kind === "penalty")!
  return expandBlock(
    spec,
    maxTable(maxes as Partial<Record<TestCode, number>>),
    { template: "zimski" }
  )
}

test("Zimski MAXXING: TH/BH, penalty, piramide i kružni EMOM", async ({
  page,
  context,
}) => {
  await context.setExtraHTTPHeaders({ "x-forwarded-for": "10.63.2.1" })
  const consoleLog = collectConsoleErrors(page)

  await page.goto("/login")
  await submitLogin(page, creds.username, creds.password)
  await setupTwoFactor(page, creds.password)

  // Čarobnjak: Povećanje maxa (Zimski), bez lakta, podrazumevani raspored, početak danas.
  await page.goto("/novi-ciklus")
  await page.getByRole("radio", { name: /Povećanje maxa/ }).check()
  await expect(
    page.getByText(/faza MAXXING iz originalnih podataka/)
  ).toBeVisible()
  await page.getByRole("button", { name: /Dalje/ }).click()
  await page.getByRole("radio", { name: /^Ne/ }).check()
  await page.getByRole("button", { name: /Dalje/ }).click()
  await expect(page.getByText(/Korak 3 od 4: Raspored/)).toBeVisible()
  await page.getByRole("button", { name: /Dalje/ }).click()
  await page.getByLabel("Prvi dan test nedelje").fill(todayBelgrade())
  await page.getByRole("button", { name: "Napravi ciklus" }).click()
  await expect(page).toHaveURL(/\/test-nedelja$/)

  for (const [code, value] of ZIMSKI) {
    const section = testSection(page, code)
    if ((await section.count()) === 0) continue
    await section.getByRole("textbox").first().fill(String(value))
    await section.getByRole("button", { name: "Sačuvaj" }).click()
    await expect(section.getByText("nije uneto")).toHaveCount(0)
  }
  await expect(page.getByText("Nedostaje za plan")).toHaveCount(0)
  await page.getByRole("button", { name: "Zaključaj maxeve" }).click()
  await page.getByRole("button", { name: "Zaključaj i generiši" }).click()
  await expect(page).toHaveURL(/\/danas$/, { timeout: 30_000 })

  // Danas = ned. 6, Dan 4 (penalty); spušteni blok → pravi penalty blok (samo e2e baza).
  const dates = await shiftActiveCycleToTemplateDay(6, 4)
  expect(dates["6-4"]).toBe(todayBelgrade())
  const pen = penaltyBlock(await activeCycleMaxes())
  expect(pen.kind).toBe("penalty")
  await injectPenaltyBlock(dates["6-4"], pen)

  // 1. Penalty dan: serija glavne vežbe → pauza 120s; kaznene serije brojačem.
  await page.goto("/danas")
  const penalty = blockSection(page, "Penalty serije")
  await expect(penalty).toBeVisible()
  await expect(penalty.getByText(/^Penalty set: Sklek$/)).toBeVisible()
  await penalty.locator('button[aria-label^="Serija 1:"]').click()
  const rest = page.locator('section[aria-label="Pauza: Penalty serije"]')
  await expect(rest).toBeVisible()
  await expect(rest.getByText(/^2:00$|^1:5\d$/)).toBeVisible()
  await penalty.locator('button[aria-label^="Serija 2:"]').click()
  const more = (n: number) =>
    penalty.getByRole("button", {
      name: `Kaznene serije posle ${n}. serije: više`,
    })
  await more(1).click()
  await more(1).click()
  await more(2).click()
  await expect(penalty.getByTestId("penalty-total")).toHaveText("Ukupno 3")
  await expect.poll(penaltyLogs).toEqual({ 0: 2, 1: 1 })
  // Kaznene serije ne pokreću tajmer i ne ulaze u status dana (2 serije glavne vežbe čekirane).
  await expect(
    page.getByRole("progressbar", { name: "Čekirane serije" })
  ).toHaveAttribute("aria-valuenow", "2")
  await shot(page, "30-maxxing-penalty-tajmer", { fullPage: false })
  await page.getByRole("button", { name: "Zatvori tajmer" }).click()
  await shot(page, "31-maxxing-penalty")

  // 2. Top + TH/BH: čekiran deo serije → odbrojavanje izdržaja 5s.
  await page.goto(`/plan/dan/${dates["6-1"]}`)
  const th = blockSection(page, "Serije sa izdržajem (TH 5s)")
  await expect(th.getByText("3 × (4 + 5s TH + 3 + 5s TH + 2)")).toBeVisible()
  await th.locator('button[aria-label^="Serija 1, deo 1:"]').click()
  const hold = page.locator('section[aria-label^="Izdržaj:"]')
  await expect(hold).toBeVisible()
  await expect(
    hold.getByText(/Izdržaj TH 5s \(gore\) · Sledeći deo: 3/)
  ).toBeVisible()
  await shot(page, "32-maxxing-top-th-bh")
  await page.getByRole("button", { name: "Zatvori tajmer" }).click()

  // 3. Piramide i JR: ručna štoperica active rest-a sa napomenom izdržaja.
  await page.goto(`/plan/dan/${dates["7-3"]}`)
  const pyramid = blockSection(page, "Piramida 3×(1–5–5–1)")
  await expect(pyramid.getByText("3 × (1…5…1, vrh 2×)")).toBeVisible()
  await pyramid.getByRole("button", { name: /Tajmer pauze/ }).click()
  await expect(
    page.locator('section[aria-label^="Pauza:"]').getByText("Zadržaj: 4s gore")
  ).toBeVisible()
  await shot(page, "33-maxxing-piramide-jr")
  await page.getByRole("button", { name: "Zatvori tajmer" }).click()

  // 4. Kružni EMOM: krug 1 vežba 1 iz šeme po krugovima.
  await page.goto(`/plan/dan/${dates["6-6"]}`)
  const emom = blockSection(page, "EMOM kružni ×5")
  await expect(emom.getByText("Krug 1–5: 9 / 8 / 8 / 7 / 6")).toBeVisible()
  await emom.getByRole("button", { name: /Pokreni EMOM/ }).click()
  const emomTimer = page.locator('section[aria-label^="EMOM:"]')
  await expect(emomTimer.getByText("Krug 1 / 5 · vežba 1 / 8")).toBeVisible({
    timeout: 15_000,
  })
  await expect(emomTimer.getByText(/Sada: Zgib 9/)).toBeVisible()
  await expect(emomTimer.getByText(/Sledeće: Propadanje 22/)).toBeVisible()
  await shot(page, "34-maxxing-emom-tajmer", { fullPage: false })
  await shot(page, "35-maxxing-emom-kruzni")
  await page.getByRole("button", { name: "Zatvori EMOM tajmer" }).click()

  expect(consoleLog.errors, consoleLog.errors.join("\n")).toEqual([])
})
