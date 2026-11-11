"use client"

import { zodResolver } from "@hookform/resolvers/zod"
import { useRouter } from "next/navigation"
import { useState } from "react"
import { useForm } from "react-hook-form"

import { Alert, AlertDescription } from "@/components/ui/alert"
import { Button } from "@/components/ui/button"
import { Card, CardContent, CardHeader, CardTitle } from "@/components/ui/card"
import {
  Field,
  FieldError,
  FieldGroup,
  FieldLabel,
} from "@/components/ui/field"
import { Input } from "@/components/ui/input"
import { authClient } from "@/lib/auth/client"
import { loginErrorMessage } from "@/lib/auth/messages"
import { loginSchema, type LoginInput } from "@/lib/validation/auth"

export function LoginForm() {
  const router = useRouter()
  const [error, setError] = useState<string | null>(null)
  const form = useForm<LoginInput>({
    resolver: zodResolver(loginSchema),
    defaultValues: { username: "", password: "" },
  })
  const { errors, isSubmitting } = form.formState

  async function onSubmit(values: LoginInput) {
    setError(null)
    const { data, error: authError } = await authClient.signIn.username({
      username: values.username,
      password: values.password,
    })
    if (authError) {
      form.resetField("password")
      setError(loginErrorMessage(authError))
      return
    }
    if (data && "twoFactorRedirect" in data && data.twoFactorRedirect) {
      router.replace("/login/2fa")
      return
    }
    router.replace("/danas")
    router.refresh()
  }

  return (
    <Card>
      <CardHeader>
        <CardTitle>
          <h1>Prijava</h1>
        </CardTitle>
      </CardHeader>
      <CardContent>
        <form onSubmit={form.handleSubmit(onSubmit)} noValidate>
          <FieldGroup className="gap-5">
            {error && (
              <Alert variant="destructive">
                <AlertDescription>{error}</AlertDescription>
              </Alert>
            )}
            <Field data-invalid={!!errors.username}>
              <FieldLabel htmlFor="username">Korisničko ime</FieldLabel>
              <Input
                id="username"
                autoComplete="username"
                autoCapitalize="none"
                autoCorrect="off"
                spellCheck={false}
                className="h-11"
                aria-invalid={!!errors.username}
                {...form.register("username")}
              />
              <FieldError errors={[errors.username]} />
            </Field>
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
            <Button
              type="submit"
              className="h-11 w-full"
              disabled={isSubmitting}
            >
              {isSubmitting ? "Prijava…" : "Prijavi se"}
            </Button>
          </FieldGroup>
        </form>
      </CardContent>
    </Card>
  )
}
