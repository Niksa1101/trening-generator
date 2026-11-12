import type { Metadata } from "next"

import { OfflinePage } from "@/components/offline/offline-page"

// Fallback service worker-a za navigaciju bez mreže (TECH §7, D60). Javna ruta bez podataka:
// plan se čita iz IndexedDB-a u pregledaču.
export const metadata: Metadata = { title: "Bez mreže · Trening generator" }

export default function Offline() {
  return <OfflinePage />
}
