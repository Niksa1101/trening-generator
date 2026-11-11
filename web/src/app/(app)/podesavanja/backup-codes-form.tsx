"use client"

import { zodResolver } from "@hookform/resolvers/zod"
import { useState } from "react"
import { Controller, useForm } from "react-hook-form"

import { BackupCodesList } from "@/components/auth/backup-codes-list"
import { TotpInput } from "@/components/auth/totp-input"
import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import {
  Field,
  FieldError,
  FieldGroup,
  FieldLabel,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import {
  regenerateBackupCodesSchema,
  type RegenerateBackupCodesInput,
} from "@/lib/validation/auth"
import { regenerateBackupCodesAction } from "@/server/actions/account"

export function BackupCodesForm() {
  const [error, setError] = useState<string | null>(null)
  const [codes, setCodes] = useState<string[] | null>(null)
  const form = useForm<RegenerateBackupCodesInput>({
    resolver: zodResolver(regenerateBackupCodesSchema),
    defaultValues: { password: "", code: "" },
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit(values: RegenerateBackupCodesInput) {
    setError(null)
    const res = await regenerateBackupCodesAction(values)
    form.reset({ password: "", code: "" })
    if (!res.ok) {
      setError(res.error)
      return
    }
    setCodes(res.data.codes)
  }

  if (codes) {
    return (
      <div className="flex flex-col gap-4">
        <BackupCodesList codes={codes} />
        <Button
          type="button"
          variant="ghost"
          className="h-11"
          onClick={() => setCodes(null)}
        >
          Gotovo
        </Button>
      </div>
    )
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
          <FieldLabel htmlFor="bc-password">Lozinka</FieldLabel>
          <Input
            id="bc-password"
            type="password"
            autoComplete="current-password"
            className="h-11"
            aria-invalid={!!errors.password}
            {...form.register("password")}
          />
          <FieldError errors={[errors.password]} />
        </Field>
        <Field data-invalid={!!errors.code}>
          <FieldLabel htmlFor="bc-code">Kod iz aplikacije</FieldLabel>
          <Controller
            control={form.control}
            name="code"
            render={({ field }) => (
              <TotpInput
                id="bc-code"
                value={field.value}
                onChange={field.onChange}
                invalid={!!errors.code}
                disabled={isSubmitting}
              />
            )}
          />
          <FieldError errors={[errors.code]} />
        </Field>
        <Button
          type="submit"
          variant="outline"
          className="h-11 w-full"
          disabled={isSubmitting}
        >
          {isSubmitting ? "Pravljenje…" : "Napravi nove backup kodove"}
        </Button>
      </FieldGroup>
    </form>
  )
}
