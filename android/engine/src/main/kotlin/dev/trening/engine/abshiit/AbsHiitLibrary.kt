package dev.trening.engine.abshiit

import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseCode.BOCNI_PLANK
import dev.trening.engine.model.ExerciseCode.BURPI
import dev.trening.engine.model.ExerciseCode.CRUNCH
import dev.trening.engine.model.ExerciseCode.DEAD_BUG
import dev.trening.engine.model.ExerciseCode.HIGH_KNEES
import dev.trening.engine.model.ExerciseCode.HOLLOW_HOLD
import dev.trening.engine.model.ExerciseCode.JUMPING_JACKS
import dev.trening.engine.model.ExerciseCode.MOUNTAIN_CLIMBERS
import dev.trening.engine.model.ExerciseCode.PLANK_PODLAKTICE
import dev.trening.engine.model.ExerciseCode.PODIZANJE_NOGU_LEZECI
import dev.trening.engine.model.ExerciseCode.PODIZANJE_NOGU_VIS
import dev.trening.engine.model.ExerciseCode.REVERSE_CRUNCH
import dev.trening.engine.model.ExerciseCode.RUSSIAN_TWIST
import dev.trening.engine.model.ExerciseCode.SKATER
import dev.trening.engine.model.ExerciseCode.TOES_TO_BAR
import kotlinx.serialization.Serializable

internal const val ABS_MAX_LEVEL = 6
internal const val HIIT_MAX_LEVEL = 3

@Serializable
internal data class AbsDose(
    val reps: Int? = null,
    val sec: Int? = null,
)

@Serializable
internal data class AbsMovement(
    val exercise: ExerciseCode,
    val dose: AbsDose,
    val noHang: AbsMovement? = null,
    val note: String? = null,
)

@Serializable
internal data class AbsLevel(
    val level: Int,
    val rounds: Int,
    val roundRestSec: Int,
    val items: List<AbsMovement>,
)

@Serializable
internal data class HiitLevel(
    val level: Int,
    val workSec: Int,
    val restSec: Int,
    val rounds: Int,
    val exercises: List<ExerciseCode>,
)

private fun reps(
    exercise: ExerciseCode,
    count: Int,
    note: String? = null,
    noHang: AbsMovement? = null,
): AbsMovement = AbsMovement(exercise, AbsDose(reps = count), noHang, note)

private fun seconds(
    exercise: ExerciseCode,
    count: Int,
): AbsMovement = AbsMovement(exercise, AbsDose(sec = count))

/** Fiksne doze, redom po nivou. */
internal val ABS_LEVELS =
    listOf(
        AbsLevel(
            1,
            2,
            60,
            listOf(
                reps(CRUNCH, 12),
                reps(REVERSE_CRUNCH, 10),
                seconds(PLANK_PODLAKTICE, 30),
                reps(DEAD_BUG, 10, note = "po strani"),
            ),
        ),
        AbsLevel(
            2,
            2,
            60,
            listOf(
                reps(CRUNCH, 15),
                reps(REVERSE_CRUNCH, 12),
                seconds(PLANK_PODLAKTICE, 40),
                reps(DEAD_BUG, 12, note = "po strani"),
                reps(RUSSIAN_TWIST, 20, note = "ukupno"),
            ),
        ),
        AbsLevel(
            3,
            2,
            60,
            listOf(
                reps(CRUNCH, 20),
                reps(REVERSE_CRUNCH, 15),
                seconds(PLANK_PODLAKTICE, 45),
                seconds(HOLLOW_HOLD, 20),
                reps(RUSSIAN_TWIST, 24, note = "ukupno"),
            ),
        ),
        AbsLevel(
            4,
            3,
            60,
            listOf(
                reps(CRUNCH, 20),
                reps(REVERSE_CRUNCH, 15),
                seconds(PLANK_PODLAKTICE, 45),
                seconds(HOLLOW_HOLD, 25),
                reps(PODIZANJE_NOGU_VIS, 8, noHang = reps(PODIZANJE_NOGU_LEZECI, 12)),
            ),
        ),
        AbsLevel(
            5,
            3,
            60,
            listOf(
                reps(CRUNCH, 25),
                reps(REVERSE_CRUNCH, 20),
                seconds(PLANK_PODLAKTICE, 60),
                seconds(HOLLOW_HOLD, 30),
                reps(RUSSIAN_TWIST, 30, note = "ukupno"),
                reps(PODIZANJE_NOGU_VIS, 10, noHang = reps(PODIZANJE_NOGU_LEZECI, 15)),
            ),
        ),
        AbsLevel(
            6,
            3,
            60,
            listOf(
                reps(CRUNCH, 25),
                reps(REVERSE_CRUNCH, 20),
                seconds(PLANK_PODLAKTICE, 60),
                seconds(HOLLOW_HOLD, 40),
                reps(TOES_TO_BAR, 8, noHang = seconds(BOCNI_PLANK, 30)),
                reps(PODIZANJE_NOGU_VIS, 12, noHang = reps(PODIZANJE_NOGU_LEZECI, 15)),
            ),
        ),
    )

internal val HIIT_LEVELS =
    listOf(
        HiitLevel(1, 30, 30, 6, listOf(JUMPING_JACKS, HIGH_KNEES, MOUNTAIN_CLIMBERS)),
        HiitLevel(2, 40, 20, 8, listOf(JUMPING_JACKS, MOUNTAIN_CLIMBERS, SKATER, BURPI)),
        HiitLevel(3, 45, 15, 10, listOf(HIGH_KNEES, MOUNTAIN_CLIMBERS, SKATER, BURPI, JUMPING_JACKS)),
    )

/** D17: Zimski kombinuje HIIT sa ABS vežbama na istom intervalu. */
internal val COMBO_ABS =
    listOf(
        listOf(CRUNCH, REVERSE_CRUNCH),
        listOf(CRUNCH, DEAD_BUG, RUSSIAN_TWIST),
        listOf(REVERSE_CRUNCH, HOLLOW_HOLD, RUSSIAN_TWIST),
    )
