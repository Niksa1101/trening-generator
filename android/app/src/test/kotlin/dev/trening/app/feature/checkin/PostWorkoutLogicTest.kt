package dev.trening.app.feature.checkin

import dev.trening.data.repo.PainSpec
import dev.trening.data.repo.PostPain
import dev.trening.data.repo.PostWorkoutAnswers
import dev.trening.data.repo.PostWorkoutSetup
import dev.trening.data.repo.RirQuestion
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.Side
import dev.trening.engine.model.SkipReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PostWorkoutLogicTest {
    private val elbowOuter = PainSpec(BodyRegion.ELBOW, PainLocation.SPOLJA, required = true)
    private val shoulder = PainSpec(BodyRegion.SHOULDER, PainLocation.OPSTE, required = false)

    private fun setup(
        unrecorded: Int = 0,
        emom: Boolean = false,
        suggested: Int? = null,
        pain: List<PainSpec> = listOf(shoulder),
    ) = PostWorkoutSetup(
        date = LocalDate.of(2026, 12, 5),
        sessionStatus = SessionStatus.COMPLETED,
        rirQuestions = listOf(RirQuestion(ExerciseCode.SKLEK, 7L, 2, 2, null)),
        hasEmom = emom,
        unrecordedSets = unrecorded,
        pain = pain,
        suggestedDurationMin = suggested,
        saved = null,
    )

    @Test
    fun `napor je jedino obavezno polje kad nema nezabelezenih serija ni povrede`() {
        val setup = setup()

        assertEquals(listOf(PostMissing.RPE), PostWorkoutDraft().missing(setup))
        assertTrue(PostWorkoutDraft(rpe = 6).missing(setup).isEmpty())
    }

    @Test
    fun `razlog i bol aktivne povrede su obavezni kad postoje`() {
        val setup = setup(unrecorded = 2, pain = listOf(elbowOuter))

        assertEquals(
            listOf(PostMissing.SKIP_REASON, PostMissing.PAIN),
            PostWorkoutDraft(rpe = 6).missing(setup),
        )
        val draft =
            PostWorkoutDraft(
                rpe = 6,
                skipReason = SkipReason.TIME,
                pain =
                    mapOf(PainKey(BodyRegion.ELBOW, PainLocation.SPOLJA) to 0),
            )
        assertTrue(draft.missing(setup).isEmpty())
    }

    @Test
    fun `unos sadrzi samo ono sto je prikazano`() {
        val setup = setup(emom = false)
        val draft =
            PostWorkoutDraft(
                rpe = 7,
                rir = mapOf(7L to 2, 99L to 4),
                emomOk = true,
                painOn = false,
                pain = mapOf(PainKey(BodyRegion.SHOULDER, PainLocation.OPSTE) to 5),
                skipReason = SkipReason.TIME,
            )

        val answers = draft.toAnswers(setup)

        assertEquals(mapOf(7L to 2), answers.rir)
        assertNull(answers.emomTechniqueOk)
        assertTrue(answers.pain.isEmpty())
        assertNull(answers.skipReason)
        assertNull(answers.durationMin)
    }

    @Test
    fun `strana lakta ide samo uz lakat, trajanje iz sesije se predlaže`() {
        val setup = setup(suggested = 48, pain = listOf(elbowOuter, shoulder))
        val draft =
            PostWorkoutDraft(
                rpe = 8,
                painOn = true,
                side = Side.DESNI,
                pain =
                    mapOf(
                        PainKey(BodyRegion.ELBOW, PainLocation.SPOLJA) to 3,
                        PainKey(BodyRegion.SHOULDER, PainLocation.OPSTE) to 2,
                    ),
            )

        val answers = draft.toAnswers(setup)

        assertEquals(48, answers.durationMin)
        assertEquals(
            listOf(
                PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 3, Side.DESNI),
                PostPain(BodyRegion.SHOULDER, PainLocation.OPSTE, 2, Side.OBE),
            ),
            answers.pain,
        )
        assertEquals(48, draft.shownDuration(setup))
        assertEquals(45, PostWorkoutDraft().shownDuration(setup(suggested = null)))
        assertEquals(60, PostWorkoutDraft(duration = 60).shownDuration(setup))
    }

    @Test
    fun `sacuvani odgovori popunjavaju formu`() {
        val setup = setup(pain = listOf(elbowOuter, shoulder))
        val saved =
            PostWorkoutAnswers(
                sessionRpe = 9,
                durationMin = 50,
                rir = mapOf(7L to 1),
                emomTechniqueOk = false,
                pain =
                    listOf(
                        PostPain(BodyRegion.SHOULDER, PainLocation.OPSTE, 2),
                        PostPain(BodyRegion.ELBOW, PainLocation.SPOLJA, 1, Side.LEVI),
                    ),
                skipReason = SkipReason.PAIN,
            )

        val draft = saved.toDraft(setup)

        assertEquals(9, draft.rpe)
        assertEquals(50, draft.duration)
        assertEquals(mapOf(7L to 1), draft.rir)
        assertEquals(false, draft.emomOk)
        assertTrue(draft.painOn)
        assertEquals(Side.LEVI, draft.side)
        assertEquals(SkipReason.PAIN, draft.skipReason)
    }
}
