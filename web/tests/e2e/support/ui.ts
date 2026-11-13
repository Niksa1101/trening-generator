import { mkdirSync, writeFileSync } from "node:fs"
import path from "node:path"

import { expect, type Locator, type Page } from "@playwright/test"

import { totp } from "../../helpers/totp"

// UI pomoćne funkcije za e2e: unos tajni bez traga u izveštaju, prijava, 2FA, screenshotovi uz
// proveru rasporeda (horizontalni scroll, dodirne mete < 44px) i greške iz konzole.

export const SCREENSHOT_DIR = path.join("test-results", "screenshots")

/**
 * Upis vrednosti bez `fill(value)`: Playwright naziv koraka sadrži vrednost, a ovde ide preko
 * `evaluate` (argument se ne prikazuje u izveštaju/listi). React vidi promenu kroz nativni setter.
 */
export async function fillSecret(locator: Locator, value: string): Promise<void> {
  await locator.click()
  await locator.evaluate((el, v) => {
    const input = el as HTMLInputElement
    const setter = Object.getOwnPropertyDescriptor(
      HTMLInputElement.prototype,
      "value"
    )?.set
    setter?.call(input, v)
    input.dispatchEvent(new Event("input", { bubbles: true }))
    input.dispatchEvent(new Event("change", { bubbles: true }))
  }, value)
}

/** Unos korisničkog imena i lozinke na /login i slanje forme. */
export async function submitLogin(
  page: Page,
  username: string,
  password: string
): Promise<void> {
  await fillSecret(page.getByLabel("Korisničko ime"), username)
  await fillSecret(page.getByLabel("Lozinka"), password)
  await page.getByRole("button", { name: "Prijavi se" }).click()
}

/** TOTP kod koji nije isti kao prethodno upotrebljen (čeka sledeći prozor od 30 s ako treba). */
export async function freshTotp(
  page: Page,
  secret: string,
  previous?: string
): Promise<string> {
  let code = totp(secret)
  while (previous && code === previous) {
    await page.waitForTimeout(1000)
    code = totp(secret)
  }
  return code
}

/**
 * Obavezno podešavanje 2FA kroz UI (F1.2): lozinka → QR + ručni ključ → kod → backup kodovi.
 * Vraća TOTP tajnu pročitanu iz ručnog ključa na stranici. Opcioni screenshotovi (maskirani).
 */
export async function setupTwoFactor(
  page: Page,
  password: string,
  shots?: { qr: string; codes: string }
): Promise<{ secret: string; code: string }> {
  await expect(page).toHaveURL(/\/podesavanja\/2fa$/)
  await fillSecret(page.getByLabel("Lozinka"), password)
  await page.getByRole("button", { name: "Nastavi" }).click()

  const qr = page.getByRole("img", { name: /QR kod/ })
  await expect(qr).toBeVisible()
  const keyBox = page.locator("code").filter({ hasText: /[A-Z2-7]{4}/ })
  const secret = ((await keyBox.textContent()) ?? "").replace(/\s+/g, "")
  expect(secret.length).toBeGreaterThanOrEqual(16)
  if (shots) await shot(page, shots.qr, { mask: [qr, keyBox] })

  const code = totp(secret)
  await fillSecret(page.getByLabel("Kod iz aplikacije"), code)
  // input-otp šalje formu sam (onComplete); dugme je rezerva.
  const heading = page.getByText("3. Backup kodovi")
  if (!(await heading.isVisible().catch(() => false))) {
    await page
      .getByRole("button", { name: "Potvrdi i uključi" })
      .click({ timeout: 2000 })
      .catch(() => undefined)
  }
  await expect(heading).toBeVisible()
  const codes = page.locator("ol li.select-all")
  await expect(codes).toHaveCount(10)
  if (shots) await shot(page, shots.codes, { mask: [page.locator("ol").first()] })
  await page.getByRole("button", { name: "Sačuvao sam kodove, nastavi" }).click()
  await expect(page).toHaveURL(/\/danas$/)
  return { secret, code }
}

/** Login + TOTP kroz UI (2FA već uključen). */
export async function loginWithTotp(
  page: Page,
  creds: { username: string; password: string },
  secret: string,
  previousCode?: string
): Promise<string> {
  await page.goto("/login")
  await submitLogin(page, creds.username, creds.password)
  await expect(page).toHaveURL(/\/login\/2fa$/)
  const code = await freshTotp(page, secret, previousCode)
  await fillSecret(page.getByLabel("Kod", { exact: true }), code)
  await expect(page).toHaveURL(/\/danas$/)
  return code
}

// ---------------------------------------------------------------------------
// Screenshotovi i provera rasporeda
// ---------------------------------------------------------------------------

export interface LayoutIssue {
  page: string
  kind: "horizontal-scroll" | "small-target" | "overlap-nav"
  detail: string
}

const layoutIssues: LayoutIssue[] = []

export function recordedLayoutIssues(): LayoutIssue[] {
  return layoutIssues
}

/** Dodirne mete < 44px (vidljive, bez inline linkova u tekstu i sr-only elemenata). */
async function smallTargets(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const out: string[] = []
    const sel =
      'a[href], button, select, textarea, input:not([type="hidden"]):not([type="radio"]):not([type="checkbox"]), [role="button"], label:has(> input[type="radio"]), label:has(input[role="switch"])'
    for (const el of Array.from(document.querySelectorAll<HTMLElement>(sel))) {
      const r = el.getBoundingClientRect()
      if (r.width === 0 || r.height === 0) continue
      const style = getComputedStyle(el)
      if (style.visibility === "hidden" || style.display === "none") continue
      if (el.closest(".sr-only, [aria-hidden='true'], [data-slot='input-otp']"))
        continue
      // Inline link u rečenici (WCAG 2.5.8 izuzetak).
      if (el.tagName === "A" && el.parentElement?.tagName === "P") continue
      if (r.width < 43.5 || r.height < 43.5) {
        const name = (
          el.getAttribute("aria-label") ??
          el.textContent ??
          el.tagName
        )
          .trim()
          .slice(0, 40)
        out.push(
          `${el.tagName.toLowerCase()} "${name}" ${Math.round(r.width)}×${Math.round(r.height)}`
        )
      }
    }
    return out
  })
}

export interface ShotOptions {
  fullPage?: boolean
  mask?: Locator[]
}

/** Screenshot u `test-results/screenshots/<name>.png` + provera rasporeda za tu stranicu. */
export async function shot(
  page: Page,
  name: string,
  options: ShotOptions = {}
): Promise<void> {
  mkdirSync(SCREENSHOT_DIR, { recursive: true })
  // Animacije (dijalozi, toast) da se slegnu.
  await page.waitForTimeout(400)
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - window.innerWidth
  )
  if (overflow > 0) {
    layoutIssues.push({
      page: name,
      kind: "horizontal-scroll",
      detail: `scrollWidth veći za ${overflow}px`,
    })
  }
  for (const t of await smallTargets(page)) {
    layoutIssues.push({ page: name, kind: "small-target", detail: t })
  }
  const file = path.join(SCREENSHOT_DIR, `${name}.png`)
  const viewport = page.viewportSize()
  if ((options.fullPage ?? true) && viewport) {
    // Cela strana kroz visok viewport: `fullPage` bi fiksnu donju navigaciju nacrtao usred slike.
    const height = await page.evaluate(
      () => document.documentElement.scrollHeight
    )
    if (height > viewport.height * 2) {
      // Duga strana: i delovi po visini ekrana (čitljivi pri pregledu), u `parts/`.
      mkdirSync(path.join(SCREENSHOT_DIR, "parts"), { recursive: true })
      const parts = Math.ceil(height / viewport.height)
      for (let i = 0; i < parts; i++) {
        await page.evaluate((y) => window.scrollTo(0, y), i * viewport.height)
        await page.waitForTimeout(100)
        await page.screenshot({
          path: path.join(SCREENSHOT_DIR, "parts", `${name}-${i + 1}.png`),
          mask: options.mask,
          animations: "disabled",
        })
      }
      await page.evaluate(() => window.scrollTo(0, 0))
    }
    if (height > viewport.height) {
      await page.setViewportSize({ width: viewport.width, height })
      await page.waitForTimeout(200)
    }
    try {
      await page.screenshot({ path: file, mask: options.mask, animations: "disabled" })
    } finally {
      await page.setViewportSize(viewport)
    }
    return
  }
  await page.screenshot({ path: file, mask: options.mask, animations: "disabled" })
}

export function writeLayoutReport(): void {
  mkdirSync(SCREENSHOT_DIR, { recursive: true })
  writeFileSync(
    path.join(SCREENSHOT_DIR, "layout-report.json"),
    JSON.stringify(layoutIssues, null, 2)
  )
}

/** Greške iz konzole i `pageerror` (CSP i ostale), uz filter očekivanih offline grešaka. */
export function collectConsoleErrors(page: Page): {
  errors: string[]
  expectOffline: (on: boolean) => void
} {
  const errors: string[] = []
  let offline = false
  page.on("console", (msg) => {
    if (msg.type() !== "error") return
    const text = msg.text()
    if (offline && /ERR_INTERNET_DISCONNECTED|Failed to fetch|net::ERR/.test(text))
      return
    errors.push(text)
  })
  page.on("pageerror", (err) => errors.push(`pageerror: ${err.message}`))
  return {
    errors,
    expectOffline: (on) => {
      offline = on
    },
  }
}
