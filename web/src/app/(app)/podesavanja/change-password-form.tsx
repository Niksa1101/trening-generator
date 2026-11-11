"use client"

import { zodResolver } from "@hookform/resolvers/zod"
import { useRouter } from "next/navigation"
import { useState } from "react"
import { Controller, useForm } from "react-hook-form"
import { toast } from "sonner"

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
  changePasswordSchema,
  type ChangePasswordInput,
} from "@/lib/validation/auth"
import { changePasswordAction } from "@/server/actions/account"

const EMPTY: ChangePasswordInput = {
  currentPassword: "",
  newPassword: "",
  confirmPassword: "",
  code: "",
}

export function ChangePasswordForm() {
  const router = useRouter()
  const [error, setError] = useState<string | null>(null)
  const form = useForm<ChangePasswordInput>({
    resolver: zodResolver(changePasswordSchema),
    defaultValues: EMPTY,
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit(values: ChangePasswordInput) {
    setError(null)
    const res = await changePasswordAction(values)
    form.reset(res.ok ? EMPTY : { ...values, currentPassword: "", code: "" })
    if (!res.ok) {
      setError(res.error)
      return
    }
    toast.success("Lozinka je promenjena")
    router.refresh()
  }

  return (
    <form onSubmit={form.handleSubmit(onSubmit)} noValidate>
      <FieldGroup className="gap-5">
        {error && (
          <Alert variant="destructive">
            <AlertDescription>{error}</AlertDescription>
          </Alert>
        )}
        <Field data-invalid={!!errors.currentPassword}>
          <FieldLabel htmlFor="currentPassword">Stara lozinka</FieldLabel>
          <Input
            id="currentPassword"
            type="password"
            autoComplete="current-password"
            className="h-11"
            aria-invalid={!!errors.currentPassword}
            {...form.register("currentPassword")}
          />
          <FieldError errors={[errors.currentPassword]} />
        </Field>
        <Field data-invalid={!!errors.newPassword}>
          <FieldLabel htmlFor="newPassword">Nova lozinka</FieldLabel>
          <Input
            id="newPassword"
            type="password"
            autoComplete="new-password"
            className="h-11"
            aria-invalid={!!errors.newPassword}
            {...form.register("newPassword")}
          />
          <FieldError errors={[errors.newPassword]} />
        </Field>
        <Field data-invalid={!!errors.confirmPassword}>
          <FieldLabel htmlFor="confirmPassword">Ponovi novu lozinku</FieldLabel>
          <Input
            id="confirmPassword"
            type="password"
            autoComplete="new-password"
            className="h-11"
            aria-invalid={!!errors.confirmPassword}
            {...form.register("confirmPassword")}
          />
          <FieldError errors={[errors.confirmPassword]} />
        </Field>
        <Field data-invalid={!!errors.code}>
          <FieldLabel htmlFor="pw-code">Kod iz aplikacije</FieldLabel>
          <Controller
            control={form.control}
            name="code"
            render={({ field }) => (
              <TotpInput
                id="pw-code"
                value={field.value}
                onChange={field.onChange}
                invalid={!!errors.code}
                disabled={isSubmitting}
              />
            )}
          />
          <FieldError errors={[errors.code]} />
        </Field>
        <Button type="submit" className="h-11 w-full" disabled={isSubmitting}>
          {isSubmitting ? "Čuvanje…" : "Promeni lozinku"}
        </Button>
      </FieldGroup>
    </form>
  )
}
