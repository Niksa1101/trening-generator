"use client"

import {
  BandaidsIcon,
  CalendarCheckIcon,
  ClockCounterClockwiseIcon,
  GearIcon,
  ListChecksIcon,
  type Icon,
} from "@phosphor-icons/react"
import Link from "next/link"
import { usePathname } from "next/navigation"

import { cn } from "@/lib/utils"

interface NavItem {
  href: string
  label: string
  icon: Icon
}

export const NAV_ITEMS: NavItem[] = [
  { href: "/danas", label: "Danas", icon: CalendarCheckIcon },
  { href: "/plan", label: "Plan", icon: ListChecksIcon },
  { href: "/lakat", label: "Lakat", icon: BandaidsIcon },
  { href: "/istorija", label: "Istorija", icon: ClockCounterClockwiseIcon },
  { href: "/podesavanja", label: "Podešavanja", icon: GearIcon },
]

function isActive(pathname: string, href: string): boolean {
  return pathname === href || pathname.startsWith(`${href}/`)
}

/** Donja traka na mobilnom, horizontalni meni od `md`. */
export function AppNav() {
  const pathname = usePathname()
  return (
    <nav
      aria-label="Glavna navigacija"
      className="fixed inset-x-0 bottom-0 z-40 border-t bg-background/95 pb-[env(safe-area-inset-bottom)] backdrop-blur md:static md:border-t-0 md:bg-transparent md:pb-0"
    >
      <ul className="mx-auto grid max-w-3xl grid-cols-5 md:flex md:gap-1">
        {NAV_ITEMS.map(({ href, label, icon: ItemIcon }) => {
          const active = isActive(pathname, href)
          return (
            <li key={href}>
              <Link
                href={href}
                aria-current={active ? "page" : undefined}
                className={cn(
                  "flex min-h-14 flex-col items-center justify-center gap-0.5 px-1 text-[11px] text-muted-foreground transition-colors md:min-h-11 md:flex-row md:gap-2 md:rounded-md md:px-3 md:text-sm",
                  active
                    ? "text-primary md:bg-muted md:text-foreground"
                    : "hover:text-foreground"
                )}
              >
                <ItemIcon
                  className="size-6 md:size-4"
                  weight={active ? "fill" : "regular"}
                />
                <span>{label}</span>
              </Link>
            </li>
          )
        })}
      </ul>
    </nav>
  )
}
