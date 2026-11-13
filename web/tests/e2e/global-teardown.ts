import { closeE2ePool, resetE2eState } from "./support/state"

// Posle e2e: čisto seed stanje u `trening_e2e` (2FA isključen, bez ciklusa, sesija, lockout-a i
// audita) i obrisani Redis ključevi `rl:*` / `ba:*`.
export default async function globalTeardown(): Promise<void> {
  try {
    await resetE2eState()
  } finally {
    await closeE2ePool()
  }
}
