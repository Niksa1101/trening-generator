import { expect, type Page, test } from "@playwright/test"

import { E2E_BASE_URL, seedCredentials } from "./support/env"
import {
  closeE2ePool,
  doneSetCount,
  lockoutRow,
  resetAuthAndCloseCycles,
  resetE2eState,
  shiftActiveCycleToToday,
  todayBelgrade,
  twoFactorEnabled,
} from "./support/state"
import {
  collectConsoleErrors,
  fillSecret,
  freshTotp,
  recordedLayoutIssues,
  setupTwoFactor,
  shot,
  submitLogin,
  writeLayoutReport,
} from "./support/ui"

// E2E smoke (TECH §9.3, D63-m6): login → obavezan 2FA → odjava → login + TOTP → čarobnjak →
// testovi (Letnji, Sistem 7.1) → zaključavanje → Danas → čekiranje → offline čekiranje → sync.
// Uz to: lakat ciklus i /lakat, brute-force lockout, 2FA kapija za stranice i API, headeri.

const creds = seedCredentials()

/** Letnji maxevi iz Sistema 7.1 (isti kao golden fixture). */
const LETNJI: [code: string, value: number][] = [
  ["AZ", 11],
  ["Z", 45],
  ["Zs", 51],
  ["N", 35],
  ["A", 50],
  ["P", 60],
  ["Ps", 70],
  ["S", 86],
  ["B", 20],
]

/** Stranice iz `(app)` koje bez 2FA moraju da vode na /podesavanja/2fa (F1 PK). */
const APP_PAGES = [
  "/danas",
  "/plan",
  "/plan/1",
  "/plan/dan/2026-01-01",
  "/lakat",
  "/istorija",
  "/istorija/00000000-0000-4000-8000-000000000000",
  "/podesavanja",
  "/podesavanja/sesije",
  "/test-nedelja",
  "/novi-ciklus",
]

test.describe.configure({ mode: "serial" })

test.beforeAll(async () => {
  await resetE2eState()
})

test.afterAll(async () => {
  writeLayoutReport()
  await closeE2ePool()
})

/** Unos rezultata jednog testa na test nedelji (sekcija po kodu testa). */
async function enterTest(page: Page, code: string, value: number) {
  const section = page.locator("section").filter({
    has: page.locator("h3 > span.font-mono", {
      hasText: new RegExp(`^${code}$`),
    }),
  })
  await section.getByRole("textbox").first().fill(String(value))
  await section.getByRole("button", { name: "Sačuvaj" }).click()
  await expect(section.getByText("nije uneto")).toHaveCount(0)
}

async function wizardNext(page: Page) {
  await page.getByRole("button", { name: /Dalje/ }).click()
}

/** Prvi nečekiran kvadratić serije na stranici. */
function firstOpenSet(page: Page) {
  return page
    .locator('button[aria-label^="Serija "][aria-pressed="false"]')
    .first()
}

test("glavni tok: 2FA, ciklus, Danas, offline čekiranje i sync", async ({
  page,
  context,
}) => {
  await context.setExtraHTTPHeaders({ "x-forwarded-for": "10.63.0.1" })
  const consoleLog = collectConsoleErrors(page)

  // 1. Bez sesije → /login.
  await page.goto("/danas")
  await expect(page).toHaveURL(/\/login$/)
  await expect(page.getByRole("heading", { name: "Prijava" })).toBeVisible()
  await shot(page, "01-login")

  // 2. Lozinka (2FA još nije uključen) → samo /podesavanja/2fa.
  await submitLogin(page, creds.username, creds.password)
  await expect(page).toHaveURL(/\/podesavanja\/2fa$/)
  expect(await twoFactorEnabled(creds.username)).toBe(false)

  // 2a. 2FA kapija: nijedna (app) stranica ni API ne vraća podatke bez 2FA (F1 PK).
  for (const path of APP_PAGES) {
    const res = await page.request.get(path, { maxRedirects: 0 })
    expect(res.status(), path).toBe(307)
    expect(res.headers().location ?? "", path).toMatch(/\/podesavanja\/2fa$/)
  }
  for (const path of ["/api/today", "/api/export"]) {
    const res = await page.request.get(path)
    expect(res.status(), path).toBe(403)
  }
  const sync = await page.request.post("/api/sync", {
    headers: { origin: E2E_BASE_URL, "content-type": "application/json" },
    data: { items: [] },
  })
  expect(sync.status()).toBe(403)

  // 3. Podešavanje 2FA kroz UI: QR + ručni ključ → kod → 10 backup kodova.
  const { secret, code: setupCode } = await setupTwoFactor(
    page,
    creds.password,
    { qr: "02-2fa-podesavanje", codes: "03-2fa-backup-kodovi" }
  )
  expect(await twoFactorEnabled(creds.username)).toBe(true)

  // 4. Odjava → login + TOTP.
  await page.getByRole("button", { name: "Odjava" }).click()
  await expect(page).toHaveURL(/\/login$/)
  await page.goto("/login")
  await submitLogin(page, creds.username, creds.password)
  await expect(page).toHaveURL(/\/login\/2fa$/)
  await shot(page, "04-login-2fa")
  await fillSecret(
    page.getByLabel("Kod", { exact: true }),
    await freshTotp(page, secret, setupCode)
  )
  await expect(page).toHaveURL(/\/danas$/)
  await expect(page.getByRole("heading", { name: "Danas" })).toBeVisible()

  // 5. Čarobnjak: Izgled, bez lakta, podrazumevani raspored, početak danas.
  await page.goto("/novi-ciklus")
  await expect(page.getByText(/Korak 1 od 4/)).toBeVisible()
  await page.getByRole("radio", { name: /Izgled/ }).check()
  await shot(page, "05-carobnjak-1-cilj")
  await wizardNext(page)
  await expect(page.getByText(/Korak 2 od 4/)).toBeVisible()
  await page.getByRole("radio", { name: /^Ne/ }).check()
  await shot(page, "06-carobnjak-2-lakat")
  await wizardNext(page)
  await expect(page.getByText(/Korak 3 od 4: Raspored/)).toBeVisible()
  await shot(page, "07-carobnjak-3-raspored")
  await wizardNext(page)
  await expect(page.getByText(/Korak 4 od 4: Datum/)).toBeVisible()
  const today = todayBelgrade()
  await page.getByLabel("Prvi dan test nedelje").fill(today)
  await shot(page, "08-carobnjak-4-datum")
  await page.getByRole("button", { name: "Napravi ciklus" }).click()
  await expect(page).toHaveURL(/\/test-nedelja$/)

  // 6. Test nedelja: maxevi Letnjeg (Sistem 7.1).
  for (const [code, value] of LETNJI) await enterTest(page, code, value)
  await expect(page.getByText("Nedostaje za plan")).toHaveCount(0)
  await shot(page, "09-test-nedelja")

  // 7. Zaključavanje → plan.
  await page.getByRole("button", { name: "Zaključaj maxeve" }).click()
  await page.getByRole("button", { name: "Zaključaj i generiši" }).click()
  await expect(page).toHaveURL(/\/danas$/, { timeout: 30_000 })

  // 8. Danas = prvi upper trening dan (datumi ciklusa pomereni u e2e bazi).
  await shiftActiveCycleToToday()
  await page.goto("/danas")
  const firstSet = firstOpenSet(page)
  await expect(firstSet).toBeVisible()

  // 9. Čekiranje serije (online) → set_log u bazi, tajmer pauze.
  const before = await doneSetCount()
  await firstSet.click()
  await expect(
    page.locator('button[aria-label^="Serija "][aria-pressed="true"]')
  ).toHaveCount(1)
  await expect.poll(doneSetCount).toBe(before + 1)
  const timer = page.locator('section[aria-label^="Pauza:"]')
  if (!(await timer.isVisible().catch(() => false))) {
    // Superset/kompleks: pauza kreće posle kruga; tajmer se pokreće dugmetom bloka.
    await page.getByRole("button", { name: /Tajmer pauze/ }).first().click()
  }
  await expect(timer).toBeVisible()
  // Plutajući tajmer ne sme da pokrije donju navigaciju.
  const nav = page.getByRole("navigation", { name: "Glavna navigacija" })
  const timerBox = (await timer.boundingBox())!
  const navBox = (await nav.boundingBox())!
  expect(timerBox.y + timerBox.height).toBeLessThanOrEqual(navBox.y + 1)
  await shot(page, "10-danas-tajmer", { fullPage: false })
  await shot(page, "11-danas-cela-strana")
  await page.getByRole("button", { name: "Zatvori tajmer" }).click()

  // 10. Service worker kontroliše stranicu; /danas i /api/today su u kešu.
  await page.evaluate(async () => {
    await navigator.serviceWorker.ready
  })
  await page.reload()
  await expect
    .poll(() => page.evaluate(() => !!navigator.serviceWorker.controller))
    .toBe(true)
  await expect
    .poll(() =>
      page.evaluate(async () => {
        const pages = await (await caches.open("trening-pages")).keys()
        const api = await (await caches.open("trening-today-api")).keys()
        return pages.length > 0 && api.length > 0
      })
    )
    .toBe(true)

  // 11. Offline čekiranje → indikator "(1)" → reload offline → stanje iz outboxa.
  consoleLog.expectOffline(true)
  await context.setOffline(true)
  const offlineSet = firstOpenSet(page)
  const offlineLabel = await offlineSet.getAttribute("aria-label")
  await offlineSet.click()
  const pending = page.getByRole("button", { name: /Nije sinhronizovano: 1/ })
  await expect(pending).toBeVisible()
  expect(await doneSetCount()).toBe(before + 1)
  await page.reload()
  await expect(page.getByTestId("offline-notice")).toBeVisible()
  await expect(
    page.locator(
      `button[aria-label^="${offlineLabel!.split(":")[0]}:"][aria-pressed="true"]`
    )
  ).not.toHaveCount(0)
  await expect(pending).toBeVisible()
  await shot(page, "12-danas-offline")

  // 12. Povratak mreže → sync → indikator nestaje, red u bazi.
  await context.setOffline(false)
  await expect(pending).toBeHidden({ timeout: 30_000 })
  await expect.poll(doneSetCount, { timeout: 15_000 }).toBe(before + 2)
  consoleLog.expectOffline(false)
  // Tajmer pauze (pokrenut offline čekiranjem) bi pokrio sadržaj ostalih screenshotova.
  const closeTimer = page.getByRole("button", { name: "Zatvori tajmer" })
  if (await closeTimer.isVisible().catch(() => false)) await closeTimer.click()

  // 13. Ostale stranice (vizuelna provera).
  await page.goto("/plan")
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible()
  await shot(page, "13-plan")
  await page.goto("/plan/2")
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible()
  await shot(page, "14-nedelja")
  await page.goto(`/plan/dan/${today}`)
  const formulaTrigger = page
    .getByRole("button", { name: /prikaži formulu/ })
    .first()
  await formulaTrigger.click()
  await expect(page.getByRole("dialog")).toBeVisible()
  await shot(page, "15-dan-formula", { fullPage: false })
  await page.keyboard.press("Escape")
  await page.goto("/podesavanja")
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible()
  // Korisničko ime (lokalna test vrednost) se ne snima.
  await shot(page, "16-podesavanja", {
    mask: [page.getByText(/^Prijavljen kao/)],
  })

  expect(consoleLog.errors, consoleLog.errors.join("\n")).toEqual([])
})

test("lakat ciklus kroz čarobnjak i /lakat", async ({ page, context }) => {
  await context.setExtraHTTPHeaders({ "x-forwarded-for": "10.63.0.2" })
  const consoleLog = collectConsoleErrors(page)
  // Prethodni ciklus (ako postoji) → prekinut, da se vidi u istoriji; 2FA ispočetka.
  await resetAuthAndCloseCycles()

  await page.goto("/login")
  await submitLogin(page, creds.username, creds.password)
  await setupTwoFactor(page, creds.password)

  await page.goto("/istorija")
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible()
  await shot(page, "17-istorija")

  await page.goto("/novi-ciklus")
  await page.getByRole("radio", { name: /Izgled/ }).check()
  await wizardNext(page)
  await page.getByRole("radio", { name: /Da, uključi/ }).check()
  await expect(page.getByText(/Korak 2 od 5/)).toBeVisible()
  await shot(page, "18-carobnjak-lakat-da")
  await wizardNext(page)
  await expect(page.getByText(/Korak 3 od 5: Tolerisani volumen/)).toBeVisible()
  await page.getByLabel("Po seriji").first().fill("5")
  await page.getByLabel("Ukupno").first().fill("40")
  await shot(page, "19-carobnjak-tolerisano")
  await wizardNext(page)
  await expect(page.getByText(/Korak 4 od 5: Raspored/)).toBeVisible()
  await shot(page, "20-carobnjak-lakat-raspored")
  await wizardNext(page)
  await page.getByLabel("Prvi dan test nedelje").fill(todayBelgrade())
  await page.getByRole("button", { name: "Napravi ciklus" }).click()
  await expect(page).toHaveURL(/\/test-nedelja$/)
  await shot(page, "21-test-nedelja-lakat")

  // Lakat test nedelja: vuča sa 2 u rezervi; AZ, P, beep Z/P se ne testiraju.
  for (const [code, value] of [
    ["Z", 20],
    ["A", 30],
    ["S", 40],
    ["B", 15],
  ] as const) {
    await enterTest(page, code, value)
  }
  await page.getByRole("button", { name: "Zaključaj maxeve" }).click()
  await page.getByRole("button", { name: "Zaključaj i generiši" }).click()
  await expect(page).toHaveURL(/\/danas$/, { timeout: 30_000 })

  await page.goto("/lakat")
  await expect(page.getByRole("heading", { level: 1 })).toBeVisible()
  await expect(page.getByText(/L0/).first()).toBeVisible()
  await shot(page, "22-lakat")

  expect(consoleLog.errors, consoleLog.errors.join("\n")).toEqual([])
})

test("brute-force: 5 pogrešnih lozinki zaključava username", async ({
  page,
  context,
}) => {
  const consoleLog = collectConsoleErrors(page)
  // Nepostojeći username: seed nalog se ne zaključava, a odgovor je isti kao za pravi nalog.
  const victim = "e2e_nepostojeci_nalog"
  await page.goto("/login")
  for (let i = 1; i <= 5; i++) {
    // Svaki pokušaj sa druge adrese: zaključavanje je po username-u, ne po IP-u.
    await context.setExtraHTTPHeaders({ "x-forwarded-for": `10.63.1.${i}` })
    await submitLogin(page, victim, `pogresna-lozinka-${i}`)
    await expect(page.locator('[data-slot="alert"]')).toHaveText(
      "Pogrešni podaci za prijavu"
    )
  }
  const row = await lockoutRow(victim)
  expect(row?.lockouts).toBe(1)
  expect(row?.lockedUntil?.getTime() ?? 0).toBeGreaterThan(Date.now())

  await context.setExtraHTTPHeaders({ "x-forwarded-for": "10.63.1.6" })
  await submitLogin(page, victim, "jos-jedna-lozinka")
  await expect(page.locator('[data-slot="alert"]')).toHaveText(
    "Previše pokušaja, pokušaj kasnije"
  )
  await shot(page, "23-login-zakljucano")

  // 401/429 su očekivani odgovori, ne greške stranice.
  const unexpected = consoleLog.errors.filter(
    (e) => !/status of (401|429)/.test(e)
  )
  expect(unexpected, unexpected.join("\n")).toEqual([])
})

test("security headeri (TECH §6.5) u produkcionom odgovoru", async ({
  request,
}) => {
  const res = await request.get("/login")
  expect(res.status()).toBe(200)
  const h = res.headers()
  const csp = h["content-security-policy"] ?? ""
  expect(csp).toMatch(/script-src 'self' 'nonce-[^']+' 'strict-dynamic'/)
  for (const part of [
    "default-src 'self'",
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' data: blob:",
    "connect-src 'self'",
    "worker-src 'self'",
    "manifest-src 'self'",
    "frame-ancestors 'none'",
    "base-uri 'self'",
    "form-action 'self'",
    "object-src 'none'",
  ]) {
    expect(csp).toContain(part)
  }
  expect(csp).not.toContain("unsafe-eval")
  expect(h["strict-transport-security"]).toBe(
    "max-age=63072000; includeSubDomains; preload"
  )
  expect(h["x-content-type-options"]).toBe("nosniff")
  expect(h["x-frame-options"]).toBe("DENY")
  expect(h["referrer-policy"]).toBe("strict-origin-when-cross-origin")
  expect(h["permissions-policy"]).toBe(
    "camera=(), microphone=(), geolocation=(), payment=()"
  )
  expect(h["cross-origin-opener-policy"]).toBe("same-origin")
  expect(h["x-powered-by"]).toBeUndefined()

  // API bez sesije: 401, isti statični headeri.
  const api = await request.get("/api/today")
  expect(api.status()).toBe(401)
  expect(api.headers()["x-frame-options"]).toBe("DENY")
  // POST bez Origin-a: 403 (CSRF, §6.6).
  const sync = await request.post("/api/sync", { data: { items: [] } })
  expect(sync.status()).toBe(403)
})

test.afterAll(() => {
  const issues = recordedLayoutIssues()
  if (issues.length > 0) {
    console.log(`Raspored: ${issues.length} nalaza (layout-report.json)`)
  }
})
