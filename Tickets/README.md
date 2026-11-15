# Tickets: start here

This folder is the work queue for implementing the Android app (TECH §12 milestones A0–S3). Every agent reads this file before touching code. Phase overview and order: [Phases.md](Phases.md).

Sources of truth (CLAUDE.md): `PRD.md` (what), `TECH.md` (how), `DB.md` (data), `Sistem treninga - high reps kalistenika.md` (calculation rules), `DECISIONS.md` (deviations and resolutions, especially **D98–D107**, which settle contradictions between the docs and define this workflow). When PRD and Sistem disagree, PRD wins.

Tickets are written in English. Code, UI text (Serbian latinica), comments and commit messages follow `CLAUDE.md`. Never ask the user questions: decide, log the decision in `DECISIONS.md`, and continue.

---

## 1. Ticket fields

Each ticket starts with these lines (parsed by `status.sh`, keep the exact format):

| Field | Values |
|---|---|
| `**Phase:**` | `NN — name` (orientation only; the real gate is `Blocked by`) |
| `**Status:**` | `ready-for-agent`, `ready-for-user` (manual tickets), `in-progress`, `done`, `blocked` |
| `**Run:**` | `PARALLEL` (may run next to any other ticket whose blockers are done) or `ALONE` (no other ticket may be `in-progress` while it runs) |
| `**Owner:**` | `agent` or `user` (manual checks on the real phone) |
| `**Blocked by:**` | Ticket IDs that must be `done` **and merged into `main`** before this one starts |
| `**Covers:**` | PRD / TECH / DB sections, acceptance tests (AT), decisions |

Sections: **What to build**, **Context for the agent**, **Acceptance criteria**, **Completion notes** (filled in when done).

## 2. Before you start: where is the project right now?

Run these from the main checkout (the repo root, always on `main`):

```bash
ROOT="$(git rev-parse --show-toplevel)"
cd "$ROOT" && git switch main && git status --short   # must be clean except other agents' claim commits
git log --oneline -20                                  # what merged recently
bash Tickets/status.sh                                 # done / in progress / frontier (ready to claim)
```

Then read, in this order:
1. Your ticket.
2. The **Completion notes** of every ticket in your `Blocked by` list: what was built, extension points, deviations, follow-ups.
3. `DECISIONS.md` from D98 to the end (entries added by finished tickets).
4. The doc sections in `Covers`.

If the code differs from what a blocker's completion notes say, trust the code and record the difference in your own completion notes.

## 3. Workflow

### 3.1 Claim
Pick a ticket from the frontier (`status.sh`). If an `ALONE` ticket is `in-progress`, start nothing. Start an `ALONE` ticket only when nothing else is `in-progress`.

In the main checkout, edit **only your ticket file**: set `**Status:** in-progress` and add a first line under *Completion notes*: `Claimed YYYY-MM-DD, branch ticket/TNNN-<slug>`. Commit it on `main` right away:

```bash
git -C "$ROOT" add "Tickets/Phase-NN-<phase>/TNNN-<slug>.md"
git -C "$ROOT" commit -m "tickets: claim TNNN" -m "Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>"
```

If the commit fails because another agent is committing (`index.lock`), wait a few seconds and retry. If someone claimed the ticket before you, pick another.

### 3.2 Work in your own worktree

```bash
WT="$ROOT/../trening-wt/TNNN"
git -C "$ROOT" worktree add "$WT" -b ticket/TNNN-<slug> main
cd "$WT/android"   # Gradle commands run from android/ (ANDROID_HOME is set, local.properties is optional)
```

Never edit files in the main checkout except your ticket's status (3.1) and the final merge (3.4).

### 3.3 Finish
1. Meet every acceptance criterion and the **Definition of done** (section 4).
2. In your ticket file: tick the boxes, set `**Status:** done`, and fill **Completion notes**:
   - what you built and where (modules/packages), and the extension points the next tickets should use;
   - decisions you added (`D??` placeholders until merge, see section 6);
   - deviations from the docs or the ticket, and why;
   - follow-ups you noticed but did not do (name the ticket that should take them, or "new ticket needed");
   - how to verify (commands, test classes).
3. Commit on your branch: `<oblast>: opis` + the `Co-Authored-By` line (CLAUDE.md). Add only files of your ticket (`git add <paths>`).

### 3.4 Integrate (commits and merges into local `main` are allowed)

```bash
cd "$WT"
git rebase main                     # resolve conflicts (section 5); renumber D?? (section 6)
(cd android && ./gradlew preCommit) # must be green after the rebase
git -C "$ROOT" merge --ff-only ticket/TNNN-<slug>
# if --ff-only fails because main moved: rebase again, re-run preCommit, retry
git -C "$ROOT" worktree remove "$WT"
git -C "$ROOT" branch -d ticket/TNNN-<slug>
```

**Never push.** The main agent or the user pushes.

### 3.5 If you cannot finish
Do not merge partial code. Set `**Status:** blocked` with the reason and what is needed in *Completion notes*, commit that on `main` (only the ticket file), and keep your branch for whoever continues. If the problem is a missing piece in a blocker ticket, say which one.

## 4. Definition of done (all agent tickets)

- [ ] All acceptance criteria are checked.
- [ ] `./gradlew preCommit` (`ktlintCheck lintDebug test :engine:koverVerify`) is green after rebasing on `main`. Doc-only or `web/`-only tickets run the checks named in the ticket.
- [ ] Instrumented tests named in the ticket pass on emulator `Pixel_9_Pro_XL` (follow the emulator lock, section 7).
- [ ] CLAUDE.md quality rules: no `!!`, no unnecessary `Any`, `:engine` stays pure (no Android, I/O, clock, randomness, default locale/zone), health data is never logged, no `INTERNET` permission.
- [ ] UI tickets: Serbian latinica, touch targets ≥ 48dp (main action 56dp), text always next to colour/icon, works at `fontScale` 2.0, TalkBack descriptions, no horizontal scroll at 360dp.
- [ ] Decisions logged in `DECISIONS.md` (section 6).
- [ ] Ticket file: boxes ticked, `Status: done`, completion notes filled.
- [ ] Merged into local `main` with `--ff-only`; worktree and branch removed; nothing pushed.

## 5. Shared files and conflicts

The prefactor tickets (T001, T004, T006, T009, T016; see D105) create the shared places up front, so most tickets only add their own files. When you must edit a shared file:

- **Append-only shared files:** DAO interfaces, `RuleConfig`, `ReasonCode` (+ its Serbian text in `:app` `format/`), `SessionContainer` / `AppContainer`, `strings_common.xml`, `DECISIONS.md`. Add at the end of the relevant group. On a rebase conflict **keep both sides**; never drop another ticket's code.
- **Your feature's own files** (`feature/<x>/`, `strings_<x>.xml`, your engine package): only you edit them.
- **Room schema JSON** (`android/data/schemas/**`): generated, never hand-merged. Before T043 it is not committed at all. After T043, if your ticket changes an entity, regenerate `1.json` after rebasing and say so in completion notes (D106).
- **Build files and the version catalog:** T001 declares every dependency from TECH §1. If you really need a new one, add it and record a decision.
- **Engine facade `Engine.kt`:** written once by T009; implement your package function, don't edit the facade.
- If a rebase conflict is not trivially "keep both", stop, read the other ticket's completion notes, and resolve it in its favour unless it breaks your acceptance criteria; record what you did.

## 6. Decision numbering

Write new entries in `DECISIONS.md` as `## D??-<oblast>: naslov` (Serbian, same style as the file: kontekst, odluka, razlog, fajlovi; mention your ticket ID). After `git rebase main`, replace each `D??` with the next free number after the last `D` entry on `main`, and update any references to it in your ticket. Keep both sides of any conflict at the end of the file.

## 7. Emulator, devices and secrets

- Only one agent runs instrumented tests (`connectedDebugAndroidTest`) or installs on the emulator at a time. Take the lock before starting the emulator work and release it afterwards:
  ```bash
  LOCK="$ROOT/../trening-wt/.emulator.lock"
  while ! (set -o noclobber; echo "TNNN $(date -Iseconds)" > "$LOCK") 2>/dev/null; do sleep 30; done
  # ... run instrumented tests ...
  rm -f "$LOCK"
  ```
  If the lock is older than 2 hours and its ticket is not `in-progress`, delete it.
- Emulator: AVD `Pixel_9_Pro_XL` (D82). Biometric on the emulator: `adb -e emu finger touch 1`.
- Never create, read or print the release keystore or its passwords (`android/keystore.properties`, TECH §2.5). The user makes them.
- `Podaci/` and image folders are never committed (CLAUDE.md). Android tests never read `Podaci/`.
- `web/` is frozen; the only allowed change is the fixture export script (T002).

## 8. Manual tickets (Owner: user)

Tickets with `**Owner:** user` (T045, T072, T077, T089) are checks on the real phone. Agents never claim them, and they never block agent tickets. When the user reports results, any agent may transcribe them into the ticket's completion notes, set `done`, and open follow-up tickets for failures (next free ID, in the phase folder where they fit, with `Blocked by` set).

## 9. Notes for the orchestrator

- Run at most **4** tickets at once (each Gradle daemon uses ~4 GB, TECH §2.2).
- Prefer frontier tickets on the critical path (see Phases.md).
- `status.sh` warns when an `ALONE` ticket is in progress or waiting.
- New tickets: next free ID (T090…), same format, put in the phase folder where their blockers fit, and update the counts in Phases.md.
