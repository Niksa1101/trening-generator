"use client"

import * as React from "react"
import { ThemeProvider as NextThemesProvider } from "next-themes"

// Tamna tema je podrazumevana (PRD/CLAUDE.md); svetla ostaje dostupna za kasnije podešavanje.
function ThemeProvider({
  children,
  ...props
}: React.ComponentProps<typeof NextThemesProvider>) {
  return (
    <NextThemesProvider
      attribute="class"
      defaultTheme="dark"
      enableSystem={false}
      disableTransitionOnChange
      {...props}
    >
      {children}
    </NextThemesProvider>
  )
}

export { ThemeProvider }
