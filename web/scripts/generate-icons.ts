// Generiše PWA ikone (PRD F12) iz SVG-a: `pnpm icons`. Rezultat (`public/icons/*`) je u gitu,
// pa se skripta pokreće samo kad se ikona menja. `sharp` dolazi uz Next (nije direktna zavisnost).
import { mkdirSync, writeFileSync } from "node:fs"
import { createRequire } from "node:module"
import path from "node:path"

import { THEME_BACKGROUND, THEME_PRIMARY } from "../src/lib/offline/theme"

type Sharp = (input: Buffer) => {
  resize(w: number, h: number): { png(): { toBuffer(): Promise<Buffer> } }
}

const require = createRequire(import.meta.url)
const sharp = require(
  require.resolve("sharp", { paths: [path.dirname(require.resolve("next"))] })
) as Sharp

const OUT = path.join(process.cwd(), "public", "icons")

/** Figura na šipci za zgibove, u koordinatama 512 × 512. */
function glyph(color: string): string {
  return `
  <g fill="none" stroke="${color}" stroke-linecap="round" stroke-linejoin="round">
    <line x1="88" y1="128" x2="424" y2="128" stroke-width="30"/>
    <path d="M168 132 L214 270 M344 132 L298 270" stroke-width="28"/>
    <path d="M256 270 L256 372" stroke-width="64"/>
    <path d="M238 380 L220 446 M274 380 L292 446" stroke-width="28"/>
  </g>
  <circle cx="256" cy="212" r="40" fill="${color}"/>`
}

/** Obična ikona: zaobljen kvadrat (pregledač ne seče). */
function iconSvg(): string {
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">
  <rect width="512" height="512" rx="112" fill="${THEME_BACKGROUND}"/>
  ${glyph(THEME_PRIMARY)}
</svg>`
}

/** Maskable / apple-touch: puna pozadina, figura u sigurnoj zoni (80%). */
function fullBleedSvg(scale: number): string {
  const t = 256 * (1 - scale)
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">
  <rect width="512" height="512" fill="${THEME_BACKGROUND}"/>
  <g transform="translate(${t} ${t}) scale(${scale})">${glyph(THEME_PRIMARY)}</g>
</svg>`
}

async function png(svg: string, size: number, file: string): Promise<void> {
  const buf = await sharp(Buffer.from(svg)).resize(size, size).png().toBuffer()
  writeFileSync(path.join(OUT, file), buf)
  console.log(`${file} (${size}×${size}, ${buf.length} B)`)
}

async function main(): Promise<void> {
  mkdirSync(OUT, { recursive: true })
  const icon = iconSvg()
  const maskable = fullBleedSvg(0.7)
  const apple = fullBleedSvg(0.82)
  writeFileSync(path.join(OUT, "icon.svg"), icon)
  await png(icon, 192, "icon-192.png")
  await png(icon, 512, "icon-512.png")
  await png(maskable, 512, "icon-maskable-512.png")
  await png(apple, 180, "apple-touch-icon.png")
}

void main()
