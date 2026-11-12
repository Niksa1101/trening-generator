/// <reference lib="esnext" />
/// <reference lib="webworker" />
// Service worker (TECH §7, PRD F12). Gradi ga `@serwist/turbopack` (esbuild) u route handleru
// `src/app/serwist/[path]/route.ts`; tipove proverava `tsconfig.sw.json`.
//
// - Precache: app shell (Next statika, `public/`) i offline stranica.
// - `GET /api/today` i navigacija na `/danas`: NetworkFirst (3 s), keš samo za 200.
// - Ostale navigacije i `/api/*`: NetworkOnly (bez keša); navigacija bez mreže → `/offline`.
// - POST (server akcije, `/api/sync`) SW ne dira; `/api/auth/*`, `/api/sync`, `/api/export` se
//   nikad ne keširaju.
import {
  CacheableResponsePlugin,
  NetworkFirst,
  NetworkOnly,
  type PrecacheEntry,
  Serwist,
  type SerwistGlobalConfig,
  type SerwistPlugin,
} from "serwist"

import {
  CACHE_NAMES,
  NETWORK_TIMEOUT_SECONDS,
  OFFLINE_URL,
  SW_CACHE_HEADER,
} from "../lib/offline/constants"

declare global {
  interface WorkerGlobalScope extends SerwistGlobalConfig {
    __SW_MANIFEST: (PrecacheEntry | string)[] | undefined
  }
}

declare const self: ServiceWorkerGlobalScope

/** Odgovor iz keša dobija header, da klijent zna da server nije odgovorio. */
const markCached: SerwistPlugin = {
  async cachedResponseWillBeUsed({ cachedResponse }) {
    if (!cachedResponse) return cachedResponse
    const headers = new Headers(cachedResponse.headers)
    headers.set(SW_CACHE_HEADER, "1")
    return new Response(await cachedResponse.blob(), {
      status: cachedResponse.status,
      statusText: cachedResponse.statusText,
      headers,
    })
  },
}

const only200 = new CacheableResponsePlugin({ statuses: [200] })

const serwist = new Serwist({
  precacheEntries: self.__SW_MANIFEST,
  skipWaiting: true,
  clientsClaim: true,
  navigationPreload: false,
  runtimeCaching: [
    {
      matcher: ({ sameOrigin, url }) =>
        sameOrigin && url.pathname === "/api/today",
      handler: new NetworkFirst({
        cacheName: CACHE_NAMES.todayApi,
        networkTimeoutSeconds: NETWORK_TIMEOUT_SECONDS,
        plugins: [only200, markCached],
      }),
    },
    {
      // Ostali API (auth, sync, izvoz, cron): uvek mreža.
      matcher: ({ sameOrigin, url }) =>
        sameOrigin && url.pathname.startsWith("/api/"),
      handler: new NetworkOnly(),
    },
    {
      matcher: ({ request, sameOrigin, url }) =>
        sameOrigin && request.mode === "navigate" && url.pathname === "/danas",
      handler: new NetworkFirst({
        cacheName: CACHE_NAMES.pages,
        networkTimeoutSeconds: NETWORK_TIMEOUT_SECONDS,
        plugins: [only200],
      }),
    },
    {
      // Ostale app rute: bez keša; bez mreže → offline stranica (fallback).
      matcher: ({ request, sameOrigin }) =>
        sameOrigin && request.mode === "navigate",
      handler: new NetworkOnly(),
    },
  ],
  fallbacks: {
    entries: [
      {
        url: OFFLINE_URL,
        matcher: ({ request }) => request.destination === "document",
      },
    ],
  },
})

serwist.addEventListeners()
