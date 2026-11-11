import type { Metadata, Viewport } from "next"
import { headers } from "next/headers"
import { Geist_Mono, IBM_Plex_Sans, Source_Sans_3 } from "next/font/google"

import "./globals.css"
import { ThemeProvider } from "@/components/theme-provider"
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
}

export const viewport: Viewport = {
  themeColor: "#0a0a0a",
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
      </body>
    </html>
  )
}
