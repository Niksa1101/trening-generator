import { PlusIcon } from "@phosphor-icons/react/ssr"
import Link from "next/link"

import { buttonVariants } from "@/components/ui/button"
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from "@/components/ui/card"

/** Nema aktivnog ciklusa → čarobnjak (PRD §5). */
export function NoCycleCard() {
  return (
    <Card>
      <CardHeader>
        <CardTitle>Nema aktivnog ciklusa</CardTitle>
        <CardDescription>
          Izaberi cilj i raspored. Ciklus počinje test nedeljom, a plan se
          generiše kad zaključaš maxeve.
        </CardDescription>
      </CardHeader>
      <CardContent>
        <Link
          href="/novi-ciklus"
          className={buttonVariants({ className: "h-11 w-full sm:w-auto" })}
        >
          <PlusIcon aria-hidden /> Novi ciklus
        </Link>
      </CardContent>
    </Card>
  )
}
