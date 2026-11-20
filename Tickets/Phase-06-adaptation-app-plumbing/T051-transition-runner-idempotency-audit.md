# T051 — Transition runner, idempotency & audit

**Phase:** 06 — Adaptation engine & app plumbing
**Status:** done
**Run:** PARALLEL
**Owner:** agent
**Blocked by:** T023, T043
**Covers:** TECH §5.3; DB §1.9, §3.10, §5.9; PRD F21.2, F22.1; D92, D102; AT23 (idempotency part)

## What to build
`:data` `tx/TransitionRunner`. It runs one state-changing command inside a single Room `withTransaction`:
1. Look up the idempotency key in `state_transition`. If it exists, return the stored result without writing anything.
2. Load the entity with its `version`.
3. Run the engine guard (T023 `transition`).
4. `UPDATE … SET state = ?, version = version + 1 WHERE id = ? AND version = ?`. Zero rows → `StaleStateException`.
5. Run the effects lambda.
6. Write one `state_transition` row (command status `applied`, `rejected_stale` or `rejected_guard`) and one `audit_log` row per changed entity.

Also:
- deterministic key builders for D102 (`confirm:…`, `lock:…`, `auto:…`);
- an `IdempotencyKeys` helper for ViewModels: a UUID created when the action is shown, kept in `SavedStateHandle`;
- a small use-case base in `:app` `domain/` that feature tickets use.

## Context for the agent
- Audit `metadata` never holds health values (TECH §5.3).
- Rejected commands are recorded too, so a retry returns the same rejection.

## Acceptance criteria
- [x] The same key twice → the same result and no second write (test).
- [x] An exception thrown mid-transaction leaves no rows (test).
- [x] A stale `version` → `StaleStateException` and a `rejected_stale` record; a guard failure → `rejected_guard`.
- [x] The number of audit rows equals the number of changed entities.
- [x] The ViewModel key survives recreation from `SavedStateHandle` (test).
- [x] Definition of done (README §4).

## Completion notes
Claimed 2026-11-20, branch ticket/T051-transition-runner-idempotency-audit
- Use SessionContainer.transitionRunner for state commands and supply the entity's version-checked DAO update, guard facts and audit descriptions for additional changes. The primary audit row is written automatically.
- TransitionKeys builds the D102 deterministic keys. IdempotencyKeys retains UUIDs in SavedStateHandle and SessionUseCase acquires a lease through SessionManager.
- Verified by TransitionRunnerTest and IdempotencyKeysTest. The tests cover concurrent duplicate calls, stale and guard replays, transactional effect rollback and one audit row per affected entity.
- Decision D?? records how stale rejection survives the exception returned to the caller.
