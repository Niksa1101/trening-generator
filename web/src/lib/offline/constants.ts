// Zajedničke konstante offline sloja (TECH §7). Uvozi ih i service worker (`src/app/sw.ts`),
// zato ovaj fajl nema druge uvoze.

/** Stranica koju SW vraća za navigaciju bez mreže i bez keša (precache). */
export const OFFLINE_URL = "/offline"

/** Runtime keševi SW-a sa podacima korisnika (brišu se pri odjavi i na 401). */
export const CACHE_NAMES = {
  todayApi: "trening-today-api",
  pages: "trening-pages",
} as const

/** Prefiks svih keševa sa podacima korisnika (precache app shell-a ga nema). */
export const USER_CACHE_PREFIX = "trening-"

/** Header koji SW dodaje odgovoru iz keša (klijent tako zna da server nije odgovorio). */
export const SW_CACHE_HEADER = "x-sw-cache"

/** Timeout mreže za `NetworkFirst` (s). */
export const NETWORK_TIMEOUT_SECONDS = 3

/** URL service worker-a (route handler `src/app/serwist/[path]/route.ts`). */
export const SW_URL = "/serwist/sw.js"
