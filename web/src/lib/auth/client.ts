import { twoFactorClient, usernameClient } from "better-auth/client/plugins"
import { createAuthClient } from "better-auth/react"

// Klijent za login, 2FA i sesije (isti origin, baseURL nije potreban).
// Preusmerenje na /login/2fa radi login stranica kad odgovor ima `twoFactorRedirect`
// (ili `onTwoFactorRedirect` sa `router.push` u klijent komponenti).
export const authClient = createAuthClient({
  plugins: [usernameClient(), twoFactorClient()],
})
