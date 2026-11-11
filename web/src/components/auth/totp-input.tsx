"use client"

import { REGEXP_ONLY_DIGITS } from "input-otp"

import {
  InputOTP,
  InputOTPGroup,
  InputOTPSlot,
} from "@/components/ui/input-otp"

interface TotpInputProps {
  id?: string
  value: string
  onChange: (value: string) => void
  onComplete?: (value: string) => void
  invalid?: boolean
  disabled?: boolean
  autoFocus?: boolean
}

/** 6-cifreni TOTP kod (dodirne mete 44px, `one-time-code` za autofill). */
export function TotpInput({
  id,
  value,
  onChange,
  onComplete,
  invalid,
  disabled,
  autoFocus,
}: TotpInputProps) {
  return (
    <InputOTP
      id={id}
      maxLength={6}
      pattern={REGEXP_ONLY_DIGITS}
      inputMode="numeric"
      autoComplete="one-time-code"
      value={value}
      onChange={onChange}
      onComplete={onComplete}
      disabled={disabled}
      autoFocus={autoFocus}
      aria-invalid={invalid}
    >
      <InputOTPGroup>
        {Array.from({ length: 6 }, (_, i) => (
          <InputOTPSlot
            key={i}
            index={i}
            aria-invalid={invalid}
            className="size-11 text-base"
          />
        ))}
      </InputOTPGroup>
    </InputOTP>
  )
}
