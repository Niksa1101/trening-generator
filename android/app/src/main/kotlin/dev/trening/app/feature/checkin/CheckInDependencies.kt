package dev.trening.app.feature.checkin

import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.checkin.LoadCheckInUseCase
import dev.trening.app.domain.checkin.LoadPostWorkoutUseCase
import dev.trening.app.domain.checkin.ReduceFurtherUseCase
import dev.trening.app.domain.checkin.SavePostWorkoutUseCase
import dev.trening.app.domain.checkin.SubmitCheckInUseCase
import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.CheckInSetup
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.data.repo.PostWorkoutSetup
import java.time.LocalDate

/** Šta ekran provere traži od podataka; test ga zamenjuje lažnim. */
internal interface CheckInActions {
    suspend fun load(): CheckInSetup

    suspend fun submit(
        answers: CheckInAnswers,
        key: String,
    ): CheckInOutcome

    suspend fun reduceFurther(key: String): CheckInOutcome
}

/** Šta ekran unosa posle treninga traži od podataka (T076); test ga zamenjuje lažnim. */
internal interface PostWorkoutActions {
    suspend fun load(date: LocalDate): PostWorkoutSetup

    suspend fun save(
        date: LocalDate,
        answers: PostWorkoutAnswers,
    ): PostWorkoutOutcome
}

/**
 * Fabrika zavisnosti feature-a (D105): use case-ovi feature-a se prave ovde iz [session]
 * (baza, repozitorijumi) i [app] (sat, preferences), a ViewModel ih dobija kroz
 * `viewModel { ... }`. Pravi se jednom po otvorenoj sesiji (`checkinDestinations`).
 *
 * Vlasnik: T071, T076.
 */
class CheckInDependencies internal constructor(
    val app: AppContainer,
    val session: SessionContainer,
    private val actionsOverride: CheckInActions?,
    private val postWorkoutOverride: PostWorkoutActions? = null,
) {
    constructor(app: AppContainer, session: SessionContainer) : this(app, session, null)

    internal val actions: CheckInActions by lazy {
        actionsOverride ?: run {
            val load = LoadCheckInUseCase(session, app.clock)
            val submit = SubmitCheckInUseCase(session, app.clock)
            val reduce = ReduceFurtherUseCase(session, app.clock)
            object : CheckInActions {
                override suspend fun load() = load()

                override suspend fun submit(
                    answers: CheckInAnswers,
                    key: String,
                ) = submit(answers, key)

                override suspend fun reduceFurther(key: String) = reduce(key)
            }
        }
    }

    internal val postWorkout: PostWorkoutActions by lazy {
        postWorkoutOverride ?: run {
            val load = LoadPostWorkoutUseCase(session)
            val save = SavePostWorkoutUseCase(session, app.clock)
            object : PostWorkoutActions {
                override suspend fun load(date: LocalDate) = load(date)

                override suspend fun save(
                    date: LocalDate,
                    answers: PostWorkoutAnswers,
                ) = save(date, answers)
            }
        }
    }
}
