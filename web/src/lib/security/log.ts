// Bezbedno logovanje grešaka (SECURITY_REVIEW.md): samo prvi red poruke. Drizzle greška ima oblik
// "Failed query: <sql>\nparams: <vrednosti>", a vrednosti (username, metadata, IP) ne idu u log.
export function errorSummary(error: unknown): string {
  const message = error instanceof Error ? error.message : String(error)
  return message.split("\n", 1)[0]!.slice(0, 300)
}
