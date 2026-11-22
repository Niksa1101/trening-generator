package dev.trening.app.domain.revision

import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.repo.PlanRevisionRepository
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionDraft
import dev.trening.data.revision.RevisionPreview
import java.time.LocalDate

// Generički tok revizije plana (T059, DB 5.4, TECH 5.4). Sve promene koje menjaju buduće dane (training max, L/P
// faza, deload, podešavanja, bezbednost) pune isti `RevisionDraft` i idu kroz ova tri use case-a: engine računa van
// njih, a upis je jedna transakcija u `PlanRevisionRepository`. Sat daje `AppClock` (engine ga nema).

/**
 * Upis predloga revizije: nova `plan_version` (`proposed`) od `effective_from`, prethodni otvoren predlog ciklusa
 * postaje `obsolete`. Predlog sa `source = safety` se potvrđuje odmah, bez koraka korisnika (T079).
 */
class ProposeRevisionUseCase(
    private val repository: PlanRevisionRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.planRevisionRepository, clock)

    suspend operator fun invoke(draft: RevisionDraft): ProposeResult =
        repository.propose(draft, clock.now(), clock.today())

    /** Prvi dan koji bi revizija zamenila danas (DB 5.4); `null` kad nema dana za zamenu. */
    suspend fun effectiveFrom(cycleId: Long): LocalDate? = repository.effectiveFrom(cycleId, clock.today())
}

/**
 * Potvrda predloga jednim korakom (DB 5.4 koraci 1-10, jedna transakcija). [version] je `plan_version.version` koji
 * je ekran prikazao: ključ komande je `confirm:plan_version:{id}:v{version}`, pa dupli tap ne radi dvaput.
 */
class ConfirmRevisionUseCase(
    private val repository: PlanRevisionRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.planRevisionRepository, clock)

    suspend operator fun invoke(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision = repository.confirm(planVersionId, version, clock.now(), clock.today())
}

/** Odbijanje predloga: važeći plan ostaje, a predlog i njegovi uzroci postaju `rejected`. */
class RejectRevisionUseCase(
    private val repository: PlanRevisionRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.planRevisionRepository, clock)

    suspend operator fun invoke(
        planVersionId: Long,
        version: Int,
    ): RevisionDecision = repository.reject(planVersionId, version, clock.now(), clock.today())
}

/** Podaci za ekran "Potvrdi promenu" (razlog, pre → posle, da li predlog još važi). */
class RevisionPreviewUseCase(
    private val repository: PlanRevisionRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.planRevisionRepository, clock)

    suspend operator fun invoke(planVersionId: Long): RevisionPreview? =
        repository.preview(planVersionId, clock.today())
}

/**
 * Ponovno računanje posle "Stanje se promenilo": tok koji je napravio predlog (T076, T080, T081, T083...) zna
 * ulaz za engine, pa ga ekran poziva kroz ovaj interfejs. Vraća novi predlog, ili razlog zašto ga nema.
 */
fun interface RevisionRecomputer {
    suspend fun recompute(staleProposalId: Long): ProposeResult
}
