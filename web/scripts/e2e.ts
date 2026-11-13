// E2E jednom komandom (D63-m6): `pnpm test:e2e [--skip-build] [playwright argumenti]`.
// 1) baza `trening_e2e` (pravi se ako ne postoji) + migracije + seed nalog,
// 2) čisto stanje (bez ciklusa, 2FA isključen, Redis `rl:*`/`ba:*` obrisani),
// 3) `next build` (SW postoji samo u produkcionom build-u),
// 4) `playwright test` (sam pokreće `next start` na E2E portu sa e2e env-om; globalTeardown čisti).
// Lozinka i username seed naloga se nikad ne ispisuju (izlaz seed-a se ne prikazuje).
import { spawnSync } from "node:child_process"

import { drizzle } from "drizzle-orm/node-postgres"
import { migrate } from "drizzle-orm/node-postgres/migrator"
import { Pool } from "pg"

import {
  adminDatabaseUrl,
  E2E_DB_NAME,
  e2eDatabaseUrl,
} from "../tests/e2e/support/env"
import { closeE2ePool, resetE2eState } from "../tests/e2e/support/state"

function run(
  command: string,
  args: string[],
  options: { env?: NodeJS.ProcessEnv; quiet?: boolean } = {}
): number {
  // Windows: `pnpm` je .cmd i traži shell; komanda je jedan string (argumenti su naši ili od
  // korisnika koji pokreće skriptu, bez spoljnog unosa).
  const win = process.platform === "win32"
  const res = spawnSync(win ? [command, ...args].join(" ") : command, win ? [] : args, {
    stdio: options.quiet ? ["ignore", "ignore", "pipe"] : "inherit",
    shell: win,
    env: options.env ?? process.env,
    encoding: "utf8",
  })
  if (options.quiet && res.status !== 0 && res.stderr) {
    process.stderr.write(res.stderr)
  }
  return res.status ?? 1
}

async function prepareDatabase(): Promise<void> {
  const admin = new Pool({ connectionString: adminDatabaseUrl(), max: 1 })
  try {
    const { rowCount } = await admin.query(
      "SELECT 1 FROM pg_database WHERE datname = $1",
      [E2E_DB_NAME]
    )
    if (!rowCount) {
      await admin.query(`CREATE DATABASE ${E2E_DB_NAME}`)
      console.log(`e2e: baza ${E2E_DB_NAME} napravljena`)
    }
  } finally {
    await admin.end()
  }

  const pool = new Pool({ connectionString: e2eDatabaseUrl(), max: 1 })
  try {
    await migrate(drizzle({ client: pool }), { migrationsFolder: "drizzle" })
  } finally {
    await pool.end()
  }

  // Seed čita DATABASE_URL_UNPOOLED; env procesa ima prednost nad .env.local (dotenv ne prepisuje).
  const seeded = run("pnpm", ["exec", "tsx", "scripts/seed.ts"], {
    quiet: true,
    env: { ...process.env, DATABASE_URL_UNPOOLED: e2eDatabaseUrl() },
  })
  if (seeded !== 0) throw new Error("seed e2e baze nije uspeo")

  await resetE2eState()
  await closeE2ePool()
  console.log(`e2e: baza ${E2E_DB_NAME} spremna (migracije, seed, čisto stanje)`)
}

async function main(): Promise<number> {
  const args = process.argv.slice(2)
  const skipBuild = args.includes("--skip-build")
  const playwrightArgs = args.filter((a) => a !== "--skip-build")

  await prepareDatabase()

  if (!skipBuild) {
    const built = run("pnpm", ["build"])
    if (built !== 0) return built
  }

  return run("pnpm", ["exec", "playwright", "test", ...playwrightArgs])
}

main()
  .then((code) => process.exit(code))
  .catch((error: unknown) => {
    console.error(
      "e2e nije uspeo:",
      error instanceof Error ? error.message : String(error)
    )
    process.exit(1)
  })
