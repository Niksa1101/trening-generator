import type { Metadata } from "next"
import { headers } from "next/headers"
import Link from "next/link"
import { userAgentFromString } from "next/server"

import { auth } from "@/lib/auth/auth"
import { requireUser } from "@/lib/auth/require-user"

import { SessionList, type SessionView } from "./session-list"

export const metadata: Metadata = {
  title: "Aktivne sesije · Trening generator",
}

const dateFormat = new Intl.DateTimeFormat("sr-Latn", {
  timeZone: "Europe/Belgrade",
  dateStyle: "medium",
  timeStyle: "short",
})

function describeDevice(ua: string | null | undefined): string {
  if (!ua) return "Nepoznat uređaj"
  const { browser, os, device } = userAgentFromString(ua)
  const parts = [
    browser.name,
    os.name ? `${os.name}${os.version ? ` ${os.version}` : ""}` : undefined,
    device.model,
  ].filter(Boolean)
  return parts.length > 0 ? parts.join(" · ") : "Nepoznat uređaj"
}

/** Aktivne sesije korisnika kao bezbedan prikaz (bez tokena). */
async function loadSessionViews(
  currentSessionId: string
): Promise<SessionView[]> {
  const sessions = await auth.api.listSessions({ headers: await headers() })
  const now = Date.now()
  return sessions
    .filter((s) => new Date(s.expiresAt).getTime() > now)
    .sort(
      (a, b) =>
        new Date(b.updatedAt).getTime() - new Date(a.updatedAt).getTime()
    )
    .map((s) => ({
      id: s.id,
      device: describeDevice(s.userAgent),
      ip: s.ipAddress || "nepoznata IP adresa",
      lastActive: dateFormat.format(new Date(s.updatedAt)),
      current: s.id === currentSessionId,
    }))
}

// F1.5: lista aktivnih sesija. Tokeni ostaju na serveru, klijent dobija samo id i opis.
export default async function SesijePage() {
  const { session } = await requireUser()
  const views = await loadSessionViews(session.id)

  return (
    <div className="flex flex-col gap-4">
      <Link
        href="/podesavanja"
        className="flex min-h-11 items-center text-sm text-muted-foreground underline-offset-4 hover:underline"
      >
        ← Podešavanja
      </Link>
      <h1 className="font-heading text-2xl font-semibold">Aktivne sesije</h1>
      <SessionList sessions={views} />
    </div>
  )
}
