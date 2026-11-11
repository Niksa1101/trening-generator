import { hash, verify, type Algorithm, type Options } from "@node-rs/argon2"

// Argon2id, OWASP Password Storage Cheat Sheet: m=19 MiB, t=2, p=1.
// `Algorithm` je ambijentni const enum (isolatedModules), pa se vrednost piše kao broj: 2 = Argon2id.
const ARGON2ID = 2 as Algorithm

export const ARGON2_OPTIONS: Options = {
  algorithm: ARGON2ID,
  memoryCost: 19456,
  timeCost: 2,
  parallelism: 1,
}

/** Hash lozinke u PHC formatu (`$argon2id$v=19$m=19456,t=2,p=1$...`). */
export function hashPassword(password: string): Promise<string> {
  return hash(password, ARGON2_OPTIONS)
}

/** Provera lozinke; parametri se čitaju iz samog hasha. Neispravan hash → false. */
export async function verifyPassword({
  hash: stored,
  password,
}: {
  hash: string
  password: string
}): Promise<boolean> {
  try {
    return await verify(stored, password)
  } catch {
    return false
  }
}
