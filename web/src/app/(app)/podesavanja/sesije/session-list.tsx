"use client"

import { useRouter } from "next/navigation"
import { useState, useTransition } from "react"
import { toast } from "sonner"

import { Badge } from "@/components/ui/badge"
import { Button } from "@/components/ui/button"
import { Card, CardContent } from "@/components/ui/card"
import {
  revokeOtherSessionsAction,
  revokeSessionAction,
} from "@/server/actions/account"

export interface SessionView {
  id: string
  device: string
  ip: string
  lastActive: string
  current: boolean
}

export function SessionList({ sessions }: { sessions: SessionView[] }) {
  const router = useRouter()
  const [pending, startTransition] = useTransition()
  const [busyId, setBusyId] = useState<string | null>(null)
  const others = sessions.filter((s) => !s.current).length

  function revoke(id: string) {
    setBusyId(id)
    startTransition(async () => {
      const res = await revokeSessionAction(id)
      setBusyId(null)
      if (!res.ok) {
        toast.error(res.error)
        return
      }
      toast.success("Sesija je odjavljena")
      router.refresh()
    })
  }

  function revokeOthers() {
    setBusyId("others")
    startTransition(async () => {
      const res = await revokeOtherSessionsAction()
      setBusyId(null)
      if (!res.ok) {
        toast.error(res.error)
        return
      }
      toast.success("Ostale sesije su odjavljene")
      router.refresh()
    })
  }

  return (
    <div className="flex flex-col gap-3">
      <ul className="flex flex-col gap-3">
        {sessions.map((s) => (
          <li key={s.id}>
            <Card size="sm">
              <CardContent className="flex items-center justify-between gap-3">
                <div className="flex min-w-0 flex-col gap-0.5">
                  <div className="flex items-center gap-2">
                    <span className="truncate font-medium">{s.device}</span>
                    {s.current && <Badge>Ova sesija</Badge>}
                  </div>
                  <span className="text-sm text-muted-foreground">{s.ip}</span>
                  <span className="text-sm text-muted-foreground">
                    Poslednja aktivnost: {s.lastActive}
                  </span>
                </div>
                {!s.current && (
                  <Button
                    type="button"
                    variant="destructive"
                    className="h-11 shrink-0"
                    disabled={pending}
                    onClick={() => revoke(s.id)}
                  >
                    {busyId === s.id ? "Odjava…" : "Odjavi"}
                  </Button>
                )}
              </CardContent>
            </Card>
          </li>
        ))}
      </ul>
      {others > 0 && (
        <Button
          type="button"
          variant="outline"
          className="h-11 w-full"
          disabled={pending}
          onClick={revokeOthers}
        >
          {busyId === "others" ? "Odjava…" : "Odjavi sve ostale sesije"}
        </Button>
      )}
    </div>
  )
}
