package dev.trening.data.repo

import dev.trening.data.db.InjuryTestFixtures
import dev.trening.data.db.TestDatabases
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.GoalPriorities
import dev.trening.data.db.mapper.ScheduleJson
import dev.trening.data.db.mapper.toGeneratedDay
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import dev.trening.engine.rules.RuleOverrides
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class TrainingSettingsRepositoryTest {
    private lateinit var db: TreningDatabase
    private lateinit var w: RevisionWorld
    private lateinit var repo: TrainingSettingsRepository
    private val plans get() = db.planDao()
    private val profiles get() = db.profileDao()

    @Before
    fun setUp() {
        db = TestDatabases.inMemory()
        w = RevisionWorld(db)
        repo = TrainingSettingsRepository(db)
        runBlocking {
            profiles.insertTrainingProfile(TrainingProfileEntity(createdAt = w.now, updatedAt = w.now))
            profiles.insertEquipmentItem(EquipmentItemEntity(kind = EquipmentKind.PULLUP_BAR, addedAt = w.now))
            profiles.insertEquipmentItem(EquipmentItemEntity(kind = EquipmentKind.DIP_BARS, addedAt = w.now))
        }
    }

    @After
    fun tearDown() = db.close()

    private fun currentDays(): List<GeneratedDay> =
        runBlocking {
            plans.currentPlanDayTreesFrom(w.cycle, LocalDate.parse("2000-01-01")).map {
                it.toGeneratedDay(WeekKind.TRENING)
            }
        }

    private fun List<GeneratedDay>.items() = flatMap { day -> day.blocks.flatMap { it.items } }

    private fun List<GeneratedDay>.from(date: LocalDate) = filter { LocalDate.parse(it.date) >= date }

    private fun List<GeneratedDay>.before(date: LocalDate) = filter { LocalDate.parse(it.date) < date }

    /** Pregled, upis i potvrda (jedan korak korisnika); vraća pregled. */
    private fun applyAndConfirm(change: SettingsChange): SettingsPreview =
        runBlocking {
            val preview = repo.preview(change, w.today)
            val result = repo.apply(preview, "Probno objašnjenje", w.now, w.today)
            val revised = result as SettingsApplyResult.Revised
            assertEquals(DecisionStatus.CONFIRMED, plans.planVersion(revised.planVersionId)?.status)
            preview
        }

    @Test
    fun `raspored vazi za sledeci ciklus i ne dira dane aktivnog ciklusa`() =
        runBlocking {
            val before = currentDays()
            val schedule =
                ScheduleDay.entries.associateWith { ScheduleSlot.ODMOR } +
                    mapOf(
                        ScheduleDay.PON to ScheduleSlot.UPPER,
                        ScheduleDay.UTO to ScheduleSlot.NOGE,
                        ScheduleDay.CET to ScheduleSlot.UPPER,
                        ScheduleDay.SUB to ScheduleSlot.UPPER,
                    )
            val preview = repo.preview(SettingsChange.Raspored(schedule), w.today)
            assertTrue(preview.consequence is SettingsConsequence.NextCycle)
            assertEquals(SettingsApplyResult.Saved, repo.apply(preview, null, w.now, w.today))
            assertEquals(ScheduleJson.encode(schedule), checkNotNull(profiles.trainingProfile()).scheduleJson)
            assertEquals(before, currentDays())
            assertEquals(1, plans.maxRevisionNo(w.cycle))
        }

    @Test
    fun `neispravan raspored se ne upisuje`() =
        runBlocking {
            val schedule = ScheduleDay.entries.associateWith { ScheduleSlot.UPPER }
            val result = repo.apply(repo.preview(SettingsChange.Raspored(schedule), w.today), null, w.now, w.today)
            assertTrue(result is SettingsApplyResult.Invalid)
            assertEquals(1, checkNotNull(profiles.trainingProfile()).version)
        }

    @Test
    fun `prioriteti se cuvaju bez revizije, pogresan zbir se odbija`() =
        runBlocking {
            val bad = repo.preview(SettingsChange.Prioriteti(GoalPriorities(50, 30, 30)), w.today)
            assertTrue(repo.apply(bad, null, w.now, w.today) is SettingsApplyResult.Invalid)
            val good = repo.preview(SettingsChange.Prioriteti(GoalPriorities(50, 30, 20)), w.today)
            assertTrue(good.consequence is SettingsConsequence.NextCycle)
            assertEquals(SettingsApplyResult.Saved, repo.apply(good, null, w.now, w.today))
            assertEquals(50, checkNotNull(profiles.trainingProfile()).priorityMaxPct)
        }

    @Test
    fun `uklonjena sipka pravi reviziju od effective_from`() {
        val stored = currentDays()
        val preview =
            applyAndConfirm(SettingsChange.Oprema(listOf(EquipmentSpec(EquipmentKind.DIP_BARS))))
        val consequence = preview.consequence as SettingsConsequence.Revision
        assertEquals(w.today, consequence.from)
        assertTrue(consequence.removedItems > 0)
        assertEquals(listOf(EquipmentKind.PULLUP_BAR), preview.removedEquipment)
        val after = currentDays()
        assertEquals(stored.before(w.today), after.before(w.today))
        assertTrue(
            after.from(w.today).items().none { EquipmentKind.PULLUP_BAR in getExercise(it.exerciseCode).equipment },
        )
        runBlocking {
            assertEquals(listOf(EquipmentKind.DIP_BARS), profiles.availableEquipment().map { it.kind })
            val current = checkNotNull(plans.currentPlanDay(w.cycle, w.today))
            val revision = checkNotNull(plans.planVersion(current.planVersionId))
            assertEquals(ReasonCode.EQUIPMENT_CHANGE, revision.reasonCode)
            assertEquals(DecisionStatus.CONFIRMED, revision.status)
            assertEquals("Probno objašnjenje", revision.explanation)
        }
    }

    @Test
    fun `prekid potvrde vraca opremu predlog i dane na prethodno stanje`() =
        runBlocking {
            val before = currentDays()
            val change = SettingsChange.Oprema(listOf(EquipmentSpec(EquipmentKind.DIP_BARS)))
            val preview = repo.preview(change, w.today)
            val sql = db.openHelper.writableDatabase
            sql.execSQL(
                """
                CREATE TRIGGER fail_confirmation BEFORE UPDATE OF status ON plan_version
                WHEN NEW.status = 'confirmed' AND OLD.status = 'proposed'
                BEGIN SELECT RAISE(ABORT, 'simulirani prekid potvrde'); END
                """.trimIndent(),
            )
            assertEquals(SettingsApplyResult.Stale, repo.apply(preview, null, w.now, w.today))
            assertEquals(
                setOf(EquipmentKind.PULLUP_BAR, EquipmentKind.DIP_BARS),
                profiles
                    .availableEquipment()
                    .map {
                        it.kind
                    }.toSet(),
            )
            assertEquals(before, currentDays())
            assertEquals(1, plans.maxRevisionNo(w.cycle))
            sql.execSQL("DROP TRIGGER fail_confirmation")
            val fresh = repo.preview(change, w.today)
            assertTrue(repo.apply(fresh, null, w.now, w.today) is SettingsApplyResult.Revised)
            assertEquals(listOf(EquipmentKind.DIP_BARS), profiles.availableEquipment().map { it.kind })
            assertEquals(2, plans.maxRevisionNo(w.cycle))
        }

    @Test
    fun `kada se datum primene promeni oprema se ne cuva bez novog pregleda`() =
        runBlocking {
            val change = SettingsChange.Oprema(listOf(EquipmentSpec(EquipmentKind.DIP_BARS)))
            val preview = repo.preview(change, w.today)
            val tomorrow = w.today.plusDays(1)
            assertTrue(preview.consequence is SettingsConsequence.Revision)
            assertEquals(SettingsApplyResult.Stale, repo.apply(preview, null, w.now.plusSeconds(86_400), tomorrow))
            assertEquals(
                setOf(EquipmentKind.PULLUP_BAR, EquipmentKind.DIP_BARS),
                profiles.availableEquipment().map { it.kind }.toSet(),
            )
            assertEquals(1, plans.maxRevisionNo(w.cycle))
        }

    @Test
    fun `ogranicenje zgibova pravi reviziju, a ukidanje vazi od sledeceg racunanja`() {
        val forbid = Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.ZGIB)
        applyAndConfirm(SettingsChange.Stanje(listOf(forbid), true, false, null))
        assertTrue(
            currentDays().from(w.today).items().none { getExercise(it.exerciseCode).family == ExerciseFamily.ZGIB },
        )
        runBlocking {
            assertEquals(1, profiles.activeUserRestrictions(w.today).size)
            assertTrue(checkNotNull(profiles.trainingProfile()).medicalTrainingRestriction)

            val release = repo.preview(SettingsChange.Stanje(emptyList(), false, false, null), w.today)
            assertEquals(SettingsConsequence.NoPlanChange, release.consequence)
            assertEquals(SettingsApplyResult.Saved, repo.apply(release, null, w.now, w.today))
            assertTrue(profiles.activeUserRestrictions(w.today).isEmpty())
            assertTrue(profiles.userRestrictions().isEmpty())
        }
    }

    @Test
    fun `tolerisana doza menja plan samo u lakat rezimu`() {
        val exercise = ExerciseCode.SKLEK
        assertTrue(currentDays().from(w.today).items().any { it.exerciseCode == exercise && (it.reps ?: 0) > 2 })
        val change = SettingsChange.Tolerisano(setOf(exercise), listOf(ToleratedVolume(exercise, repsPerSet = 2)))
        runBlocking {
            assertEquals(SettingsConsequence.NoPlanChange, repo.preview(change, w.today).consequence)
            db.injuryDao().insertInjuryState(InjuryTestFixtures.injuryState())
        }
        val preview = applyAndConfirm(change)
        assertTrue(preview.consequence is SettingsConsequence.Revision)
        assertTrue(
            currentDays()
                .from(w.today)
                .items()
                .filter { it.exerciseCode == exercise }
                .all { (it.reps ?: 0) <= 2 },
        )
        runBlocking {
            val stored = checkNotNull(profiles.currentToleratedReference(exercise.code, "std"))
            assertEquals(2, stored.repsPerSet)
        }
    }

    @Test
    fun `izmenjen tekst rehaba se vidi u buducim danima`() {
        fun rehabTexts(days: List<GeneratedDay>) =
            days
                .flatMap { it.blocks }
                .filter {
                    it.kind == BlockKind.TEKST &&
                        it.meta.stringOrNull(MetaKeys.EXERCISE_CODE) == ExerciseCode.REHAB_PODLAKTICE.code
                }.map { it.text }
        val stored = currentDays()
        assertTrue(rehabTexts(stored.from(w.today)).isNotEmpty())
        applyAndConfirm(SettingsChange.RehabPrehab(DEFAULT_FIXED_ITEMS.copy(rehabText = "Ekscentrik podlaktice 3×15")))
        val after = currentDays()
        assertTrue(rehabTexts(after.from(w.today)).all { it == "Ekscentrik podlaktice 3×15" })
        assertEquals(rehabTexts(stored.before(w.today)), rehabTexts(after.before(w.today)))
        runBlocking { assertEquals("Ekscentrik podlaktice 3×15", checkNotNull(profiles.trainingProfile()).rehabText) }
    }

    @Test
    fun `pragovi se cuvaju bez revizije`() =
        runBlocking {
            val overrides =
                RuleOverrides.of(
                    mapOf(RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW.code to 7.0),
                    RuleConfigs.current,
                )
            val preview = repo.preview(SettingsChange.Pragovi(overrides), w.today)
            assertEquals(SettingsConsequence.FutureEvaluations, preview.consequence)
            assertEquals(SettingsApplyResult.Saved, repo.apply(preview, null, w.now, w.today))
            assertEquals(overrides, checkNotNull(repo.load(w.today)).profile.ruleOverrides)
            assertEquals(1, plans.maxRevisionNo(w.cycle))
        }

    @Test
    fun `bez promene nema revizije`() =
        runBlocking {
            val preview = repo.preview(SettingsChange.RehabPrehab(DEFAULT_FIXED_ITEMS), w.today)
            assertEquals(SettingsConsequence.NoPlanChange, preview.consequence)
            assertEquals(SettingsApplyResult.Saved, repo.apply(preview, null, w.now, w.today))
            assertFalse(plans.maxRevisionNo(w.cycle) > 1)
        }
}
