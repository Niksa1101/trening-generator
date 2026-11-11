// Greška sa HTTP statusom za route handlere (401/403/429...). Poruke su generičke.

export class HttpError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly headers: Record<string, string> = {}
  ) {
    super(message)
    this.name = "HttpError"
  }

  toResponse(): Response {
    return Response.json(
      { error: this.message },
      {
        status: this.status,
        headers: { "Cache-Control": "no-store", ...this.headers },
      }
    )
  }
}

/** `HttpError` → JSON odgovor; sve ostalo se baca dalje (Next vraća 500). */
export function httpErrorResponse(error: unknown): Response {
  if (error instanceof HttpError) return error.toResponse()
  throw error
}
