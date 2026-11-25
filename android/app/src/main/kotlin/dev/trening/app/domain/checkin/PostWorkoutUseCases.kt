package dev.trening.app.domain.checkin

import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.repo.ElbowRepository
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.data.repo.PostWorkoutRepository
import dev.trening.data.repo.PostWorkoutSetup
import java.time.LocalDate

// Komande unosa posle treninga (T076, PRD F5.5, F16.1). Upis i procena trenda su u `PostWorkoutRepository`; ovde se
// samo daju datum i vreme iz `AppClock`. Upis je prirodno idempotentan, pa ključ komande nije potreban.

/** Šta se pita za sesiju na [date] i šta je već sačuvano. */
class LoadPostWorkoutUseCase(
    private val repository: PostWorkoutRepository,
) {
    constructor(session: SessionContainer) : this(session.postWorkoutRepository)

    suspend operator fun invoke(date: LocalDate): PostWorkoutSetup = repository.setup(date)
}

/**
 * Upis odgovora (session RPE, trajanje, RIR, bol, razlog preskakanja) i procena trenda. Ako trend traži
 * rasterećenje, predlog se pravi kroz reviziju plana (T059) i čeka potvrdu na "Danas".
 */
class SavePostWorkoutUseCase(
    private val repository: PostWorkoutRepository,
    private val clock: AppClock,
    private val elbows: ElbowRepository? = null,
) {
    constructor(
        session: SessionContainer,
        clock: AppClock,
    ) : this(session.postWorkoutRepository, clock, session.elbowRepository)

    suspend operator fun invoke(
        date: LocalDate,
        answers: PostWorkoutAnswers,
    ): PostWorkoutOutcome {
        val now = clock.now()
        val today = clock.today()
        val outcome = repository.save(date, answers, now, today)
        if (outcome is PostWorkoutOutcome.Saved) elbows?.evaluate(now, today)
        return outcome
    }
}
