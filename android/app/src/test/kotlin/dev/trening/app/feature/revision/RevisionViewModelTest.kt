package dev.trening.app.feature.revision

import android.database.sqlite.SQLiteException
import dev.trening.app.domain.revision.RevisionRecomputer
import dev.trening.data.revision.ProposeResult
import dev.trening.data.revision.RevisionDecision
import dev.trening.data.revision.RevisionPreviewState
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.ReasonCode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RevisionViewModelTest {
    private val open = RevisionTestSupport.preview()
    private val actions = FakeRevisionActions()

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(recomputer: RevisionRecomputer? = null) = RevisionViewModel(7, actions, recomputer)

    @Test
    fun `otvoren predlog se prikazuje sa razlogom i razlikom`() {
        val state = viewModel().state.value
        assertEquals(RevisionSheetState.Open(open), state)
    }

    @Test
    fun `zastareo predlog je stale a odluceni su potvrdjen i odbijen`() {
        actions.previews[7] = RevisionTestSupport.preview(RevisionPreviewState.STALE)
        assertEquals(RevisionSheetState.Stale(canRecompute = false), viewModel().state.value)
        actions.previews[7] = RevisionTestSupport.preview(RevisionPreviewState.CONFIRMED)
        assertTrue((viewModel().state.value as RevisionSheetState.Decided).outcome == RevisionOutcome.CONFIRMED)
        actions.previews[7] = RevisionTestSupport.preview(RevisionPreviewState.REJECTED)
        assertTrue((viewModel().state.value as RevisionSheetState.Decided).outcome == RevisionOutcome.REJECTED)
        actions.previews.clear()
        assertEquals(RevisionSheetState.Missing, viewModel().state.value)
    }

    @Test
    fun `potvrda salje id i verziju prikazanog predloga`() {
        val vm = viewModel()
        vm.confirm()
        assertEquals(listOf(7L to 1), actions.confirms)
        assertEquals(RevisionSheetState.Decided(RevisionOutcome.CONFIRMED, open), vm.state.value)
    }

    @Test
    fun `dupli tap dok je potvrda u toku salje jednu komandu`() {
        val gate = CompletableDeferred<RevisionDecision>()
        actions.confirmResult = { gate.await() }
        val vm = viewModel()
        vm.confirm()
        vm.confirm()
        vm.reject()
        assertEquals(1, actions.confirms.size)
        assertTrue(actions.rejects.isEmpty())
        assertEquals(RevisionSheetState.Open(open, busy = true), vm.state.value)
        gate.complete(RevisionDecision.Applied(7, DecisionStatus.CONFIRMED))
        assertEquals(RevisionSheetState.Decided(RevisionOutcome.CONFIRMED, open), vm.state.value)
        vm.confirm()
        assertEquals(1, actions.confirms.size)
    }

    @Test
    fun `odbijanje cuva plan i prikazuje ishod`() {
        val vm = viewModel()
        vm.reject()
        assertEquals(listOf(7L to 1), actions.rejects)
        assertEquals(RevisionSheetState.Decided(RevisionOutcome.REJECTED, open), vm.state.value)
    }

    @Test
    fun `stanje se promenilo vodi na ponovno racunanje`() {
        actions.confirmResult = { RevisionDecision.Stale }
        val calls = mutableListOf<Long>()
        actions.previews[9] = RevisionTestSupport.preview(id = 9, version = 1)
        val vm =
            viewModel(
                RevisionRecomputer {
                    calls += it
                    ProposeResult.Proposed(9, DecisionStatus.PROPOSED, LocalDate.parse("2026-12-02"), created = true)
                },
            )
        vm.confirm()
        assertEquals(RevisionSheetState.Stale(canRecompute = true), vm.state.value)

        vm.recompute()
        assertEquals(listOf(7L), calls)
        assertEquals(RevisionSheetState.Open(RevisionTestSupport.preview(id = 9)), vm.state.value)
        vm.confirm()
        assertEquals(listOf(7L to 1, 9L to 1), actions.confirms)
    }

    @Test
    fun `ponovno racunanje bez novog predloga ostaje na stale uz poruku`() {
        actions.confirmResult = { RevisionDecision.Stale }
        val vm = viewModel(RevisionRecomputer { ProposeResult.NothingToRevise })
        vm.confirm()
        vm.recompute()
        assertEquals(RevisionSheetState.Stale(canRecompute = true, failed = true), vm.state.value)
    }

    @Test
    fun `nedozvoljen prelaz osvezava prikaz iz baze`() {
        actions.confirmResult = {
            actions.previews[7] = RevisionTestSupport.preview(RevisionPreviewState.REJECTED)
            RevisionDecision.NotAllowed(ReasonCode.TRANSITION_NOT_ALLOWED)
        }
        val vm = viewModel()
        vm.confirm()
        assertTrue((vm.state.value as RevisionSheetState.Decided).outcome == RevisionOutcome.REJECTED)
    }

    @Test
    fun `greska baze ostaje na predlogu i dozvoljava ponovni pokusaj`() {
        var attempt = 0
        actions.confirmResult = {
            if (attempt++ == 0) throw SQLiteException("test") else RevisionDecision.Applied(7, DecisionStatus.CONFIRMED)
        }
        val vm = viewModel()
        vm.confirm()
        assertEquals(RevisionSheetState.Open(open, busy = false, failed = true), vm.state.value)
        vm.confirm()
        assertEquals(RevisionSheetState.Decided(RevisionOutcome.CONFIRMED, open), vm.state.value)
        assertEquals(listOf(7L to 1, 7L to 1), actions.confirms)
    }
}
