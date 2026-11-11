// Generičke poruke grešaka (F1.6): nikad ne otkrivaju da li nalog postoji ni zašto je pokušaj odbijen.

export const AUTH_MESSAGES = {
  invalidCredentials: "Pogrešni podaci za prijavu",
  tooManyAttempts: "Previše pokušaja, pokušaj kasnije",
  invalidCode: "Pogrešan kod",
  challengeExpired: "Prijava je istekla, prijavi se ponovo",
  generic: "Nešto nije u redu, pokušaj ponovo",
} as const

interface ErrorLike {
  status?: number
  code?: string
}

/** Poruka za grešku prijave (lozinka). */
export function loginErrorMessage(error: ErrorLike | null | undefined): string {
  if (error?.status === 429) return AUTH_MESSAGES.tooManyAttempts
  return AUTH_MESSAGES.invalidCredentials
}

/** Poruka za grešku 2FA koraka. */
export function twoFactorErrorMessage(
  error: ErrorLike | null | undefined
): string {
  if (error?.status === 429) return AUTH_MESSAGES.tooManyAttempts
  if (
    error?.code === "INVALID_TWO_FACTOR_COOKIE" ||
    error?.code === "TOO_MANY_ATTEMPTS_REQUEST_NEW_CODE"
  ) {
    return AUTH_MESSAGES.challengeExpired
  }
  return AUTH_MESSAGES.invalidCode
}
