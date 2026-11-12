import type { MetadataRoute } from "next"

import { THEME_BACKGROUND, THEME_COLOR } from "@/lib/offline/theme"

// Web app manifest (PRD F12, TECH §7): instalacija na početni ekran. Boje iz tamne teme preseta.
export default function manifest(): MetadataRoute.Manifest {
  return {
    id: "/danas",
    name: "Trening generator",
    short_name: "Trening",
    description: "Generator i praćenje kalistenika treninga",
    lang: "sr-Latn",
    dir: "ltr",
    start_url: "/danas",
    scope: "/",
    display: "standalone",
    orientation: "portrait",
    background_color: THEME_BACKGROUND,
    theme_color: THEME_COLOR,
    categories: ["health", "fitness", "sports"],
    icons: [
      {
        src: "/icons/icon-192.png",
        sizes: "192x192",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icons/icon-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "any",
      },
      {
        src: "/icons/icon-maskable-512.png",
        sizes: "512x512",
        type: "image/png",
        purpose: "maskable",
      },
    ],
  }
}
