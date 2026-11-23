package dev.trening.app.domain.checkin

import android.database.sqlite.SQLiteException
import dev.trening.app.di.SessionContainer
import dev.trening.app.time.AppClock
import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.CheckInRepository
import dev.trening.data.repo.CheckInSetup
import dev.trening.engine.model.EngineException
import kotlinx.coroutines.CancellationException

// Komande dnevnog check-in-a (T071, PRD F16.1-F16.2, TECH 5.1). Engine i upis su u `CheckInRepository` (jedna
// transakcija); ovde se samo daju datum i vreme iz `AppClock` i ključ komande koji pravi ViewModel (D102).

/** Šta ekran pita i prikazuje za današnji dan. */
class LoadCheckInUseCase(
    private val repository: CheckInRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.checkInRepository, clock)

    suspend operator fun invoke(): CheckInSetup = repository.setup(clock.today())
}

/**
 * Upis provere spremnosti za danas (DB 5.2): `readiness_log`, bol, `evaluateReadiness`, snapshot sesije i izmene.
 * Isti [key] ne pravi drugi upis; ponovljena provera pre početka treninga zamenjuje snapshot, a posle početka se
 * ništa ne menja ([CheckInOutcome.Locked]).
 */
class SubmitCheckInUseCase(
    private val repository: CheckInRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.checkInRepository, clock)

    suspend operator fun invoke(
        answers: CheckInAnswers,
        key: String,
    ): CheckInOutcome = repository.submit(clock.today(), answers, key, clock.now())
}

/** Dodatno smanjenje današnjeg snapshot-a na zahtev korisnika (F16.2): nikad iznad trenutne doze. */
class ReduceFurtherUseCase(
    private val repository: CheckInRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.checkInRepository, clock)

    suspend operator fun invoke(key: String): CheckInOutcome = repository.reduceFurther(clock.today(), key, clock.now())
}

/** Ponovo računa sačuvanu proveru kad je potvrđena revizija vratila sesiju bez snapshot-a (DB 5.4 korak 7). */
class ReapplyCheckInUseCase(
    private val repository: CheckInRepository,
    private val clock: AppClock,
) {
    constructor(session: SessionContainer, clock: AppClock) : this(session.checkInRepository, clock)

    /** Neuspeh ne ruši "Danas": plan ostaje bez izmena spremnosti, a trening ide putem `missing` (bez povećanja). */
    suspend operator fun invoke(): Boolean =
        try {
            repository.reapplyStored(clock.today(), clock.now())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: SQLiteException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: EngineException) {
            false
        }
}
