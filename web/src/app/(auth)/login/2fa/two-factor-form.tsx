"use client"

import { zodResolver } from "@hookform/resolvers/zod"
import Link from "next/link"
import { useRouter } from "next/navigation"
import { useState } from "react"
import { Controller, useForm } from "react-hook-form"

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
  FieldDescription,
  FieldError,
  FieldGroup,
  FieldLabel,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import { authClient } from "@/lib/auth/client"
import { twoFactorErrorMessage } from "@/lib/auth/messages"
import {
  backupCodeFormSchema,
  totpFormSchema,
  type TotpFormInput,
} from "@/lib/validation/auth"

type Method = "totp" | "backup"

export function TwoFactorForm() {
  const [method, setMethod] = useState<Method>("totp")
  return (
    <Card>
      <CardHeader>
        <CardTitle>
          <h1>Potvrda prijave</h1>
        </CardTitle>
        <CardDescription>
          {method === "totp"
            ? "Unesi 6-cifreni kod iz aplikacije za autentifikaciju."
            : "Unesi jedan od backup kodova. Svaki kod važi samo jednom."}
        </CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-4">
        {/* key: novo stanje forme pri promeni načina */}
        <CodeForm key={method} method={method} />
        <Button
          type="button"
          variant="ghost"
          className="h-11 w-full"
          onClick={() => setMethod(method === "totp" ? "backup" : "totp")}
        >
          {method === "totp"
            ? "Koristi backup kod"
            : "Koristi kod iz aplikacije"}
        </Button>
        <Link
          href="/login"
          className="flex min-h-11 items-center justify-center text-sm text-muted-foreground underline underline-offset-4"
        >
          Nazad na prijavu
        </Link>
      </CardContent>
    </Card>
  )
}

function CodeForm({ method }: { method: Method }) {
  const router = useRouter()
  const [error, setError] = useState<string | null>(null)
  const form = useForm<TotpFormInput>({
    resolver: zodResolver(
      method === "totp" ? totpFormSchema : backupCodeFormSchema
    ),
    defaultValues: { code: "" },
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit({ code }: TotpFormInput) {
    setError(null)
    const { error: authError } =
      method === "totp"
        ? await authClient.twoFactor.verifyTotp({ code })
        : await authClient.twoFactor.verifyBackupCode({ code })
    if (authError) {
      form.reset({ code: "" })
      setError(twoFactorErrorMessage(authError))
      return
    }
    router.replace("/danas")
    router.refresh()
  }

  const submit = form.handleSubmit(onSubmit)

  return (
    <form onSubmit={submit} noValidate>
      <FieldGroup className="gap-5">
        {error && (
          <Alert variant="destructive">
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}
        <Field data-invalid={!!errors.code}>
          <FieldLabel htmlFor="code">
            {method === "totp" ? "Kod" : "Backup kod"}
          </FieldLabel>
          {method === "totp" ? (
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
                  autoFocus
                />
              )}
            />
          ) : (
            <>
              <Input
                id="code"
                autoComplete="off"
                autoCapitalize="none"
                spellCheck={false}
                placeholder="xxxxx-xxxxx"
                className="h-11 font-mono"
                aria-invalid={!!errors.code}
                {...form.register("code")}
              />
              <FieldDescription>Iskorišćen kod se briše.</FieldDescription>
            </>
          )}
          <FieldError errors={[errors.code]} />
        </Field>
        <Button type="submit" className="h-11 w-full" disabled={isSubmitting}>
          {isSubmitting ? "Provera…" : "Potvrdi"}
        </Button>
      </FieldGroup>
    </form>
  )
}
