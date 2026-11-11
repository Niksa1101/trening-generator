import type { Metadata } from "next"
import { cookies } from "next/headers"
import { redirect } from "next/navigation"

import { getCurrentSession } from "@/lib/auth/require-user"

import { TwoFactorForm } from "./two-factor-form"

export const metadata: Metadata = {
  title: "Kod za prijavu · Trening generator",
}

// Privremeni 2FA cookie (better-auth twoFactor plugin, prefiks "tg"); bez njega nema koraka 2.
const CHALLENGE_COOKIES = ["tg.two_factor", "__Secure-tg.two_factor"]

export default async function LoginTwoFactorPage() {
  if (await getCurrentSession()) redirect("/danas")
  const jar = await cookies()
  if (!CHALLENGE_COOKIES.some((name) => jar.has(name))) redirect("/login")
  return <TwoFactorForm />
}
