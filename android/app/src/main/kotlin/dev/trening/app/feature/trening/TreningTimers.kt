package dev.trening.app.feature.trening

import dev.trening.app.log.Logx
import dev.trening.app.timer.logic.ActiveTimer
import dev.trening.app.timer.logic.BeepTest
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.EmomTimerState
import dev.trening.app.timer.logic.ROUND_BLOCK_KINDS
import dev.trening.app.timer.logic.TimerOwner
import dev.trening.app.timer.logic.emomIntervals
import dev.trening.app.timer.logic.onSetChecked
import dev.trening.app.timer.logic.perRepReferenceIndex
import dev.trening.app.timer.logic.startEmom
import dev.trening.app.timer.service.TimerController
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TestCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID

private const val TAG = "trening_timers"

/** Priprema (3-2-1) pre prvog intervala EMOM-a i pre beep testa, kao u PWA (T062). */
internal const val LEAD_IN_MS = 10_000L

/**
 * Veza ekrana Trening i procesnog tajmera (T062, PRD F6.1, F22, TECH 8.2). Cekiranje serije pokrece planiranu
 * pauzu preko `afterSet`/`restPlan`; izmena vec cekirane serije ne dira tajmer koji radi. Servis tajmera
 * pocinje sa prvom cekiranom serijom i staje kad se dan zatvori; dok radi, auto-lock ceka (`TrainingLockDeferral`).
 * EMOM ekran adresira serije kljucem `(blok, stavka)`: `EmomTimerState.blockId` je pozicija bloka, a
 * `EmomSet.planItemId` pozicija stavke (ID reda prelazi sa plan stavke na snapshot stavku, D180).
 */
internal class TreningTimers(
    private val controller: TimerController,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    val timer: StateFlow<ActiveTimer?> get() = controller.state

    /**
     * Serija je cekirana. [day] je dan posle upisa. Pokrece servis, zatim pauzu; kad je upisana poslednja potrebna
     * serija ([dayCompleted]) sesija tajmera se zavrsava. [edit] = izmena vec cekirane serije: nista se ne pokrece.
     */
    suspend fun onSetChecked(
        day: DayModel,
        key: ItemKey,
        setIndex: Int,
        edit: Boolean,
        dayCompleted: Boolean,
    ) {
        if (dayCompleted) {
            onDayClosed(day)
            return
        }
        if (!startSession()) return
        if (edit) return
        val current = controller.state.value
        // Dok radi EMOM, cekirani intervali ne pokrecu pauzu (EMOM ima svoj tajmer).
        if (current is EmomTimerState) return
        val block = day.blocks.firstOrNull { it.position == key.block } ?: return
        val item = block.items.firstOrNull { it.key == key } ?: return
        if (!roundDone(block, setIndex, item)) return
        val reference =
            if (block.restBlock.restKind == RestKind.PO_PONAVLJANJU) {
                block.items.getOrNull(perRepReferenceIndex(block.items.map { it.restItem })) ?: item
            } else {
                item
            }
        val reps = reference.squares.getOrNull(setIndex)?.let { it.actualReps ?: it.targetReps }
        val next =
            onSetChecked(
                current = current,
                block = block.restBlock,
                item = item.restItem,
                setIndex = setIndex,
                reps = reps,
                id = newId(),
                dayId = day.planDayId,
                title = block.title,
                now = controller.now(),
            )
        if (next != null && next !== current) start(next)
    }

    /** Pocinje EMOM bloka od prvog neurađenog intervala; `false` kad je blok odrađen ili nema interval. */
    suspend fun startEmom(
        day: DayModel,
        block: BlockModel,
    ): Boolean {
        val items = block.items
        val intervals = emomIntervals(block.restBlock.sets, block.restBlock.meta, items.size)
        val from =
            intervals.indexOfFirst { interval ->
                interval.items.any { items[it].squares.getOrNull(interval.setIndex)?.status == SquareStatus.PENDING }
            }
        if (from < 0) return false
        val timer =
            startEmom(
                id = newId(),
                dayId = day.planDayId,
                blockId = block.position.toLong(),
                title = block.title,
                block = block.restBlock,
                itemIds = items.map { it.position.toLong() },
                itemLabels = items.map { "${it.name} ${it.dose}".trim() },
                now = controller.now(),
                fromInterval = from,
                delayMs = LEAD_IN_MS,
            ) ?: return false
        return startSession() && start(timer)
    }

    /** Pokrece beep test bloka (F6.3); rezultat upisuje ekran testa. */
    suspend fun startBeep(
        day: DayModel,
        block: BlockModel,
    ): Boolean {
        val code = block.beepTest ?: return false
        return startBeepTest(code, day.planDayId, TimerOwner.PLAN_DAY, block.title)
    }

    /** Beep test može pripadati danu plana ili bateriji testova (TestDan, T063). */
    suspend fun startBeepTest(
        code: TestCode,
        ownerId: Long,
        owner: TimerOwner,
        title: String,
    ): Boolean {
        val clock = BeepTest.clock(code, controller.now(), LEAD_IN_MS) ?: return false
        return startSession() && start(BeepTimerState(newId(), ownerId, title, clock, code, owner))
    }

    suspend fun markEmomChecked(intervalIndex: Int) = controller.markEmomChecked(intervalIndex)

    suspend fun stopBlockedTest(codes: Set<TestCode>) {
        if (codes.isEmpty()) return
        controller.restore()
        controller.endSessionIf { active ->
            active is BeepTimerState && active.owner == TimerOwner.TEST_BATTERY && active.testCode in codes
        }
    }

    /**
     * Dan je zatvoren (zavrsen, delimican, preskocen): servis tajmera staje, auto-lock se vraca na normalno.
     * [closedHere] = `false` pri samom otvaranju ekrana: zatvoren je stariji dan, pa se dira samo njegov tajmer.
     */
    suspend fun onDayClosed(
        day: DayModel,
        closedHere: Boolean = true,
    ) {
        controller.endSessionIf { active ->
            if (active == null) closedHere else active.owner == TimerOwner.PLAN_DAY && active.dayId == day.planDayId
        }
    }

    suspend fun endSession() = controller.endSession()

    private suspend fun startSession(): Boolean = guarded { controller.startSession() }

    private suspend fun start(timer: ActiveTimer): Boolean = guarded { controller.start(timer) }

    /** Servis ne sme da obori upis serije: neuspeh pokretanja (npr. zabrana iz pozadine) samo gasi tajmer. */
    private suspend fun guarded(block: suspend () -> Unit): Boolean =
        try {
            block()
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IllegalStateException) {
            Logx.w(TAG, "timer_start_failed", failure)
            false
        } catch (failure: SecurityException) {
            Logx.w(TAG, "timer_start_failed", failure)
            false
        }

    /** Krug superseta i kompleksa se zavrsava tek kad su sve potrebne stavke uradjene (pauza ide posle kruga). */
    private fun roundDone(
        block: BlockModel,
        setIndex: Int,
        item: ItemModel,
    ): Boolean {
        val required = block.items.filter { !it.penalty }
        if (block.kind !in ROUND_BLOCK_KINDS || required.size <= 1 || item.penalty) return true
        return required.all {
            val square = it.squares.getOrNull(setIndex)
            square == null || square.status == SquareStatus.DONE || square.status == SquareStatus.CANCELLED
        }
    }
}
