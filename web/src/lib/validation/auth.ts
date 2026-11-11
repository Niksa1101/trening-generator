import { z } from "zod"

// Auth forme (F1). Iste šeme koriste klijent (react-hook-form) i server akcije.

export const PASSWORD_MIN = 12
export const PASSWORD_MAX = 128

const password = z
  .string()
  .min(1, "Unesi lozinku")
  .max(PASSWORD_MAX, "Lozinka je predugačka")

export const totpCodeSchema = z
  .string()
  .trim()
  .regex(/^\d{6}$/, "Kod ima 6 cifara")

/** Backup kod iz Better Auth-a: `xxxxx-xxxxx` (slova i cifre). */
export const backupCodeSchema = z
  .string()
  .trim()
  .regex(/^[A-Za-z0-9]{5}-[A-Za-z0-9]{5}$/, "Backup kod je oblika xxxxx-xxxxx")

export const loginSchema = z.object({
  username: z
    .string()
    .trim()
    .min(1, "Unesi korisničko ime")
    .max(64, "Korisničko ime je predugačko"),
  password,
})
export type LoginInput = z.infer<typeof loginSchema>

export const passwordOnlySchema = z.object({ password })
export type PasswordOnlyInput = z.infer<typeof passwordOnlySchema>

export const totpFormSchema = z.object({ code: totpCodeSchema })
export type TotpFormInput = z.infer<typeof totpFormSchema>

export const backupCodeFormSchema = z.object({ code: backupCodeSchema })
export type BackupCodeFormInput = z.infer<typeof backupCodeFormSchema>

export const changePasswordSchema = z
  .object({
    currentPassword: password,
    newPassword: z
      .string()
      .min(PASSWORD_MIN, `Nova lozinka ima najmanje ${PASSWORD_MIN} znakova`)
      .max(PASSWORD_MAX, "Lozinka je predugačka"),
    confirmPassword: z.string(),
    code: totpCodeSchema,
  })
  .refine((v) => v.newPassword === v.confirmPassword, {
    path: ["confirmPassword"],
    message: "Lozinke se ne poklapaju",
  })
  .refine((v) => v.newPassword !== v.currentPassword, {
    path: ["newPassword"],
    message: "Nova lozinka mora da se razlikuje od stare",
  })
export type ChangePasswordInput = z.infer<typeof changePasswordSchema>

export const regenerateBackupCodesSchema = z.object({
  password,
  code: totpCodeSchema,
})
export type RegenerateBackupCodesInput = z.infer<
  typeof regenerateBackupCodesSchema
>

export const sessionIdSchema = z.string().min(1).max(128)
