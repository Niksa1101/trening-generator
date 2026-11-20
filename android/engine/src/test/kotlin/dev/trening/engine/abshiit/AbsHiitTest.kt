package dev.trening.engine.abshiit

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.blockKind
import dev.trening.engine.model.intOrNull
import dev.trening.engine.templates.Templates
import dev.trening.engine.templates.absPlaceholder
import dev.trening.engine.templates.hiitPlaceholder
import dev.trening.engine.templates.isPlaceholder
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AbsHiitTest {
    private val firstWeek = AbsHiitContext(weekOrdinal = 0, cycleOrdinal = 1)

    @Test
    fun `nivoi napreduju na svake dve nedelje i resetuju se`() {
        fun progression(kind: BlockKind): List<Int> = (0..6).map { absHiitLevel(kind, it, cycleOrdinal = 1) }

        assertEquals(listOf(1, 1, 2, 2, 3, 3, 4), progression(BlockKind.ABS))
        assertEquals(listOf(1, 1, 2, 2, 3, 3, 3), progression(BlockKind.HIIT))
        assertEquals(2, absHiitLevel(BlockKind.ABS, weekOrdinal = 0, cycleOrdinal = 2))
        assertEquals(6, absHiitLevel(BlockKind.ABS, weekOrdinal = 20, cycleOrdinal = 5))
        assertEquals(3, absHiitLevel(BlockKind.HIIT, weekOrdinal = 2, cycleOrdinal = 3))
        assertThrows(EngineException::class.java) {
            absHiitLevel(BlockKind.RAVNE, weekOrdinal = 0, cycleOrdinal = 1)
        }
    }

    @Test
    fun `biblioteka ima propisane krugove i intervale`() {
        assertEquals((1..6).toList(), ABS_LEVELS.map { it.level })
        assertTrue(ABS_LEVELS.all { it.items.size in 4..6 && it.rounds in 2..3 })
        assertTrue(ABS_LEVELS.zipWithNext().all { (a, b) -> a.items.size <= b.items.size && a.rounds <= b.rounds })
        val movements = ABS_LEVELS.flatMap { it.items }
        assertTrue(movements.all { getExercise(it.exercise).family == ExerciseFamily.ABS })
        assertTrue(movements.filter { getExercise(it.exercise).hang }.all { it.noHang != null })
        assertEquals(listOf(30 to 30, 40 to 20, 45 to 15), HIIT_LEVELS.map { it.workSec to it.restSec })
        assertTrue(HIIT_LEVELS.all { it.rounds in 6..10 })
    }

    @Test
    fun `abs ima fiksnu dozu a hiit trajanje rada`() {
        val abs = expandAbsHiit(absPlaceholder(3), emptyMap(), firstWeek.copy(weekOrdinal = 2))
        assertEquals(BlockKind.ABS, abs.kind)
        assertEquals("ABS 2", abs.label)
        assertEquals(2, abs.sets)
        assertEquals(RestKind.FIKSNA, abs.restKind)
        assertEquals(60, abs.restSec)
        assertEquals(listOf(15, 12, null, 12, 20), abs.items.map { it.reps })
        assertEquals(listOf(null, null, 40, null, null), abs.items.map { it.durationSec })
        assertTrue(abs.items.all { it.baseCode == null })
        assertEquals(3, abs.meta.intOrNull("sourceLevel"))
        val hiit = expandAbsHiit(hiitPlaceholder(1), emptyMap(), firstWeek.copy(weekOrdinal = 4))
        assertEquals("HIIT 3", hiit.label)
        assertEquals(10, hiit.sets)
        assertEquals(15, hiit.restSec)
        assertTrue(hiit.items.all { it.durationSec == 45 })
        assertTrue(hiit.items.any { it.exerciseCode == ExerciseCode.BURPI })
    }

    @Test
    fun `popunjen blok koristi podrazumevani tok i modifikatore`() {
        val spec = BlockSpec.Abs(level = 2, rounds = 2, items = listOf(ItemSpec(ExerciseCode.CRUNCH, fixedReps = 10)))
        assertSame(spec, fillAbsHiit(spec, firstWeek))
        assertNull(expandAbsHiit(spec, emptyMap(), firstWeek).text)
        val modified =
            expandAbsHiit(
                absPlaceholder(3),
                emptyMap(),
                firstWeek,
                ExpandContext(modifiers = PartialModifiers(sets = { rounds, _ -> rounds - 1 })),
            )
        assertEquals(1, modified.sets)
    }

    @Test
    fun `vis se zamenjuje pre L3 a burpi pre L2`() {
        val absContext = firstWeek.copy(weekOrdinal = 10)
        val abs = absPlaceholder(6)
        val unrestricted = expandAbsHiit(abs, emptyMap(), absContext)
        assertTrue(unrestricted.items.any { it.exerciseCode == ExerciseCode.TOES_TO_BAR })
        for (phase in listOf(ElbowPhase.L0, ElbowPhase.L1, ElbowPhase.L2)) {
            val adjusted = expandAbsHiit(abs, emptyMap(), absContext.copy(elbowPhase = phase))
            assertFalse(adjusted.items.any { getExercise(it.exerciseCode).hang })
            val substitutions = adjusted.items.filter { it.substitutedFrom != null }
            assertEquals(
                listOf(
                    ExerciseCode.TOES_TO_BAR to ExerciseCode.BOCNI_PLANK,
                    ExerciseCode.PODIZANJE_NOGU_VIS to ExerciseCode.PODIZANJE_NOGU_LEZECI,
                ),
                substitutions.map { it.substitutedFrom to it.exerciseCode },
            )
            assertEquals(30, substitutions.first().durationSec)
            assertEquals("umesto: Toes-to-bar (lakat)", substitutions.first().note)
        }
        assertEquals(unrestricted, expandAbsHiit(abs, emptyMap(), absContext.copy(elbowPhase = ElbowPhase.L3)))
        for (phase in listOf(ElbowPhase.L0, ElbowPhase.L1, ElbowPhase.L2)) {
            val hiitContext = firstWeek.copy(weekOrdinal = 4, elbowPhase = phase)
            val adjusted = expandAbsHiit(hiitPlaceholder(3), emptyMap(), hiitContext)
            if (phase == ElbowPhase.L2) {
                assertTrue(adjusted.items.any { it.exerciseCode == ExerciseCode.BURPI })
            } else {
                assertFalse(adjusted.items.any { it.exerciseCode == ExerciseCode.BURPI })
                val replacement = adjusted.items.single { it.substitutedFrom == ExerciseCode.BURPI }
                assertEquals(ExerciseCode.POLU_BURPI_BEZ_SKLEKA, replacement.exerciseCode)
            }
        }
    }

    @Test
    fun `Letnji i Beast zadrzavaju raspored placeholdera`() {
        for (week in Templates.getTemplate(TemplateId.LETNJI)) {
            for (day in week.days) {
                val actual = day.blocks.filter(::isPlaceholder).map { it.blockKind }
                val expected =
                    when {
                        day.role == DayRole.NOGE -> listOf(BlockKind.HIIT)
                        day.day == 4 -> emptyList()
                        else -> listOf(BlockKind.ABS)
                    }
                assertEquals(expected, actual)
            }
        }
        for (week in Templates.getTemplate(TemplateId.BEAST)) {
            for (day in week.days) {
                val actual = day.blocks.filter(::isPlaceholder).map { it.blockKind }
                val expected =
                    if (day.role == DayRole.UPPER && day.priority <= 2) listOf(BlockKind.ABS) else emptyList()
                assertEquals(expected, actual)
            }
        }
    }

    @Test
    fun `Zimski ima ABS HIIT samo posle nogu sa propisanim krugovima`() {
        for (week in Templates.getTemplate(TemplateId.ZIMSKI)) {
            for (day in week.days) {
                val placeholders = day.blocks.filter(::isPlaceholder)
                if (day.role == DayRole.UPPER) {
                    assertTrue(placeholders.isEmpty())
                } else {
                    val combo = expandAbsHiit(placeholders.single(), emptyMap(), firstWeek)
                    assertEquals("ABS-HIIT 1", combo.label)
                    assertEquals(
                        listOf(ExerciseFamily.HIIT, ExerciseFamily.ABS).let { it + it + it },
                        combo.items.map { getExercise(it.exerciseCode).family },
                    )
                    if (week.index in setOf(4, 5, 7)) {
                        assertEquals(2, combo.meta.intOrNull("circuits"))
                        assertTrue(combo.text.orEmpty().contains("2 kruga, između krugova 120–180s"))
                    } else {
                        assertNull(combo.meta.intOrNull("circuits"))
                    }
                }
            }
        }
    }

    @Test
    fun `deload ima lagan ABS na dan 2 i pola HIIT na dan 9`() {
        for (template in TemplateId.entries) {
            val late = AbsHiitContext(weekOrdinal = 9, cycleOrdinal = 3)
            val (week1, week2) = Templates.getDeload(template)
            val day1 = week1.days.single { day -> day.blocks.any(::isPlaceholder) }
            val day2 = week2.days.single { day -> day.blocks.any(::isPlaceholder) }
            assertEquals(2, day1.day)
            assertEquals(2, day2.day)
            val abs = expandAbsHiit(day1.blocks.single(::isPlaceholder), emptyMap(), late)
            val hiit = expandAbsHiit(day2.blocks.single(::isPlaceholder), emptyMap(), late)
            assertEquals("ABS 1", abs.label)
            assertEquals("HIIT 1 (pola)", hiit.label)
            assertEquals(3, hiit.sets)
        }
    }
}
