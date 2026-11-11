// Hitno gašenje 2FA za nalog (npr. izgubljen telefon i backup kodovi).
// Briše `two_factor` red i postavlja `user.two_factor_enabled = false`; pri sledećoj prijavi
// aplikacija ponovo traži podešavanje 2FA.
// Pokretanje: `pnpm auth:reset-2fa <username> --yes`
import { loadScriptEnv } from "./_env"

loadScriptEnv()

async function main(): Promise<number> {
  const args = process.argv.slice(2)
  const confirmed = args.includes("--yes")
  const username = args
    .find((a) => !a.startsWith("--"))
    ?.trim()
    .toLowerCase()

  if (!username) {
    console.error("Upotreba: pnpm auth:reset-2fa <username> --yes")
    return 2
  }

  const { eq } = await import("drizzle-orm")
  const { db } = await import("@/lib/db")
  const { twoFactor, user } = await import("@/lib/db/schema")

  const [found] = await db
    .select({ id: user.id, enabled: user.twoFactorEnabled })
    .from(user)
    .where(eq(user.username, username))
    .limit(1)

  if (!found) {
    console.error(`Nalog "${username}" ne postoji.`)
    return 1
  }

  if (!confirmed) {
    console.error(
      `Ovo isključuje 2FA za "${username}" (2FA trenutno: ${found.enabled ? "uključen" : "isključen"}). Ponovi sa --yes.`
    )
    return 2
  }

  const deleted = await db.transaction(async (tx) => {
    const rows = await tx
      .delete(twoFactor)
      .where(eq(twoFactor.userId, found.id))
      .returning({ id: twoFactor.id })
    await tx
      .update(user)
      .set({ twoFactorEnabled: false })
      .where(eq(user.id, found.id))
    return rows.length
  })

  console.log(
    `2FA isključen za "${username}" (obrisano two_factor redova: ${deleted}).`
  )
  return 0
}

main()
  .then((code) => process.exit(code))
  .catch((error: unknown) => {
    console.error(
      "reset-2fa nije uspeo:",
      error instanceof Error ? error.message : String(error)
    )
    process.exit(1)
  })
