import { randomUUID } from "node:crypto"

import { createSerwistRoute } from "@serwist/turbopack"

import { OFFLINE_URL } from "@/lib/offline/constants"

// Service worker (TECH §7, D58): Next 16 gradi Turbopack-om, pa `@serwist/next` (webpack plugin)
// ne radi; `@serwist/turbopack` gradi `src/app/sw.ts` esbuild-om u statičkoj ruti
// `/serwist/sw.js` (prerender pri `next build`). `Service-Worker-Allowed: /` dozvoljava opseg `/`.

/** Revizija offline stranice u precache-u: nova pri svakom build-u. */
const revision = randomUUID()

export const { dynamic, dynamicParams, revalidate, generateStaticParams, GET } =
  createSerwistRoute({
    swSrc: "src/app/sw.ts",
    useNativeEsbuild: true,
    additionalPrecacheEntries: [{ url: OFFLINE_URL, revision }],
    // App shell: Next statika (JS, CSS, fontovi) i `public/` (ikone).
    globPatterns: [
      ".next/static/**/*.{js,css,woff2,png,svg,ico,webp}",
      "public/**/*.{png,svg,ico,webp}",
    ],
    // Klasičan (ne module) worker: radi u svim pregledačima sa SW-om.
    esbuildOptions: { format: "iife", sourcemap: false },
  })
