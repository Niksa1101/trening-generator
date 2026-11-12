import Link from "next/link"

import { AppNav } from "@/components/app-nav"
import { SignOutButton } from "@/components/auth/sign-out-button"
import { OfflineProvider } from "@/components/offline/offline-provider"
import { SyncStatus } from "@/components/offline/sync-status"
import { TimerProvider } from "@/components/timer/timer-provider"
import { Toaster } from "@/components/ui/sonner"
import { requireUser } from "@/lib/auth/require-user"
import { getSettings } from "@/server/services"

// Zaštićeni deo (TECH.md §6.1, §6.4). Layout traži sesiju; svaka stranica dodatno zove
// requireUser() (obavezan 2FA), jer se layout ne renderuje ponovo pri klijentskoj navigaciji.
export default async function AppLayout({
  children,
}: {
  children: React.ReactNode
}) {
  const { user } = await requireUser({ allowPendingTwoFactor: true })
  const ready = !!user.twoFactorEnabled
  // Zvuk i vibracija tajmera (F6.4, F11); tajmer živi u layout-u da preživi navigaciju.
  const settings = ready ? await getSettings(user.id) : null

  return (
    <OfflineProvider userId={user.id}>
      <div className="flex min-h-svh flex-col">
        <header className="sticky top-0 z-30 border-b bg-background/95 backdrop-blur">
          <div className="mx-auto flex h-14 max-w-3xl items-center justify-between gap-2 px-4">
            <Link
              href={ready ? "/danas" : "/podesavanja/2fa"}
              className="flex min-h-11 items-center font-heading text-lg font-semibold"
            >
              Trening
            </Link>
            {ready && (
              <div className="hidden md:block">
                <AppNav />
              </div>
            )}
            <div className="flex items-center gap-1">
              <SyncStatus />
              <SignOutButton />
            </div>
          </div>
        </header>
        <main className="mx-auto w-full max-w-3xl flex-1 px-4 pt-4 pb-24 md:pb-8">
          <TimerProvider
            sound={settings?.soundEnabled ?? true}
            vibration={settings?.vibrationEnabled ?? true}
          >
            {children}
          </TimerProvider>
        </main>
        {ready && (
          <div className="md:hidden">
            <AppNav />
          </div>
        )}
        <Toaster position="top-center" />
      </div>
    </OfflineProvider>
  )
}
