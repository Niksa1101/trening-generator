#!/usr/bin/env bash
# Prints ticket status: counts per phase, tickets in progress, and the frontier
# (tickets whose blockers are all done). Usage: bash Tickets/status.sh
set -euo pipefail

dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mapfile -t files < <(find "$dir" -path '*/Phase-*' -name 'T[0-9][0-9][0-9]-*.md' | sort)

if [ "${#files[@]}" -eq 0 ]; then
  echo "No tickets found under $dir"
  exit 1
fi

awk '
function field(line, key,   v) {
  v = line
  sub("^\\*\\*" key ":\\*\\* *", "", v)
  return v
}
FNR == 1 {
  f = FILENAME
  id = f; sub(/.*\//, "", id); id = substr(id, 1, 4)
  ids[++n] = id
  t = $0; sub(/^# T[0-9]+ [^ ]+ /, "", t); title[id] = t
  ph = f; sub(/.*Phase-/, "", ph); phase[id] = substr(ph, 1, 2) + 0
  status[id] = "?"; run[id] = "PARALLEL"; owner[id] = "agent"; deps[id] = ""
}
/^\*\*Status:\*\*/     { split(field($0, "Status"), a, " "); status[id] = a[1] }
/^\*\*Run:\*\*/        { split(field($0, "Run"), a, " "); run[id] = a[1] }
/^\*\*Owner:\*\*/      { split(field($0, "Owner"), a, " "); owner[id] = a[1] }
/^\*\*Blocked by:\*\*/ {
  b = field($0, "Blocked by")
  while (match(b, /T[0-9][0-9][0-9]/)) {
    deps[id] = deps[id] " " substr(b, RSTART, RLENGTH)
    b = substr(b, RSTART + RLENGTH)
  }
}
END {
  for (i = 1; i <= n; i++) {
    id = ids[i]; known[id] = 1; cnt[status[id]]++
    p = phase[id]; tot[p]++; if (status[id] == "done") dn[p]++
    if (p > maxp) maxp = p
  }
  printf "Tickets: %d   done %d   in-progress %d   ready %d   blocked %d\n", n, cnt["done"] + 0, cnt["in-progress"] + 0, cnt["ready-for-agent"] + cnt["ready-for-user"], cnt["blocked"] + 0

  print "\nPer phase (done/total):"
  for (p = 1; p <= maxp; p++) if (tot[p]) printf "  Phase %02d: %2d/%2d\n", p, dn[p] + 0, tot[p]

  print "\nIn progress:"
  any = 0; inprog = 0; alone = ""
  for (i = 1; i <= n; i++) {
    id = ids[i]
    if (status[id] == "in-progress") {
      printf "  %s  %s%s\n", id, title[id], (run[id] == "ALONE" ? "  [ALONE]" : "")
      any = 1; inprog++
      if (run[id] == "ALONE") alone = id
    }
  }
  if (!any) print "  (none)"

  print "\nBlocked (needs attention):"
  any = 0
  for (i = 1; i <= n; i++) { id = ids[i]; if (status[id] == "blocked") { printf "  %s  %s\n", id, title[id]; any = 1 } }
  if (!any) print "  (none)"

  print "\nFrontier (all blockers done, ready to claim):"
  any = 0; waiting_alone = ""
  for (i = 1; i <= n; i++) {
    id = ids[i]
    if (status[id] != "ready-for-agent" && status[id] != "ready-for-user") continue
    ok = 1; m = split(deps[id], d, " ")
    for (k = 1; k <= m; k++) {
      if (!(d[k] in known)) { printf "  WARNING: %s is blocked by unknown ticket %s\n", id, d[k]; ok = 0 }
      else if (status[d[k]] != "done") ok = 0
    }
    if (ok) {
      tag = (owner[id] == "user" ? "  [USER]" : "") (run[id] == "ALONE" ? "  [ALONE]" : "")
      printf "  %s  P%02d  %s%s\n", id, phase[id], title[id], tag
      any = 1
      if (run[id] == "ALONE") waiting_alone = id
    }
  }
  if (!any) print "  (none)"

  if (alone != "") printf "\nWARNING: %s runs ALONE. Start nothing else until it is done.\n", alone
  if (waiting_alone != "" && inprog > 0) printf "\nNOTE: %s is ALONE. Start it only when nothing else is in progress.\n", waiting_alone
}
' "${files[@]}"
