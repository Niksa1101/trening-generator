import { EngineError, TEST_DEFS, type TestCode } from "@/lib/engine"

// Greške servisa sa porukom za korisnika (srpski). Akcije ih vraćaju kao `{ ok: false, error }`.

export type ServiceErrorCode =
  "not_found" | "conflict" | "invalid" | "locked" | "engine"

export class ServiceError extends Error {
  constructor(
    readonly code: ServiceErrorCode,
    message: string
  ) {
    super(message)
    this.name = "ServiceError"
  }
}

export const CYCLE_NOT_FOUND = "Ciklus ne postoji"

export function testList(codes: readonly TestCode[]): string {
  return codes.map((c) => `${TEST_DEFS[c].name} (${c})`).join(", ")
}

/** Greška engine-a → razumljiva poruka (engine poruke su tehničke). */
export function fromEngineError(error: EngineError): ServiceError {
  switch (error.code) {
    case "missing_max":
      return new ServiceError(
        "engine",
        `Nedostaju maxevi za generisanje plana. ${error.message}. Unesi rezultate testova pa zaključaj ponovo.`
      )
    case "invalid_schedule":
      return new ServiceError(
        "invalid",
        `Raspored nije ispravan: ${error.message}`
      )
    case "invalid_date":
      return new ServiceError("invalid", "Datum nije ispravan")
    default:
      return new ServiceError(
        "engine",
        `Plan nije mogao da se generiše (${error.code}). Pokušaj ponovo ili prijavi grešku.`
      )
  }
}

/** Izvršava čist engine poziv i prevodi `EngineError` u `ServiceError`. */
export function runEngine<T>(fn: () => T): T {
  try {
    return fn()
  } catch (error) {
    if (error instanceof EngineError) throw fromEngineError(error)
    if (error instanceof RangeError)
      throw new ServiceError("invalid", error.message)
    throw error
  }
}

/** Postgres unique greška (23505) na datom ograničenju, kroz Drizzle `cause` lanac. */
export function isUniqueViolation(error: unknown, constraint: string): boolean {
  let current: unknown = error
  while (current && typeof current === "object") {
    if (
      "code" in current &&
      current.code === "23505" &&
      "constraint" in current &&
      current.constraint === constraint
    ) {
      return true
    }
    current = "cause" in current ? current.cause : undefined
  }
  return false
}
