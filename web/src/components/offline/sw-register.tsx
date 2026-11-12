"use client"

import { useEffect } from "react"

import { SW_URL } from "@/lib/offline/constants"

/**
 * Registracija service worker-a (TECH §7) u produkciji. U dev režimu (`next dev`) SW je isključen,
 * a zaostali SW iz lokalnog `next start` se odjavljuje da ne služi stari keš.
 * Registracija je iz bundlovanog JS-a (bez inline skripte), pa CSP nonce nije potreban;
 * `worker-src 'self'` dozvoljava `/serwist/sw.js`.
 */
export function ServiceWorkerRegistration() {
  useEffect(() => {
    if (!("serviceWorker" in navigator)) return
    if (process.env.NODE_ENV !== "production") {
      void navigator.serviceWorker
        .getRegistrations()
        .then((regs) => Promise.all(regs.map((r) => r.unregister())))
        .catch(() => undefined)
      return
    }
    void navigator.serviceWorker
      .register(SW_URL, { scope: "/", updateViaCache: "none" })
      .catch((error: unknown) => {
        console.error("Registracija service worker-a nije uspela:", error)
      })
  }, [])
  return null
}
