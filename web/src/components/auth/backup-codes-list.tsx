"use client"

import { CheckIcon, CopyIcon } from "@phosphor-icons/react"
import { useState } from "react"

import { Button } from "@/components/ui/button"

/** Jednokratan prikaz backup kodova sa dugmetom za kopiranje. */
export function BackupCodesList({ codes }: { codes: string[] }) {
  const [copied, setCopied] = useState(false)

  async function copy() {
    try {
      await navigator.clipboard.writeText(codes.join("\n"))
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      setCopied(false)
    }
  }

  return (
    <div className="flex flex-col gap-3">
      <ol className="grid grid-cols-2 gap-2 rounded-lg border bg-muted/30 p-3 font-mono text-sm">
        {codes.map((code) => (
          <li key={code} className="py-1 text-center select-all">
            {code}
          </li>
        ))}
      </ol>
      <Button
        type="button"
        variant="outline"
        className="h-11 gap-2"
        onClick={copy}
      >
        {copied ? (
          <CheckIcon className="size-5" />
        ) : (
          <CopyIcon className="size-5" />
        )}
        {copied ? "Kopirano" : "Kopiraj kodove"}
      </Button>
      <p className="text-sm text-muted-foreground">
        Sačuvaj kodove van aplikacije (npr. menadžer lozinki). Svaki važi jednom
        i više se neće prikazati.
      </p>
    </div>
  )
}
