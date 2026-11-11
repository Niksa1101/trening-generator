// Pravi jedini nalog (Better Auth API) i user_settings sa podrazumevanim rasporedom.
// Idempotentno: ako nalog i podešavanja postoje, ne radi ništa. Lozinka se nikad ne ispisuje.
// Pokretanje: `pnpm db:seed` (čita SEED_USERNAME / SEED_PASSWORD iz .env.local).
import { loadScriptEnv, requireEnv } from "./_env"

loadScriptEnv()

async function main(): Promise<void> {
  const rawUsername = requireEnv("SEED_USERNAME")
  const password = requireEnv("SEED_PASSWORD")
  const username = rawUsername.trim().toLowerCase()

  // Importi posle env-a: db i auth čitaju env pri prvoj upotrebi.
  const { eq } = await import("drizzle-orm")
  const { db } = await import("@/lib/db")
  const { user, userSettings } = await import("@/lib/db/schema")
  const { createAuth } = await import("@/lib/auth/auth")

  let [existing] = await db
    .select({ id: user.id })
    .from(user)
    .where(eq(user.username, username))
    .limit(1)

  let createdUser = false
  if (!existing) {
    // Posebna instanca sa dozvoljenim signUp-om; aplikaciona instanca ga uvek odbija.
    const seedAuth = createAuth({ allowSignUp: true })
    const result = await seedAuth.api.signUpEmail({
      body: {
        email: `${username}@local.invalid`,
        name: rawUsername.trim(),
        username,
        displayUsername: rawUsername.trim(),
        password,
      },
    })
    existing = { id: result.user.id }
    createdUser = true
  }

  const inserted = await db
    .insert(userSettings)
    .values({ userId: existing.id })
    .onConflictDoNothing()
    .returning({ userId: userSettings.userId })

  if (createdUser) {
    console.log(
      `Nalog "${username}" je kreiran (2FA se podešava pri prvoj prijavi).`
    )
  } else {
    console.log(`Nalog "${username}" već postoji, nalog nije menjan.`)
  }
  console.log(
    inserted.length > 0
      ? "user_settings: kreirano sa podrazumevanim rasporedom."
      : "user_settings: već postoji, nije menjano."
  )
}

main()
  .then(() => process.exit(0))
  .catch((error: unknown) => {
    // Poruka greške, bez ulaznih vrednosti (lozinka se ne ispisuje).
    console.error(
      "Seed nije uspeo:",
      error instanceof Error ? error.message : String(error)
    )
    process.exit(1)
  })
