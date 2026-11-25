package dev.trening.app.feature.lakat

import android.database.sqlite.SQLiteException
import dev.trening.app.time.AppClock
import dev.trening.data.repo.ElbowOverview
import dev.trening.data.repo.ElbowRepository
import dev.trening.data.repo.PainEntry
import dev.trening.data.repo.PainEntrySetup
import dev.trening.data.repo.PainSaveOutcome
import dev.trening.data.repo.PhaseDecisionResult
import dev.trening.data.repo.TurnOffResult
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.PainMoment
import kotlinx.coroutines.CancellationException
import java.time.LocalDate

/** Šta ekrani Lakat i unos bola traže od podataka (T080); test ga zamenjuje lažnim. */
internal interface LakatActions {
    suspend fun overview(): ElbowOverview

    suspend fun setup(
        date: LocalDate,
        moment: PainMoment,
    ): PainEntrySetup

    suspend fun save(entry: PainEntry): PainSaveOutcome

    suspend fun confirm(
        decisionId: Long,
        version: Int,
    ): PhaseDecisionResult

    suspend fun reject(
        decisionId: Long,
        version: Int,
    ): PhaseDecisionResult

    suspend fun turnOff(version: Int): TurnOffResult
}

/** Prave akcije nad [ElbowRepository]; datum i vreme su iz `AppClock`. */
internal class RepositoryLakatActions(
    private val repository: () -> ElbowRepository,
    private val clock: AppClock,
) : LakatActions {
    override suspend fun overview() = repository().overview(clock.today())

    override suspend fun setup(
        date: LocalDate,
        moment: PainMoment,
    ) = repository().setup(date, moment, clock.today())

    override suspend fun save(entry: PainEntry) = repository().save(entry, clock.now(), clock.today())

    override suspend fun confirm(
        decisionId: Long,
        version: Int,
    ) = repository().confirm(decisionId, version, clock.now(), clock.today())

    override suspend fun reject(
        decisionId: Long,
        version: Int,
    ) = repository().reject(decisionId, version, clock.now(), clock.today())

    override suspend fun turnOff(version: Int) = repository().turnOff(version, clock.now(), clock.today())
}

/** Akcije feature-a iz fabrike zavisnosti (D105); repozitorijum se pravi pri pozivu, dok je sesija otvorena. */
internal fun LakatDependencies.lakatActions(): LakatActions =
    RepositoryLakatActions({ session.elbowRepository }, app.clock)

/** Greška baze ili engine-a postaje [fallback]; otkazivanje se prosleđuje. Ništa zdravstveno se ne loguje. */
internal suspend fun <T> lakatGuarded(
    fallback: T,
    block: suspend () -> T,
): T =
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: SQLiteException) {
        fallback
    } catch (_: IllegalStateException) {
        fallback
    } catch (_: IllegalArgumentException) {
        fallback
    } catch (_: EngineException) {
        fallback
    }
