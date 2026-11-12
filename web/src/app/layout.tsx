import type { Metadata, Viewport } from "next"
import { headers } from "next/headers"
import { Geist_Mono, IBM_Plex_Sans, Source_Sans_3 } from "next/font/google"

import "./globals.css"
import { ServiceWorkerRegistration } from "@/components/offline/sw-register"
import { ThemeProvider } from "@/components/theme-provider"
import { THEME_COLOR } from "@/lib/offline/theme"
import { cn } from "@/lib/utils"

const fontHeading = Source_Sans_3({
  subsets: ["latin", "latin-ext"],
  variable: "--font-heading",
})

const fontSans = IBM_Plex_Sans({
  subsets: ["latin", "latin-ext"],
  variable: "--font-sans",
})

const fontMono = Geist_Mono({
  subsets: ["latin", "latin-ext"],
  variable: "--font-mono",
})

export const metadata: Metadata = {
  title: "Trening generator",
  description: "Generator i praćenje kalistenika treninga",
  applicationName: "Trening generator",
  // PWA (PRD F12): manifest je `app/manifest.ts`; iOS koristi apple-touch ikonu i ove oznake.
  appleWebApp: {
    capable: true,
    title: "Trening",
    statusBarStyle: "black-translucent",
  },
  icons: {
    icon: [{ url: "/icons/icon-192.png", sizes: "192x192", type: "image/png" }],
    apple: [{ url: "/icons/apple-touch-icon.png", sizes: "180x180" }],
  },
  formatDetection: { telephone: false },
}

export const viewport: Viewport = {
  themeColor: THEME_COLOR,
  colorScheme: "dark",
}

export default async function RootLayout({
  children,
}: Readonly<{
  children: React.ReactNode
}>) {
  // CSP nonce iz src/proxy.ts; next-themes ubacuje inline skriptu koja ga mora nositi.
  const nonce = (await headers()).get("x-nonce") ?? undefined
  return (
    <html
      lang="sr-Latn"
      suppressHydrationWarning
      className={cn(
        "dark antialiased",
        fontSans.variable,
        fontHeading.variable,
        fontMono.variable,
        "font-sans"
      )}
    >
      <body>
        <ThemeProvider nonce={nonce}>{children}</ThemeProvider>
        <ServiceWorkerRegistration />
      </body>
    </html>
  )
}
