import type { Metadata } from "next"
import { redirect } from "next/navigation"

import { getCurrentSession } from "@/lib/auth/require-user"

import { LoginForm } from "./login-form"

export const metadata: Metadata = { title: "Prijava · Trening generator" }

export default async function LoginPage() {
  // Važeća sesija ide dalje; (app) sam preusmerava na 2FA podešavanje ako treba.
  if (await getCurrentSession()) redirect("/danas")
  return <LoginForm />
}
