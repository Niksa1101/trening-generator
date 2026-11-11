import { createHash, timingSafeEqual } from "node:crypto"

// Zaštita cron ruta: `Authorization: Bearer <CRON_SECRET>` (Vercel Cron šalje taj header).

/** Najkraća prihvaćena tajna; kraća (ili nepostojeća) isključuje cron rute. */
export const CRON_SECRET_MIN_LENGTH = 16

function digest(value: string): Buffer {
  return createHash("sha256").update(value).digest()
}

/** Poređenje u konstantnom vremenu (heš izjednačava dužine). */
export function isAuthorizedCron(
  header: string | null,
  secret: string | undefined
): boolean {
  if (!secret || secret.length < CRON_SECRET_MIN_LENGTH || !header) return false
  return timingSafeEqual(digest(header), digest(`Bearer ${secret}`))
}
