import { createHmac } from "node:crypto"

// RFC 6238 TOTP (SHA-1, 6 cifara, 30 s), kao Better Auth twoFactor. Samo za testove/skripte.

const BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

export function base32Decode(input: string): Buffer {
  const clean = input.replace(/[\s=-]/g, "").toUpperCase()
  let bits = 0
  let value = 0
  const out: number[] = []
  for (const ch of clean) {
    const idx = BASE32.indexOf(ch)
    if (idx === -1) throw new Error("Neispravan base32 znak")
    value = (value << 5) | idx
    bits += 5
    if (bits >= 8) {
      out.push((value >>> (bits - 8)) & 0xff)
      bits -= 8
    }
  }
  return Buffer.from(out)
}

/** HOTP (RFC 4226) nad sirovim ključem. */
export function hotp(key: Buffer, counter: number, digits = 6): string {
  const msg = Buffer.alloc(8)
  msg.writeBigUInt64BE(BigInt(counter))
  const mac = createHmac("sha1", key).update(msg).digest()
  const offset = mac[mac.length - 1]! & 0x0f
  const bin = (mac.readUInt32BE(offset) & 0x7fffffff) % 10 ** digits
  return bin.toString().padStart(digits, "0")
}

/** TOTP za base32 tajnu (iz `otpauth://...?secret=`). */
export function totp(
  base32Secret: string,
  timeMs: number = Date.now(),
  digits = 6
): string {
  return hotp(
    base32Decode(base32Secret),
    Math.floor(timeMs / 1000 / 30),
    digits
  )
}

/** Base32 tajna iz `otpauth://` URI-ja. */
export function secretFromOtpauthUri(uri: string): string {
  const secret = new URL(uri).searchParams.get("secret")
  if (!secret) throw new Error("URI nema secret")
  return secret
}
