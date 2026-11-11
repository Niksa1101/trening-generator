import { HttpError } from "./http-error"

// Ograničeno čitanje tela zahteva (route handleri): odbija veće od `maxBytes` pre parsiranja,
// i po `Content-Length` i dok se telo čita (zaglavlje može da nedostaje ili da laže).

const TOO_LARGE = "Zahtev je prevelik"

export async function readJsonBody(
  request: Request,
  maxBytes: number
): Promise<unknown> {
  const declared = Number(request.headers.get("content-length") ?? "")
  if (Number.isFinite(declared) && declared > maxBytes) {
    throw new HttpError(413, TOO_LARGE)
  }
  const type = request.headers.get("content-type") ?? ""
  if (!type.toLowerCase().startsWith("application/json")) {
    throw new HttpError(415, "Očekuje se application/json")
  }
  if (!request.body) throw new HttpError(400, "Prazan zahtev")
  const reader = request.body.getReader()
  const chunks: Uint8Array[] = []
  let size = 0
  for (;;) {
    const { done, value } = await reader.read()
    if (done) break
    size += value.byteLength
    if (size > maxBytes) {
      await reader.cancel()
      throw new HttpError(413, TOO_LARGE)
    }
    chunks.push(value)
  }
  const bytes = new Uint8Array(size)
  let offset = 0
  for (const c of chunks) {
    bytes.set(c, offset)
    offset += c.byteLength
  }
  try {
    return JSON.parse(new TextDecoder().decode(bytes))
  } catch {
    throw new HttpError(400, "Neispravan JSON")
  }
}
