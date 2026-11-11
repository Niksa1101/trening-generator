"use client"

import { zodResolver } from "@hookform/resolvers/zod"
import { useRouter } from "next/navigation"
import { useState } from "react"
import { Controller, useForm } from "react-hook-form"

import { BackupCodesList } from "@/components/auth/backup-codes-list"
import { TotpInput } from "@/components/auth/totp-input"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"
import {
  Field,
  FieldError,
  FieldGroup,
  FieldLabel,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import { authClient } from "@/lib/auth/client"
import { AUTH_MESSAGES } from "@/lib/auth/messages"
import {
  passwordOnlySchema,
  totpFormSchema,
  type PasswordOnlyInput,
  type TotpFormInput,
} from "@/lib/validation/auth"

interface Enrollment {
  qrDataUrl: string
  secret: string
  backupCodes: string[]
}

type Step =
  | { name: "password" }
  | { name: "verify"; enrollment: Enrollment }
  | { name: "codes"; codes: string[] }

/** Tajna iz `otpauth://` URI-ja, u grupama po 4 radi lakšeg prepisivanja. */
function secretFromUri(uri: string): string {
  const secret = new URL(uri).searchParams.get("secret") ?? ""
  return secret.replace(/(.{4})/g, "$1 ").trim()
}

export function TwoFactorSetup() {
  const [step, setStep] = useState<Step>({ name: "password" })

  return (
    <Card>
      <CardHeader>
        <CardTitle>
          {step.name === "password" && "1. Potvrdi lozinku"}
          {step.name === "verify" && "2. Skeniraj QR kod"}
          {step.name === "codes" && "3. Backup kodovi"}
        </CardTitle>
        <CardDescription>
          {step.name === "password" &&
            "Kod iz aplikacije za autentifikaciju je obavezan za svaku prijavu."}
          {step.name === "verify" &&
            "Dodaj nalog u aplikaciju za autentifikaciju (npr. Aegis, Google Authenticator), pa unesi kod koji prikazuje."}
          {step.name === "codes" &&
            "Dvofaktorska prijava je uključena. Ovi kodovi zamenjuju telefon ako ga izgubiš."}
        </CardDescription>
      </CardHeader>
      <CardContent>
        {step.name === "password" && (
          <PasswordStep
            onEnrolled={(enrollment) => setStep({ name: "verify", enrollment })}
          />
        )}
        {step.name === "verify" && (
          <VerifyStep
            enrollment={step.enrollment}
            onVerified={() =>
              setStep({ name: "codes", codes: step.enrollment.backupCodes })
            }
          />
        )}
        {step.name === "codes" && <CodesStep codes={step.codes} />}
      </CardContent>
    </Card>
  )
}

function PasswordStep({ onEnrolled }: { onEnrolled: (e: Enrollment) => void }) {
  const [error, setError] = useState<string | null>(null)
  const form = useForm<PasswordOnlyInput>({
    resolver: zodResolver(passwordOnlySchema),
    defaultValues: { password: "" },
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit({ password }: PasswordOnlyInput) {
    setError(null)
    const { data, error: authError } = await authClient.twoFactor.enable({
      password,
    })
    if (authError || data?.method !== "totp") {
      form.reset({ password: "" })
      setError(
        authError?.status === 429
          ? AUTH_MESSAGES.tooManyAttempts
          : AUTH_MESSAGES.invalidCredentials
      )
      return
    }
    // QR se crta lokalno (data: URL, dozvoljen u CSP img-src); tajna ne napušta browser.
    const QRCode = await import("qrcode")
    const qrDataUrl = await QRCode.toDataURL(data.totpURI, {
      margin: 1,
      width: 240,
      errorCorrectionLevel: "M",
    })
    onEnrolled({
      qrDataUrl,
      secret: secretFromUri(data.totpURI),
      backupCodes: data.backupCodes,
    })
  }

  return (
    <form onSubmit={form.handleSubmit(onSubmit)} noValidate>
      <FieldGroup className="gap-5">
        {error && (
          <Alert variant="destructive">
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}
        <Field data-invalid={!!errors.password}>
          <FieldLabel htmlFor="password">Lozinka</FieldLabel>
          <Input
            id="password"
            type="password"
            autoComplete="current-password"
            className="h-11"
            aria-invalid={!!errors.password}
            {...form.register("password")}
          />
          <FieldError errors={[errors.password]} />
        </Field>
        <Button type="submit" className="h-11 w-full" disabled={isSubmitting}>
          {isSubmitting ? "Provera…" : "Nastavi"}
        </Button>
      </FieldGroup>
    </form>
  )
}

function VerifyStep({
  enrollment,
  onVerified,
}: {
  enrollment: Enrollment
  onVerified: () => void
}) {
  const [error, setError] = useState<string | null>(null)
  const form = useForm<TotpFormInput>({
    resolver: zodResolver(totpFormSchema),
    defaultValues: { code: "" },
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit({ code }: TotpFormInput) {
    setError(null)
    const { error: authError } = await authClient.twoFactor.verifyTotp({ code })
    if (authError) {
      form.reset({ code: "" })
      setError(
        authError.status === 429
          ? AUTH_MESSAGES.tooManyAttempts
          : AUTH_MESSAGES.invalidCode
      )
      return
    }
    onVerified()
  }

  const submit = form.handleSubmit(onSubmit)

  return (
    <div className="flex flex-col gap-5">
      {/* eslint-disable-next-line @next/next/no-img-element -- data: URL, next/image ne pomaže */}
      <img
        src={enrollment.qrDataUrl}
        alt="QR kod za aplikaciju za autentifikaciju"
        width={240}
        height={240}
        className="mx-auto rounded-md bg-white"
      />
      <div className="flex flex-col gap-1">
        <p className="text-sm text-muted-foreground">Ili unesi ključ ručno:</p>
        <code className="rounded-md border bg-muted/30 p-3 text-center font-mono text-sm break-all select-all">
          {enrollment.secret}
        </code>
      </div>
      <form onSubmit={submit} noValidate>
        <FieldGroup className="gap-5">
          {error && (
            <Alert variant="destructive">
              <AlertDescription>{error}</AlertDescription>
            </Alert>
          )}
          <Field data-invalid={!!errors.code}>
            <FieldLabel htmlFor="code">Kod iz aplikacije</FieldLabel>
            <Controller
              control={form.control}
              name="code"
              render={({ field }) => (
                <TotpInput
                  id="code"
                  value={field.value}
                  onChange={field.onChange}
                  onComplete={() => void submit()}
                  invalid={!!errors.code}
                  disabled={isSubmitting}
                />
              )}
            />
            <FieldError errors={[errors.code]} />
          </Field>
          <Button type="submit" className="h-11 w-full" disabled={isSubmitting}>
            {isSubmitting ? "Provera…" : "Potvrdi i uključi"}
          </Button>
        </FieldGroup>
      </form>
    </div>
  )
}

function CodesStep({ codes }: { codes: string[] }) {
  const router = useRouter()
  return (
    <div className="flex flex-col gap-5">
      <BackupCodesList codes={codes} />
      <Button
        type="button"
        className="h-11 w-full"
        onClick={() => {
          router.replace("/danas")
          router.refresh()
        }}
      >
        Sačuvao sam kodove, nastavi
      </Button>
    </div>
  )
}
