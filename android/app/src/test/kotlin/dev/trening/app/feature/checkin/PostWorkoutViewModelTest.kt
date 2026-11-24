package dev.trening.app.feature.checkin

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.SessionContainer
import dev.trening.app.domain.checkin.SavePostWorkoutUseCase
import dev.trening.app.feature.danas.DanasFixture
import dev.trening.app.testing.UI_WAIT_MS
import dev.trening.app.time.FakeAppClock
import dev.trening.data.db.TreningDatabase
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.SessionStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PostWorkoutViewModelTest {
    @Test
    fun `saving a workout finishes after the screen closes`() =
        runTest {
            val db = TreningDatabase.inMemoryBuilder(ApplicationProvider.getApplicationContext()).build()
            val date = DanasFixture.today
            val fixture = DanasFixture(db)
            fixture.world()
            val session = fixture.session(SessionStatus.COMPLETED)
            val day = checkNotNull(db.planDao().planDay(fixture.day))
            db.planDao().insertPlanDay(
                day.copy(
                    id = 0,
                    layer = PlanLayer.SESSION,
                    sessionId = session.id,
                    sourcePlanDayId = day.id,
                    currentMarker = null,
                ),
            )
            val container = SessionContainer(db)
            val setup = container.postWorkoutRepository.setup(date)
            val persist = SavePostWorkoutUseCase(container, FakeAppClock())
            val started = CompletableDeferred<Unit>()
            val finishSave = CompletableDeferred<Unit>()
            val saved = CompletableDeferred<PostWorkoutOutcome>()
            val actions =
                object : PostWorkoutActions {
                    override suspend fun load(date: LocalDate) = setup

                    override suspend fun save(
                        date: LocalDate,
                        answers: PostWorkoutAnswers,
                    ): PostWorkoutOutcome {
                        started.complete(Unit)
                        finishSave.await()
                        return persist(date, answers).also { saved.complete(it) }
                    }
                }

            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            try {
                val model =
                    ViewModelProvider.create(
                        container,
                        viewModelFactory { initializer { PostWorkoutViewModel(actions, date) } },
                    )[PostWorkoutViewModel::class.java]
                runCurrent()
                model.update { it.copy(rpe = 7) }
                model.save()
                runCurrent()
                assertTrue(started.isCompleted)
                val savingState = model.state.value

                container.destroyViewModels()
                finishSave.complete(Unit)
                val result = withContext(Dispatchers.Default) { withTimeout(UI_WAIT_MS) { saved.await() } }

                assertTrue(result is PostWorkoutOutcome.Saved)
                assertEquals(7, db.sessionDao().session(session.id)?.sessionRpe)
                assertEquals(savingState, model.state.value)
            } finally {
                container.destroyViewModels()
                Dispatchers.resetMain()
                db.close()
            }
        }
}
