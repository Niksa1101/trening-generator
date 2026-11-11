import { createAuthMiddleware } from "better-auth/api"

// Brute-force lockout (TECH.md §6.2, DB.md §3.2 `login_lockout`).
// Uvezano u Better Auth config (`hooks.before` / `hooks.after`), za sada bez logike.

/**
 * `before` hook: na `/sign-in/username` i `/two-factor/*`, ako je
 * `login_lockout.locked_until > now()`, vraća generičku grešku 429.
 */
export const lockoutCheck = createAuthMiddleware(
  async function lockoutCheck(ctx) {
    // TODO(lockout): normalizovan username iz ctx.body, provera locked_until, APIError 429.
    void ctx
  }
)

/**
 * `after` hook: neuspeh → `failed_count++` (≥ 5 → `locked_until = now() + 15 min × 2^lockouts`,
 * najviše 24 h), uspeh → reset. Svaki pokušaj ide u `audit_log`.
 */
export const lockoutRecord = createAuthMiddleware(
  async function lockoutRecord(ctx) {
    // TODO(lockout): ishod iz ctx.context.returned, upis u login_lockout i audit_log.
    void ctx
  }
)
