package dev.trening.app.release

import android.Manifest
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.platform.app.InstrumentationRegistry
import dev.trening.app.BuildConfig
import dev.trening.app.R
import dev.trening.app.TreningApp
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.danas.DANAS_ACTION_TAG
import dev.trening.app.feature.danas.Danas
import dev.trening.app.feature.evaluacija.EVALUATION_PRIMARY_TAG
import dev.trening.app.feature.test.ResultEntry
import dev.trening.app.feature.test.SaveOutcome
import dev.trening.app.feature.test.TEST_DAN_LOCK_RESULTS_TAG
import dev.trening.app.feature.test.TEST_DAN_SCREEN_TAG
import dev.trening.app.feature.test.TestDan
import dev.trening.app.feature.test.TestDayLoad
import dev.trening.app.feature.test.TestDayRepository
import dev.trening.app.feature.test.testBeepStartTag
import dev.trening.app.feature.test.testCardTag
import dev.trening.app.feature.trening.TRENING_PAGES_TAG
import dev.trening.app.feature.trening.TRENING_SCREEN_TAG
import dev.trening.app.feature.trening.Trening
import dev.trening.app.feature.trening.TreningRepository
import dev.trening.app.feature.trening.pagesOf
import dev.trening.app.feature.trening.treningPageTag
import dev.trening.app.feature.trening.treningSquareTag
import dev.trening.app.feature.wizard.EquipmentAnswers
import dev.trening.app.feature.wizard.GoalsAnswers
import dev.trening.app.feature.wizard.HorizonAnswers
import dev.trening.app.feature.wizard.WIZARD_NEXT_TAG
import dev.trening.app.feature.wizard.WIZARD_SCREEN_TAG
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.feature.wizard.WizardPayload
import dev.trening.app.feature.wizard.WizardPayloadCodec
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.AppShell
import dev.trening.app.time.AppClock
import dev.trening.app.timer.logic.BeepTimerState
import dev.trening.app.timer.logic.RestTimerState
import dev.trening.data.backup.BackupContainer
import dev.trening.data.backup.BackupDatabaseReader
import dev.trening.data.backup.BackupPayload
import dev.trening.data.backup.KdfParams
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInOutcome
import dev.trening.data.repo.PainCellKey
import dev.trening.data.repo.PainEntry
import dev.trening.data.repo.PainSaveOutcome
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutOutcome
import dev.trening.data.repo.ProblemReport
import dev.trening.data.repo.ReplanOutcome
import dev.trening.data.repo.TestResultDraft
import dev.trening.data.repo.TestResultOutcome
import dev.trening.data.repo.retestProtocols
import dev.trening.data.restore.RestoreFiles
import dev.trening.data.restore.RestoreStaging
import dev.trening.data.restore.SqlCipherRestoreDatabases
import dev.trening.data.security.DatabaseOpener
import dev.trening.data.security.OpenResult
import dev.trening.designsystem.theme.TgTheme
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.WizardStep
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.NextActionArgs
import dev.trening.engine.today.NextActionKind
import dev.trening.engine.today.resolveNextAction
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.util.UUID

/** Prolaz kroz produkcijske rute i repozitorijume nad pravim SQLCipher bazama. */
class ReleaseFlowInstrumentedTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrument = InstrumentationRegistry.getInstrumentation()
    private val context = instrument.targetContext
    private val application = context.applicationContext as TreningApp
    private val name = "release-flow-${UUID.randomUUID()}"
    private val liveName = "$name.db"
    private val files = RestoreFiles(context.getDatabasePath("$name-restored.db"), File(context.cacheDir, "$name.key"))
    private val clock = FlowClock()
    private val app = AppContainer(context, clock = clock)
    private lateinit var source: TreningDatabase
    private lateinit var session: SessionContainer
    private var displaySession by mutableStateOf<SessionContainer?>(null)
    private var displayRoute by mutableStateOf<AppRoute?>(null)
    private var presentation by mutableIntStateOf(0)
    private var restored: TreningDatabase? = null

    @Before
    fun setUp() {
        instrument.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        application.overrideContainer(app)
        source =
            (DatabaseOpener(context, liveName).open(ByteArray(32) { (it + 1).toByte() }) as OpenResult.Success).value
        session = SessionContainer(source)
        displaySession = session
        compose.setContent {
            TgTheme {
                key(presentation) {
                    displaySession?.let { active ->
                        AppShell(app, active, startRoute = displayRoute, onConsumeStartRoute = { displayRoute = null })
                    }
                }
            }
        }
    }

    @After
    fun tearDown() {
        runBlocking { app.timerController.endSession() }
        compose.activityRule.scenario.close()
        restored?.close()
        source.close()
        context.deleteDatabase(liveName)
        context.deleteDatabase(files.temp.name)
        application.overrideContainer(null)
    }

    @Test
    fun noviPlanTreningIOporavakPosleVracanogBackupa() {
        awaitTag(DANAS_ACTION_TAG)
        assertEquals(NextActionKind.CONTINUE_SETUP, runBlocking { action(session).kind })
        compose.onNodeWithTag(DANAS_ACTION_TAG).performClick()
        awaitTag(WIZARD_SCREEN_TAG)
        compose.waitUntil(WAIT_MS) { runBlocking { source.profileDao().wizardDraft()?.step == WizardStep.GOALS } }
        confirmWizard()
        enterTestsAndLock()
        val day = train()
        reportAndLogPain(day)
        val before = runBlocking { action(session) }
        assertEquals(NextActionKind.SAFETY_INSTRUCTIONS, before.kind)
        val recovered = runBlocking { restore() }
        assertEquals(before, runBlocking { action(recovered) })
        show(Danas, recovered)
        awaitTag(DANAS_ACTION_TAG)
    }

    @Test
    fun danasRetestEvaluacijaINaredniCiklus() {
        confirmWizard(Goal.IZDRZLJIVOST, horizonWeeks = 52)
        enterTestsAndLock()
        train()
        val cycle = runBlocking { checkNotNull(source.cycleDao().activeCycle()) }
        val retestWeek =
            runBlocking { source.planDao().currentPlanWeeks(cycle.id).last { it.weekKind == WeekKind.RETEST } }
        clock.date = retestWeek.startDate
        checkIn()
        show(Danas)
        assertEquals(NextActionArgs.MODE_RETEST, runBlocking { action(session).args[NextActionArgs.MODE] })
        tapTag(DANAS_ACTION_TAG)
        tapText(R.string.retest_confirm_start)
        awaitTag(TEST_DAN_SCREEN_TAG)
        val battery =
            runBlocking {
                val id = checkNotNull(source.cycleDao().cycle(cycle.id)?.retestBatteryId)
                checkNotNull(source.testDao().battery(id))
            }

        recordRetestDays(battery)
        show(Danas)
        tapTag(DANAS_ACTION_TAG)
        lockResults()
        compose.waitUntil(WAIT_MS) {
            runBlocking { source.testDao().battery(battery.id)?.status == TestBatteryStatus.LOCKED }
        }
        val firstDay = battery.endDate.plusDays(1)
        runBlocking {
            source.profileDao().insertUserRestriction(
                UserRestrictionEntity(
                    kind = RestrictionKind.FORBID_EXERCISE,
                    targetCode = ExerciseCode.ZGIB.code,
                    activeFrom = firstDay,
                    activeTo = firstDay,
                    createdAt = clock.now(),
                ),
            )
        }
        tapTag(DANAS_ACTION_TAG)
        tapTag(EVALUATION_PRIMARY_TAG)
        compose.waitUntil(WAIT_MS) {
            runBlocking { source.cycleDao().activeCycle()?.initialBatteryId == battery.id }
        }
        runBlocking {
            val next = checkNotNull(source.cycleDao().activeCycle())
            assertEquals(CycleStatus.TRAINING, next.status)
            assertEquals(firstDay, next.startDate)
            assertTrue(source.testDao().batteriesOfCycle(next.id).isEmpty())
            val version = checkNotNull(next.currentPlanVersionId)
            val days = source.planDao().daysOfVersion(version)
            assertEquals(firstDay, days.first().date)
            assertEquals(days.size, days.map { it.date }.distinct().size)
            val tree = checkNotNull(source.planDao().currentPlanDayTree(next.id, firstDay))
            assertTrue(tree.blocks.flatMap { it.items }.none { it.exerciseCode == ExerciseCode.ZGIB.code })
            val record = checkNotNull(source.testDao().observation(battery.id, TestCode.Z))
            assertEquals(record.id, source.testDao().currentTrainingMax(TestCode.Z, firstDay)?.sourceObservationId)
        }
        clock.date = firstDay
        show(Danas)
        awaitTag(DANAS_ACTION_TAG)
        assertEquals(NextActionKind.READINESS_CHECK, runBlocking { action(session).kind })
        checkIn()
        show(Danas)
        assertEquals(NextActionKind.START_SESSION, runBlocking { action(session).kind })
        tapTag(DANAS_ACTION_TAG)
        awaitTag(TRENING_SCREEN_TAG)
    }

    private fun recordRetestDays(battery: TestBatteryEntity) {
        val repository = TestDayRepository(session, clock)
        val beepCode = TestCode.BEEP_P
        assertEquals(TestProtocol.BEEP, battery.retestProtocols()[beepCode])
        for (offset in 0L..6L) {
            clock.date = battery.startDate.plusDays(offset)
            if (offset == 4L) assertRetestBlocked(battery)
            checkIn()
            runBlocking {
                val model = (repository.load(clock.date) as TestDayLoad.Ready).model
                for (card in model.cards.filter { it.result == null }) {
                    val entry = if (card.isBeep) ResultEntry(level = 12) else ResultEntry(reps = 26, rir = 3)
                    assertEquals(SaveOutcome.SAVED, repository.save(clock.date, card, entry))
                }
            }
        }
    }

    private fun assertRetestBlocked(battery: TestBatteryEntity) {
        checkIn(illness = true)
        show(Danas)
        tapTag(DANAS_ACTION_TAG)
        awaitTag(TEST_DAN_SCREEN_TAG)
        compose.onNodeWithText(context.getString(R.string.test_dan_retest_blocked)).assertIsDisplayed()
        compose.onNodeWithTag(testBeepStartTag(TestCode.BEEP_P.code)).assertDoesNotExist()
        tapText(R.string.test_dan_retest_review)
        awaitTag(testCardTag(TestCode.Z.code))
        assertTrue(app.timerController.state.value !is BeepTimerState)
        runBlocking {
            val draft = TestResultDraft(TestCode.BEEP_P, TestProtocol.BEEP, ExerciseCode.PROPADANJE, level = 12)
            val result =
                session.testObservationRepository.save(
                    battery.id,
                    clock.date,
                    draft,
                    clock.now(),
                    clock.zone(),
                )
            assertEquals(TestResultOutcome.NotAllowed, result)
            assertNotNull(source.testDao().observation(battery.id, TestCode.Z))
        }
    }

    private fun checkIn(illness: Boolean = false) {
        runBlocking {
            val symptoms = if (illness) listOf(SafetySymptom.ACUTE_ILLNESS) else emptyList()
            val answers = CheckInAnswers(480, 5, 5, 1, 1, symptoms = symptoms)
            assertTrue(
                session.checkInRepository.submit(
                    clock.date,
                    answers,
                    "flow:checkin:$illness:" + clock.date,
                    clock.now(),
                ) is CheckInOutcome.Saved,
            )
        }
    }

    private fun confirmWizard(
        goal: Goal = Goal.IZGLED,
        horizonWeeks: Int = 26,
    ) {
        val payload =
            WizardPayload(
                goals = GoalsAnswers(answers = Goal.entries.associateWith { if (it == goal) 4 else 0 }),
                horizon = HorizonAnswers(weeks = horizonWeeks),
                equipment = EquipmentAnswers(lowBarHeightCm = 85),
            )
        runBlocking {
            session
                .wizardDraftRepository(
                    clock::now,
                ).save(WizardStep.PROPOSAL, WizardPayloadCodec.encode(payload))
        }
        show(Wizard(WizardStep.PROPOSAL.code))
        tapTag(WIZARD_NEXT_TAG)
        tapText(R.string.wizard_backup_later)
        tapText(R.string.wizard_backup_skip_confirm)
        compose.waitUntil(WAIT_MS) { runBlocking { source.profileDao().wizardDraft() == null } }
    }

    private fun enterTestsAndLock() {
        val repository = TestDayRepository(session, clock)
        val end =
            runBlocking {
                val cycle = checkNotNull(source.cycleDao().activeCycle())
                val battery = checkNotNull(source.testDao().battery(checkNotNull(cycle.initialBatteryId)))
                clock.date = battery.endDate
                val model = (repository.load(battery.endDate, review = true) as TestDayLoad.Ready).model
                for (card in model.cards) {
                    val entry =
                        if (card.protocol ==
                            TestProtocol.BEEP
                        ) {
                            ResultEntry(level = 12)
                        } else {
                            ResultEntry(reps = 24, rir = 3)
                        }
                    assertEquals(SaveOutcome.SAVED, repository.save(battery.endDate, card, entry))
                }
                battery.endDate
            }
        show(TestDan(end.toString(), review = true))
        lockResults()
        compose.waitUntil(WAIT_MS) { runBlocking { source.cycleDao().activeCycle()?.status == CycleStatus.TRAINING } }
    }

    private fun lockResults() {
        tapTag(TEST_DAN_LOCK_RESULTS_TAG)
        val confirm = context.getString(R.string.test_dan_lock_action)
        val dialogButton = hasText(confirm) and !hasTestTag(TEST_DAN_LOCK_RESULTS_TAG)
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(dialogButton).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(dialogButton).performClick()
    }

    private fun train(): LocalDate {
        val training = TreningRepository(session, clock)
        val target =
            runBlocking {
                val cycle = checkNotNull(source.cycleDao().activeCycle())
                val version = checkNotNull(cycle.currentPlanVersionId)
                val date =
                    source
                        .planDao()
                        .daysOfVersion(version)
                        .first { it.dayType == DayType.UPPER }
                        .date
                clock.date = date
                val checkIn = CheckInAnswers(sleepMin = 480, sleepQuality = 5, energy = 5, fatigue = 1, stress = 1)
                assertTrue(
                    session.checkInRepository.submit(
                        date,
                        checkIn,
                        "flow:checkin",
                        clock.now(),
                    ) is CheckInOutcome.Saved,
                )
                val day = checkNotNull(training.load(date))
                val item =
                    day.blocks
                        .first {
                            it.restBlock.restKind == RestKind.FIKSNA &&
                                it.items
                                    .singleOrNull()
                                    ?.setCount
                                    ?.let { count -> count > 1 } == true
                        }.items
                        .single()
                val page = pagesOf(day).first { it.contains(item.key) }
                Triple(
                    date,
                    treningPageTag(page.block, page.item),
                    treningSquareTag(item.blockPosition, item.position, 0),
                )
            }
        val (date, pageTag, tag) = target
        show(Trening(date.toString()))
        // D237: jedna vežba po ekranu; stranica se bira iz spiska "Sve vežbe".
        tapTag(TRENING_PAGES_TAG)
        tapTag(pageTag)
        tapTag(tag)
        compose.waitUntil(WAIT_MS) { app.timerController.state.value is RestTimerState }
        runBlocking {
            assertEquals(SessionStatus.IN_PROGRESS, source.sessionDao().sessionOn(date)?.status)
            training.finish(checkNotNull(training.load(date)), "flow:finish")
            app.timerController.endSession()
            val answers = PostWorkoutAnswers(sessionRpe = 5, durationMin = 45, skipReason = SkipReason.OTHER)
            assertTrue(session.postWorkoutRepository.save(date, answers, clock.now(), date) is PostWorkoutOutcome.Saved)
        }
        return date
    }

    private fun reportAndLogPain(day: LocalDate) =
        runBlocking {
            clock.date = day.plusDays(1)
            val started = android.os.SystemClock.elapsedRealtime()
            val change =
                session.reportProblemRepository.report(
                    ProblemReport.Limitation(),
                    "flow:elbow",
                    clock.now(),
                    clock.date,
                )
            val elapsed = android.os.SystemClock.elapsedRealtime() - started
            assertNotNull(change.elbow)
            Log.i("ReleaseFlowPerf", "recompute=${elapsed}ms")
            assertTrue(change.replan is ReplanOutcome.Revised)
            val pain = PainEntry(day, PainMoment.SUTRADAN, PainCellKey.ALL.associateWith { 1 })
            assertTrue(session.elbowRepository.save(pain, clock.now(), clock.date) is PainSaveOutcome.Saved)
            val stop = ProblemReport.HardStop(setOf(SafetySymptom.ACUTE_ILLNESS), null)
            assertNotNull(
                session.reportProblemRepository.report(stop, "flow:safety", clock.now(), clock.date).safetyEventId,
            )
        }

    private suspend fun restore(): SessionContainer {
        val snapshot = BackupDatabaseReader(source).read()
        val payload =
            BackupPayload(
                schemaVersion = TreningDatabase.VERSION,
                appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                engineVersion = ENGINE_VERSION,
                createdAtEpochMs = clock.now().toEpochMilli(),
                sourceInstallationId = snapshot.installationId,
                preferences = emptyMap(),
                tables = snapshot.tables,
            )
        val password = "testna lozinka za backup"
        val bytes = BackupContainer.write(payload, password, KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1))
        val databases = SqlCipherRestoreDatabases(context, files)
        val staging = RestoreStaging(databases, { context.assets.open(it) }, { UUID.randomUUID().toString() })
        val key = ByteArray(32) { (it + 2).toByte() }
        val preview =
            staging.stage(
                BackupContainer.read(bytes, password, TreningDatabase.VERSION),
                key,
                clock.now().toEpochMilli(),
            )
        assertTrue(preview.cycleCount > 0)
        val db = (databases.openMigrated(key) as OpenResult.Success).value.also { restored = it }
        assertEquals(snapshot.tables, BackupDatabaseReader(db).read().tables)
        return SessionContainer(db)
    }

    private suspend fun action(active: SessionContainer): NextAction =
        resolveNextAction(active.todayReader.read(clock.date).snapshot, clock.date)

    private fun show(
        route: AppRoute,
        active: SessionContainer = session,
    ) = compose.runOnUiThread {
        displayRoute = route
        displaySession = active
        presentation++
    }

    private fun awaitTag(tag: String) =
        compose.waitUntil(WAIT_MS) {
            compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()
        }

    private fun tapTag(tag: String) {
        awaitTag(tag)
        val node = compose.onNodeWithTag(tag)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }

    private fun tapText(resource: Int) {
        val label = context.getString(resource)
        compose.waitUntil(WAIT_MS) { compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty() }
        val node = compose.onNodeWithText(label)
        if (!node.isDisplayed()) node.performScrollTo()
        node.performClick()
    }

    private class FlowClock : AppClock {
        @Volatile var date: LocalDate = LocalDate.of(2026, 11, 10)

        override fun now() = date.atTime(8, 0).atZone(zone()).toInstant()

        override fun zone() = AppClock.DEFAULT_ZONE
    }

    private companion object {
        const val WAIT_MS = 20_000L
    }
}
