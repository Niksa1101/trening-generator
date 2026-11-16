package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.RestExtra
import dev.trening.engine.model.TalasRest
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.VolumePeak
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Beast ("Izmedju leta i zime"), nedelje 2-8 (Sistem 7.2; PRD F3.4, F8.2). Port `templates/beast.ts`.
// Beast nema N test: neutralni i siroki neutralni zgib se racunaju od Z (Sistem 3),
// osim gde Sistem 7.2/11 kaze Zs. Burpi bez BUR testa: fiksno 5 (bases, PRD F2.5).
// `day` = dan u nedelji (D8 -> 1, D12 -> 5); prioriteti upper dana po PRD F3.4.

private val WAVE_PCTS: List<Pct> = listOf(0.2, 0.3, 0.4, 0.5, 0.6)
private const val EMOM_SEC = 60

private const val FIRST_WEEK = 2
private const val MAX_ABS_LEVEL = 6

/**
 * ABS posle upper slota 1 i 2 (PRD F8.2). Nivo iz podataka ("Video ABS n" ~ nedelja - 1,
 * najvise 6), kao Letnji; konacan nivo bira biblioteka (F8.3).
 */
private fun abs(week: Int): BlockSpec =
    absPlaceholder(
        minOf(MAX_ABS_LEVEL, week - 1),
        PlaceholderMeta(template = TemplateId.BEAST.code, templateWeek = week),
    )

/** Skok iskorak "ukupno" (obe noge zajedno), ne po nozi (Sistem 7.2). */
private fun ukupno(pct: Pct): ItemSpec =
    ItemSpec(exercise = ExerciseCode.SKOK_ISKORAK, pct = pct, perLeg = false, note = "ukupno")

private fun item(
    exercise: ExerciseCode,
    pct: Pct,
    base: TestCode? = null,
): ItemSpec = at(exercise, pct, base)

private fun bare(
    exercise: ExerciseCode,
    base: TestCode? = null,
): ItemSpec = ItemSpec(exercise = exercise, base = base)

private fun timed(
    exercise: ExerciseCode,
    durationSec: Int,
): ItemSpec = ItemSpec(exercise = exercise, durationSec = durationSec)

// ---------------------------------------------------------------------------
// Nedelje 2-3 (5 dana: D8, D9, D10, D12, D13; D11 i D14 odmor)
// ---------------------------------------------------------------------------

private fun weeks2to3(w: Int): List<TemplateDay> {
    val wk = FIRST_WEEK + w
    val d8 =
        listOf(
            BlockSpec.Lestvica(
                target = ToFailure(toFailure = true),
                items = listOf(bare(ExerciseCode.APSOLUTNI_ZGIB)),
                rest = upTo(150),
            ),
            BlockSpec.Lestvica(
                target = VolumePeak(volumeX = listOf(3.5, 4.0)[w]),
                items = listOf(bare(ExerciseCode.ZGIB)),
                rest = upTo(90),
            ),
            BlockSpec.Lestvica(
                target = VolumePeak(volumeX = listOf(3.5, 4.0)[w]),
                step = 2,
                items = listOf(bare(ExerciseCode.PROPADANJE)),
                rest = upTo(90),
            ),
            BlockSpec.Ravne(5, item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.3), sec(90)),
            BlockSpec.Ravne(5, item(ExerciseCode.INCLINE_SKLEK, 0.3), sec(60)),
            abs(wk),
        )
    val d9 =
        listOf(
            BlockSpec.Kruzni(
                rounds = listOf(4, 5)[w],
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, 0.35),
                        item(ExerciseCode.GLUTE_LEVER, 0.3),
                        item(ExerciseCode.CUCANJ, 0.4),
                        item(ExerciseCode.ZAKORAK, 0.3),
                        timed(ExerciseCode.WALL_SIT, 45),
                    ),
                rest = MIN_REST,
            ),
        )
    val d10 =
        listOf(
            BlockSpec.Ravne(3, item(ExerciseCode.ZGIB, listOf(0.7, 0.75)[w]), sec(300)),
            BlockSpec.Ravne(4, item(ExerciseCode.SKLEK, listOf(0.7, 0.75)[w]), sec(300)),
            BlockSpec.Ravne(4, item(ExerciseCode.NEUTRALNI_ZGIB, listOf(0.6, 0.65)[w], TestCode.Z), sec(300)),
            BlockSpec.Ravne(4, item(ExerciseCode.INCLINE_SKLEK, listOf(0.75, 0.8)[w]), sec(300)),
            abs(wk),
        )
    val d12 =
        listOf(
            BlockSpec.Ravne(
                sets = listOf(3, 4)[w],
                item = ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, max = true),
                rest = sec(240),
            ),
            BlockSpec.Ravne(8, item(ExerciseCode.SKLEK, 0.4), sec(90)),
            BlockSpec.Superset(
                sets = listOf(8, 10)[w],
                items = listOf(item(ExerciseCode.ZGIB, 0.3), item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.3)),
                rest = sec(180),
            ),
            BlockSpec.Superset(
                sets = 6,
                items =
                    listOf(
                        item(ExerciseCode.INCLINE_SKLEK, listOf(0.3, 0.4)[w]),
                        item(ExerciseCode.BENCH_DIPS, listOf(0.3, 0.4)[w]),
                    ),
                rest = sec(listOf(180, 240)[w]),
            ),
        )
    val d13 =
        listOf(
            BlockSpec.Superset(
                sets = listOf(8, 10)[w],
                items = listOf(ukupno(0.5), item(ExerciseCode.SKOK_CUCANJ, 0.5)),
                rest = sec(60, 90),
            ),
            BlockSpec.Superset(
                sets = listOf(5, 6)[w],
                items = listOf(item(ExerciseCode.HAMSTRING_LEVER, 0.4), item(ExerciseCode.ZAKORAK, 0.4)),
                rest = sec(60),
            ),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "AZ lestvica + lestvice", d8),
        templateDay(DayRole.NOGE, 1, 2, "Noge: kružni", d9),
        templateDay(DayRole.UPPER, 2, 3, "Teški dan 70–75%", d10),
        templateDay(DayRole.UPPER, 3, 5, "AZ MAX + volumen", d12),
        templateDay(DayRole.NOGE, 2, 6, "Noge: plyo", d13),
    )
}

// ---------------------------------------------------------------------------
// Nedelje 4-6 (6 dana)
// ---------------------------------------------------------------------------

private fun weeks4to6(w: Int): List<TemplateDay> {
    val wk = 4 + w
    val d1 =
        listOf(
            BlockSpec.Talas(
                groups = listOf(listOf(5, 4, 3, 2, 1), listOf(4, 4, 3, 2, 2), listOf(3, 3, 3, 3, 3))[w],
                pcts = WAVE_PCTS,
                items =
                    listOf(
                        ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, fixedReps = 1),
                        bare(ExerciseCode.PROPADANJE_NA_SIPCI),
                    ),
                rest = TalasRest(perRepSec = 5),
            ),
            BlockSpec.Superset(
                sets = 5,
                items =
                    listOf(
                        item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, 0.5, TestCode.Z),
                        item(ExerciseCode.SKLEK, 0.5),
                    ),
                rest = sec(180),
            ),
            BlockSpec.Superset(
                sets = listOf(5, 7, 8)[w],
                items =
                    listOf(
                        item(ExerciseCode.NEUTRALNI_ZGIB, 0.35, TestCode.Z),
                        item(ExerciseCode.BENCH_DIPS, 0.35),
                    ),
                rest = sec(120),
            ),
            abs(wk),
        )
    val d2 =
        listOf(
            BlockSpec.Kruzni(
                rounds = listOf(5, 5, 6)[w],
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, 0.45),
                        item(ExerciseCode.GLUTE_LEVER, 0.35),
                        item(ExerciseCode.SKOK_CUCANJ, 0.4),
                        item(ExerciseCode.ZAKORAK, 0.35),
                        timed(ExerciseCode.WALL_SIT, 60),
                    ),
                rest = MIN_REST,
            ),
        )
    val d3 =
        listOf(
            BlockSpec.Ravne(4, item(ExerciseCode.ZGIB, listOf(0.75, 0.7, 0.75)[w]), sec(300)),
            BlockSpec.Ravne(listOf(4, 4, 5)[w], item(ExerciseCode.PROPADANJE, 0.7, TestCode.Ps), sec(300)),
            BlockSpec.Ravne(
                listOf(5, 5, 6)[w],
                item(ExerciseCode.NEUTRALNI_ZGIB, listOf(0.65, 0.6, 0.65)[w], TestCode.Z),
                sec(300),
            ),
            BlockSpec.Ravne(5, item(ExerciseCode.SKLEK, 0.7), sec(300)),
            abs(wk),
        )
    val rounds = listOf(8, 9, 10)[w]

    fun emom(items: List<ItemSpec>): BlockSpec = BlockSpec.Emom(intervalSec = EMOM_SEC, rounds = rounds, items = items)

    val d4 =
        listOf(
            emom(listOf(item(ExerciseCode.ZGIB, 0.25), item(ExerciseCode.BURPI_SA_SKLEKOM, 0.2))),
            emom(listOf(item(ExerciseCode.PROPADANJE, 0.25), item(ExerciseCode.BURPI, 0.25))),
            emom(listOf(item(ExerciseCode.NEUTRALNI_ZGIB, 0.25, TestCode.Z), item(ExerciseCode.BURPI_SA_SKLEKOM, 0.2))),
            emom(listOf(item(ExerciseCode.INCLINE_SKLEK, 0.25), item(ExerciseCode.POLU_BURPI, 0.25))),
        )
    val d5 =
        listOf(
            BlockSpec.Kompleks(
                sets = listOf(8, 9, 10)[w],
                items = listOf(ukupno(0.35), item(ExerciseCode.SKOK_CUCANJ, 0.45), item(ExerciseCode.CUCANJ, 0.3)),
                rest = sec(60, 120),
            ),
            BlockSpec.Kompleks(
                sets = listOf(5, 6, 7)[w],
                items =
                    listOf(
                        item(ExerciseCode.HAMSTRING_LEVER, 0.35),
                        item(ExerciseCode.ZAKORAK, 0.4),
                        item(ExerciseCode.GLUTE_BRIDGE, 0.45),
                    ),
                rest = sec(60),
            ),
        )
    val d6 =
        listOf(
            BlockSpec.Superset(
                sets = listOf(6, 6, 7)[w],
                items = listOf(item(ExerciseCode.APSOLUTNI_ZGIB, 0.4), item(ExerciseCode.PROPADANJE, 0.4)),
                rest = sec(150, 180),
            ),
            // N 14 = 30% Zs (Sistem 11, D27); siroki N od Z.
            BlockSpec.Kompleks(
                sets = listOf(6, 7, 7)[w],
                items =
                    listOf(
                        item(ExerciseCode.NEUTRALNI_ZGIB, 0.3, TestCode.Zs),
                        item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, 0.3, TestCode.Z),
                        item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.3),
                    ),
                rest = sec(120, 180),
            ),
            BlockSpec.Kompleks(
                sets = 6,
                items =
                    listOf(
                        item(ExerciseCode.SKLEK, 0.3),
                        item(ExerciseCode.INCLINE_SKLEK, 0.25),
                        item(ExerciseCode.BENCH_DIPS, 0.35),
                    ),
                rest = sec(120, 180),
            ),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "Talas AZ + propadanje na šipci", d1),
        templateDay(DayRole.NOGE, 1, 2, "Noge: kružni", d2),
        templateDay(DayRole.UPPER, 2, 3, "Teški dan 70–75%", d3),
        templateDay(DayRole.UPPER, 3, 4, "EMOM + burpi", d4),
        templateDay(DayRole.NOGE, 2, 5, "Noge: plyo kompleksi", d5),
        templateDay(DayRole.UPPER, 4, 6, "Kompleksi 3 vežbe", d6),
    )
}

// ---------------------------------------------------------------------------
// Nedelje 7-8 (6 dana)
// ---------------------------------------------------------------------------

private fun weeks7to8(w: Int): List<TemplateDay> {
    val wk = 7 + w
    val d1 =
        listOf(
            BlockSpec.Talas(
                groups = listOf(listOf(5, 4, 3, 2, 1), listOf(3, 3, 3, 3, 3))[w],
                pcts = WAVE_PCTS,
                items =
                    listOf(
                        ItemSpec(exercise = ExerciseCode.APSOLUTNI_ZGIB, fixedReps = 1),
                        bare(ExerciseCode.PROPADANJE_NA_SIPCI),
                        bare(ExerciseCode.ZGIB),
                    ),
                // Do 90/120/180/210/240s: 5s po pon. propadanja + 30/30/60/60/60s za zgib.
                rest = TalasRest(perRepSec = 5, extraSec = RestExtra.PerGroup(listOf(30, 30, 60, 60, 60))),
            ),
            // Sklek 2, 4, 6... do 40% S; siroki N = pola (17/34 -> 18/36).
            BlockSpec.Lestvica(
                target = PctPeak(pct = 0.4, base = TestCode.S, plus = w),
                step = 2,
                items =
                    listOf(
                        ItemSpec(
                            exercise = ExerciseCode.SIROKI_NEUTRALNI_ZGIB,
                            base = TestCode.Z,
                            schemeFactor = 0.5,
                        ),
                        bare(ExerciseCode.SKLEK),
                    ),
                rest = upTo(90),
            ),
            abs(wk),
        )
    val d2 =
        listOf(
            BlockSpec.Kruzni(
                rounds = listOf(5, 6)[w],
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, 0.45),
                        item(ExerciseCode.SKOK_CUCANJ, 0.35),
                        item(ExerciseCode.HAMSTRING_LEVER, 0.4),
                        item(ExerciseCode.ZAKORAK, 0.4),
                        item(ExerciseCode.GLUTE_LEVER, 0.4),
                        timed(ExerciseCode.WALL_SIT, 90),
                    ),
                rest = MIN_REST,
            ),
        )
    val d3 =
        listOf(
            BlockSpec.Superset(
                sets = listOf(4, 5)[w],
                items = listOf(item(ExerciseCode.ZGIB, 0.75), item(ExerciseCode.PROPADANJE, 0.7, TestCode.Ps)),
                rest = sec(300),
            ),
            BlockSpec.Superset(
                sets = listOf(5, 6)[w],
                items = listOf(item(ExerciseCode.NEUTRALNI_ZGIB, 0.65, TestCode.Z), item(ExerciseCode.SKLEK, 0.7)),
                rest = sec(300),
            ),
            abs(wk),
        )
    // Lestvice sa burpijem: isti broj burpija; ned. 8 vrhovi +1 (Sistem 11, D53).
    val d4 =
        listOf(
            BlockSpec.Lestvica(
                target = PctPeak(pct = 0.35, base = TestCode.Z, plus = w),
                items = listOf(bare(ExerciseCode.ZGIB), bare(ExerciseCode.BURPI_SA_SKLEKOM)),
                rest = MIN_REST,
            ),
            BlockSpec.Lestvica(
                target = PctPeak(pct = 0.35, base = TestCode.P, plus = w),
                items = listOf(bare(ExerciseCode.PROPADANJE), bare(ExerciseCode.BURPI)),
                rest = MIN_REST,
            ),
            BlockSpec.PiramidaSilazna(
                peak = PctPeak(pct = 0.35, base = TestCode.Z, plus = w),
                items = listOf(bare(ExerciseCode.NEUTRALNI_ZGIB, TestCode.Z), bare(ExerciseCode.BURPI_SA_SKLEKOM)),
                rest = MIN_REST,
            ),
            BlockSpec.PiramidaSilazna(
                peak = PctPeak(pct = 0.25, base = TestCode.S, plus = w),
                items = listOf(bare(ExerciseCode.INCLINE_SKLEK), bare(ExerciseCode.POLU_BURPI)),
                rest = MIN_REST,
            ),
        )
    val d5 =
        listOf(
            BlockSpec.Kompleks(
                sets = listOf(8, 10)[w],
                items =
                    listOf(
                        ukupno(0.4),
                        item(ExerciseCode.SKOK_CUCANJ, 0.5),
                        item(ExerciseCode.CUCANJ, 0.35),
                        timed(ExerciseCode.WALL_SIT, 45),
                    ),
                rest = sec(60, 120),
            ),
            BlockSpec.Kompleks(
                sets = listOf(6, 7)[w],
                items =
                    listOf(
                        item(ExerciseCode.HAMSTRING_LEVER, 0.4),
                        item(ExerciseCode.ZAKORAK, 0.5),
                        item(ExerciseCode.GLUTE_LEVER, 0.35),
                        item(ExerciseCode.GLUTE_BRIDGE, 0.4),
                    ),
                rest = sec(60),
            ),
        )
    val d6 =
        listOf(
            // P 34 = 45% Ps, Z 14 = 30% Zs (Sistem 11, D48).
            BlockSpec.Kompleks(
                sets = 6,
                items =
                    listOf(
                        item(ExerciseCode.APSOLUTNI_ZGIB, 0.4),
                        item(ExerciseCode.PROPADANJE, 0.45, TestCode.Ps),
                        item(ExerciseCode.ZGIB, 0.3, TestCode.Zs),
                    ),
                rest = sec(180, 240),
                meta = JsonObject(mapOf("restNote" to JsonPrimitive("180–240+s"))),
            ),
            BlockSpec.Kompleks(
                sets = 6,
                items =
                    listOf(
                        item(ExerciseCode.NEUTRALNI_ZGIB, 0.35, TestCode.Zs),
                        item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, 0.35, TestCode.Z),
                        item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.35),
                    ),
                rest = sec(150, 180),
            ),
            BlockSpec.Kompleks(
                sets = 6,
                items =
                    listOf(
                        item(ExerciseCode.SKLEK, 0.35),
                        item(ExerciseCode.INCLINE_SKLEK, 0.3),
                        item(ExerciseCode.BENCH_DIPS, 0.4),
                    ),
                rest = sec(150, 180),
            ),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "Talas AZ + propadanje + zgib, lestvica", d1),
        templateDay(DayRole.NOGE, 1, 2, "Noge: kružni", d2),
        templateDay(DayRole.UPPER, 2, 3, "Teški superseti", d3),
        templateDay(DayRole.UPPER, 3, 4, "Lestvice sa burpijem", d4),
        templateDay(DayRole.NOGE, 2, 5, "Noge: kompleksi", d5),
        templateDay(DayRole.UPPER, 4, 6, "Kompleksi 3 vežbe", d6),
    )
}

private fun week(
    index: Int,
    phase: String,
    days: List<TemplateDay>,
): TemplateWeek = TemplateWeek(index = index, phase = phase, rounding = "ceil", days = days)

/**
 * Sablon `beast_v1` (7 razvojnih nedelja, ciklus nedelje 2-8; test nedelja je 1). Podaci se prave jednom (`lazy`),
 * `weeks` ne gradi sablon iznova pri svakom pozivu.
 */
object BeastTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.BEAST
    override val version: String = "beast_v1"
    override val goal: Goal = Goal.IZDRZLJIVOST
    override val trainingWeeks: Int = 7

    /** `index` = nedelja ciklusa po Sistemu (2-8). */
    override val weeks: List<TemplateWeek> by lazy {
        listOf(
            week(2, "lestvice", weeks2to3(0)),
            week(3, "lestvice", weeks2to3(1)),
            week(4, "talas", weeks4to6(0)),
            week(5, "talas", weeks4to6(1)),
            week(6, "talas", weeks4to6(2)),
            week(7, "vrh", weeks7to8(0)),
            week(8, "vrh", weeks7to8(1)),
        )
    }

    /** Beast bez apsolutnog zgiba (PRD F2.5: AZ < 5, prazno ili lakat rezim). */
    val weeksWithoutAZ: List<TemplateWeek> by lazy { withoutAZ(weeks) }
}
