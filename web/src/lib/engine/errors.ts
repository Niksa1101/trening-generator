/** Greška u ulazu engine-a (šablon ili maxevi), sa mašinski čitljivim kodom. */
export class EngineError extends Error {
  readonly code: string

  constructor(code: string, message: string) {
    super(message)
    this.name = "EngineError"
    this.code = code
  }
}
