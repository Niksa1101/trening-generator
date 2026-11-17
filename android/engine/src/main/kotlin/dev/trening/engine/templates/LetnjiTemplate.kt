package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode

/**
 * Sablon `letnji_v1` ("Summer Shred"), nedelje 2-7 (Sistem 7.1; podaci D8-D48). Port `templates/letnji.ts`.
 * Brojevi dolaze iz procenata i baza (ceil, PRD D4), nikad iz fiksnih ponavljanja iz podataka; poznati
 * +-1 izuzeci su u Sistemu 11 i D19-engine. `weeks` se gradi jednom (`val`), ne pri svakom pozivu.
 */
object LetnjiTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.LETNJI
    override val version: String = "letnji_v1"
    override val goal: Goal = Goal.IZGLED
    override val trainingWeeks: Int = 6

    private const val TEMPLATE_CODE = "letnji"
    private const val AZ_EMOM_PCT = 0.35

    private val AZ = ExerciseCode.APSOLUTNI_ZGIB

    /** EMOM nedelja 2-3: svaka vezba pojedinacno na 30s, redom. */
    private val emomSingles: List<ExerciseCode> =
        listOf(
            ExerciseCode.ZGIB,
            ExerciseCode.PROPADANJE,
            ExerciseCode.CHIN_UP,
            ExerciseCode.SKLEK,
            ExerciseCode.NEUTRALNI_ZGIB,
            ExerciseCode.INCLINE_SKLEK,
            ExerciseCode.AUSTRALIJSKI_ZGIB,
            ExerciseCode.BENCH_DIPS,
        )

    // -----------------------------------------------------------------------
    // Pomocne
    // -----------------------------------------------------------------------

    private fun straight(
        sets: Int,
        item: ItemSpec,
        rest: RestSpec,
    ): BlockSpec = BlockSpec.Ravne(sets = sets, item = item, rest = rest)

    /** Dve vezbe = superset, tri i vise = kompleks. */
    private fun pair(
        sets: Int,
        items: List<ItemSpec>,
        rest: RestSpec,
    ): BlockSpec =
        if (items.size > 2) {
            BlockSpec.Kompleks(sets = sets, items = items, rest = rest)
        } else {
            BlockSpec.Superset(sets = sets, items = items, rest = rest)
        }

    private fun emom(
        intervalSec: Int,
        rounds: Int,
        items: List<ItemSpec>,
    ): BlockSpec = BlockSpec.Emom(intervalSec = intervalSec, rounds = rounds, items = items)

    /** ABS posle upper dana: "Video ABS n" = nedelja - 1 (ABS 1...6). */
    private fun abs(week: Int): BlockSpec =
        absPlaceholder(week - 1, PlaceholderMeta(template = TEMPLATE_CODE, templateWeek = week))

    /** HIIT posle dana nogu: 1, 1, 2, 2, 3, 3 (= ceil((nedelja - 1) / 2)). */
    private fun hiit(week: Int): BlockSpec =
        hiitPlaceholder(week / 2, PlaceholderMeta(template = TEMPLATE_CODE, templateWeek = week))

    /** Stavke samo sa imenom vezbe (doza dolazi iz vrha piramide). */
    private fun plain(vararg exercises: ExerciseCode): List<ItemSpec> = exercises.map { ItemSpec(exercise = it) }

    private fun hold(
        exercise: ExerciseCode,
        durationSec: Int,
    ): ItemSpec = ItemSpec(exercise = exercise, durationSec = durationSec)

    // -----------------------------------------------------------------------
    // D1: tezak dan (AZ + P + Z), od ned. 4 i puna piramida chin-up + sklek
    // -----------------------------------------------------------------------

    /** AZ procenti po seriji (Sistem 4A): 70/60/50/50 -> 80/70/60/50 -> 90/80/70/60. */
    private fun azSets(
        pcts: List<Pct>,
        rest: RestSpec,
    ): BlockSpec =
        BlockSpec.TopBackoff(
            top = at(AZ, pcts.first()),
            backoff = pcts.drop(1),
            rest = rest,
            label = "Apsolutni zgib",
        )

    /** Puna piramida chin-up + sklek, vrh 40% N (+1 nedeljno od ned. 5, ned. 7 kao ned. 6). */
    private fun chinPushPyramid(plus: Int): BlockSpec =
        BlockSpec.PiramidaPuna(
            peak = PctPeak(pct = 0.4, base = TestCode.N, plus = plus.takeIf { it != 0 }),
            items = plain(ExerciseCode.CHIN_UP, ExerciseCode.SKLEK),
            rest = MIN_REST,
        )

    /** Kompleks AZ 1 + propadanje na sipci + zgib (ned. 6-7), 5 serija, 90-120s. */
    private fun azDipsPull(
        dipsPct: Pct,
        pullBase: TestCode,
    ): BlockSpec =
        BlockSpec.Kompleks(
            sets = 5,
            items =
                listOf(
                    ItemSpec(exercise = AZ, fixedReps = 1),
                    // Ned. 6: "~17% P" (D19-engine: 0.16 -> 10 kod P 60), ned. 7: 20% P.
                    at(ExerciseCode.PROPADANJE_NA_SIPCI, dipsPct),
                    // "Z 10%": D36 5 = 10% Z, D43 6 = 10% Zs (Sistem 11; D19-engine).
                    at(ExerciseCode.ZGIB, 0.1, pullBase),
                ),
            rest = sec(90, 120),
        )

    private fun heavyDay(week: Int): List<BlockSpec> =
        when (week) {
            2 ->
                listOf(
                    straight(2, ItemSpec(exercise = AZ, max = true), sec(150)),
                    straight(5, at(ExerciseCode.PROPADANJE, 0.6), sec(300)),
                    straight(5, at(ExerciseCode.ZGIB, 0.6), sec(300)),
                    abs(week),
                )
            3 ->
                listOf(
                    straight(3, ItemSpec(exercise = AZ, max = true), sec(150)),
                    straight(4, at(ExerciseCode.PROPADANJE, 0.7), sec(300)),
                    straight(4, at(ExerciseCode.ZGIB, 0.7), sec(300)),
                    abs(week),
                )
            4, 5 ->
                listOf(
                    azSets(listOf(0.7, 0.6, 0.5, 0.5), sec(120, 150)),
                    if (week == 4) {
                        straight(5, at(ExerciseCode.PROPADANJE, 0.7), sec(300))
                    } else {
                        straight(4, at(ExerciseCode.PROPADANJE, 0.8), sec(300))
                    },
                    if (week == 4) {
                        straight(5, at(ExerciseCode.ZGIB, 0.8), sec(300))
                    } else {
                        straight(4, at(ExerciseCode.ZGIB, 0.9), sec(360))
                    },
                    chinPushPyramid(week - 4),
                    abs(week),
                )
            6 ->
                listOf(
                    azSets(listOf(0.8, 0.7, 0.6, 0.5), sec(120, 150)),
                    BlockSpec.TopBackoff(
                        top = at(ExerciseCode.PROPADANJE, 0.9, TestCode.Ps),
                        backoff = listOf(0.8, 0.7, 0.65),
                        rest = sec(300),
                    ),
                    BlockSpec.TopBackoff(
                        top = at(ExerciseCode.ZGIB, 0.9, TestCode.Zs),
                        // "~70%": podaci 31 (ceil daje 32), Sistem 11.
                        backoff = listOf(0.8, 0.7, 0.65),
                        rest = sec(360),
                    ),
                    azDipsPull(0.16, TestCode.Z),
                    chinPushPyramid(2),
                    abs(week),
                )
            else ->
                listOf(
                    azSets(listOf(0.9, 0.8, 0.7, 0.6), sec(150, 180)),
                    BlockSpec.TopBackoff(
                        top = at(ExerciseCode.PROPADANJE, 1.05, TestCode.Ps),
                        backoff = listOf(0.7, 0.6, 0.55),
                        rest = sec(300),
                    ),
                    BlockSpec.TopBackoff(
                        top = at(ExerciseCode.ZGIB, 1.0, TestCode.Zs),
                        backoff = listOf(0.75, 0.65, 0.55),
                        rest = sec(360),
                    ),
                    azDipsPull(0.2, TestCode.Zs),
                    chinPushPyramid(2),
                    abs(week),
                )
        }

    // -----------------------------------------------------------------------
    // D2 i D5: noge + HIIT (sve iz B)
    // -----------------------------------------------------------------------

    private fun legsDayA(week: Int): List<BlockSpec> {
        val blocks =
            when (week) {
                2 ->
                    listOf(
                        straight(5, at(ExerciseCode.BUGARSKI_CUCANJ, 0.4), sec(60)),
                        straight(5, at(ExerciseCode.CUCANJ, 0.6), sec(60)),
                        straight(5, at(ExerciseCode.GLUTE_BRIDGE, 0.5), sec(45)),
                    )
                3 ->
                    listOf(
                        straight(6, at(ExerciseCode.BUGARSKI_CUCANJ, 0.4), sec(60)),
                        straight(5, at(ExerciseCode.CUCANJ, 0.7), sec(60)),
                        straight(6, at(ExerciseCode.GLUTE_BRIDGE, 0.5), sec(45)),
                    )
                4 ->
                    listOf(
                        pair(6, listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.3), at(ExerciseCode.ZAKORAK, 0.3)), sec(60)),
                        pair(6, listOf(at(ExerciseCode.SKOK_CUCANJ, 0.35), at(ExerciseCode.CUCANJ, 0.45)), sec(60)),
                        pair(
                            5,
                            listOf(at(ExerciseCode.HAMSTRING_LEVER, 0.3), at(ExerciseCode.GLUTE_BRIDGE, 0.4)),
                            sec(60),
                        ),
                    )
                5 ->
                    listOf(
                        pair(7, listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.35), at(ExerciseCode.ZAKORAK, 0.3)), sec(60)),
                        pair(6, listOf(at(ExerciseCode.SKOK_CUCANJ, 0.4), at(ExerciseCode.CUCANJ, 0.45)), sec(60)),
                        pair(
                            6,
                            listOf(at(ExerciseCode.HAMSTRING_LEVER, 0.3), at(ExerciseCode.GLUTE_BRIDGE, 0.4)),
                            sec(60),
                        ),
                    )
                6 ->
                    listOf(
                        pair(8, listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.3), at(ExerciseCode.ZAKORAK, 0.25)), sec(30)),
                        pair(
                            8,
                            listOf(
                                at(ExerciseCode.SKOK_CUCANJ, 0.3),
                                at(ExerciseCode.CUCANJ, 0.35),
                                hold(ExerciseCode.WALL_SIT, 30),
                            ),
                            sec(30),
                        ),
                        pair(
                            6,
                            listOf(at(ExerciseCode.HAMSTRING_LEVER_1N, 0.2), at(ExerciseCode.GLUTE_BRIDGE_1N, 0.25)),
                            sec(30),
                        ),
                    )
                else ->
                    listOf(
                        pair(
                            10,
                            listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.35), at(ExerciseCode.ZAKORAK, 0.3)),
                            sec(30),
                        ),
                        pair(
                            10,
                            listOf(
                                at(ExerciseCode.SKOK_CUCANJ, 0.35),
                                at(ExerciseCode.CUCANJ, 0.35),
                                hold(ExerciseCode.WALL_SIT, 40),
                            ),
                            sec(30),
                        ),
                        pair(
                            6,
                            listOf(at(ExerciseCode.HAMSTRING_LEVER_1N, 0.25), at(ExerciseCode.GLUTE_BRIDGE_1N, 0.3)),
                            sec(30),
                        ),
                    )
            }
        return blocks + hiit(week)
    }

    /** Nedelje 6-7 dana B: tri para sa `sets` serija. */
    private fun legsDayBLate(sets: Int): List<BlockSpec> =
        listOf(
            pair(sets, listOf(at(ExerciseCode.SKOK_ISKORAK, 0.3), at(ExerciseCode.SKOK_CUCANJ, 0.35)), sec(30)),
            pair(
                sets,
                listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.5), at(ExerciseCode.HAMSTRING_LEVER_1N, 0.25)),
                sec(45),
            ),
            pair(sets, listOf(at(ExerciseCode.GLUTE_LEVER, 0.25), at(ExerciseCode.GLUTE_BRIDGE, 0.3)), sec(30)),
        )

    private fun legsDayB(week: Int): List<BlockSpec> {
        val blocks =
            when (week) {
                2 ->
                    listOf(
                        straight(5, at(ExerciseCode.ZAKORAK, 0.4), sec(60)),
                        straight(5, at(ExerciseCode.SKOK_CUCANJ, 0.5), sec(60)),
                        straight(5, at(ExerciseCode.HAMSTRING_LEVER, 0.4), sec(60)),
                    )
                3 ->
                    listOf(
                        straight(6, at(ExerciseCode.ZAKORAK, 0.4), sec(60)),
                        straight(5, at(ExerciseCode.SKOK_CUCANJ, 0.6), sec(60)),
                        straight(6, at(ExerciseCode.HAMSTRING_LEVER, 0.4), sec(60)),
                    )
                4 ->
                    listOf(
                        pair(6, listOf(at(ExerciseCode.SKOK_ISKORAK, 0.3), at(ExerciseCode.SKOK_CUCANJ, 0.4)), sec(60)),
                        pair(
                            5,
                            listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.4), hold(ExerciseCode.WALL_SIT, 60)),
                            sec(60),
                        ),
                        pair(
                            6,
                            listOf(at(ExerciseCode.GLUTE_LEVER, 0.35), at(ExerciseCode.GLUTE_BRIDGE, 0.35)),
                            sec(60),
                        ),
                    )
                5 ->
                    listOf(
                        pair(
                            6,
                            listOf(at(ExerciseCode.SKOK_ISKORAK, 0.35), at(ExerciseCode.SKOK_CUCANJ, 0.4)),
                            sec(60),
                        ),
                        pair(
                            5,
                            listOf(at(ExerciseCode.BUGARSKI_CUCANJ, 0.5), hold(ExerciseCode.WALL_SIT, 60)),
                            sec(60),
                        ),
                        pair(
                            6,
                            listOf(at(ExerciseCode.GLUTE_LEVER, 0.35), at(ExerciseCode.GLUTE_BRIDGE, 0.4)),
                            sec(60),
                        ),
                    )
                6 -> legsDayBLate(7)
                else -> legsDayBLate(8)
            }
        return blocks + hiit(week)
    }

    // -----------------------------------------------------------------------
    // D3: superset (ned. 2-3) / kompleks 3 vezbe (ned. 4-7)
    // -----------------------------------------------------------------------

    /** Procenti nedelja 4-7: [zgib Zs, propadanje Ps, incline, neutralni, decline, sklek, chin-up, skullcrusher, bench]. */
    private fun complexPcts(week: Int): List<Pct> =
        when (week) {
            4 -> listOf(0.4, 0.3, 0.25, 0.45, 0.25, 0.3, 0.4, 0.3, 0.3)
            5 -> listOf(0.5, 0.35, 0.25, 0.5, 0.3, 0.3, 0.4, 0.3, 0.35)
            6 -> listOf(0.35, 0.25, 0.2, 0.4, 0.25, 0.2, 0.3, 0.25, 0.25)
            else -> listOf(0.35, 0.25, 0.25, 0.4, 0.25, 0.2, 0.3, 0.25, 0.3)
        }

    private fun complexSets(week: Int): Int =
        when (week) {
            6 -> 9
            7 -> 10
            else -> 7
        }

    private fun supersetDay(week: Int): List<BlockSpec> {
        if (week <= 3) {
            val w2 = week == 2
            val rest = if (w2) sec(180) else sec(180, 240)
            val n = if (w2) 6 else 5
            val zgib: Pct = if (w2) 0.4 else 0.5
            val dips: Pct = if (w2) 0.4 else 0.45
            val neutral: Pct = if (w2) 0.4 else 0.45
            val push: Pct = if (w2) 0.4 else 0.45
            val chin: Pct = if (w2) 0.35 else 0.4
            val bench: Pct = if (w2) 0.4 else 0.45
            return listOf(
                pair(n, listOf(at(ExerciseCode.ZGIB, zgib), at(ExerciseCode.PROPADANJE, dips)), rest),
                pair(n, listOf(at(ExerciseCode.NEUTRALNI_ZGIB, neutral), at(ExerciseCode.SKLEK, push)), rest),
                pair(n, listOf(at(ExerciseCode.CHIN_UP, chin), at(ExerciseCode.BENCH_DIPS, bench)), rest),
                abs(week),
            )
        }
        val p = complexPcts(week)
        val sets = complexSets(week)
        val rest = if (week <= 5) sec(120, 180) else sec(60, 120)
        return listOf(
            pair(
                sets,
                listOf(
                    at(ExerciseCode.ZGIB, p[0], TestCode.Zs),
                    at(ExerciseCode.PROPADANJE, p[1], TestCode.Ps),
                    at(ExerciseCode.INCLINE_SKLEK, p[2]),
                ),
                rest,
            ),
            pair(
                sets,
                listOf(
                    at(ExerciseCode.NEUTRALNI_ZGIB, p[3]),
                    at(ExerciseCode.DECLINE_SKLEK, p[4]),
                    at(ExerciseCode.SKLEK, p[5]),
                ),
                rest,
            ),
            pair(
                sets,
                listOf(
                    at(ExerciseCode.CHIN_UP, p[6]),
                    at(ExerciseCode.SKULLCRUSHER, p[7]),
                    at(ExerciseCode.BENCH_DIPS, p[8]),
                ),
                rest,
            ),
            abs(week),
        )
    }

    // -----------------------------------------------------------------------
    // D4: silazne piramide (ned. 2-3) / pune piramide 3 vezbe (ned. 4-7); bez ABS-a
    // -----------------------------------------------------------------------

    private fun descendingPyramid(
        items: List<ItemSpec>,
        pct: Pct,
        plus: Int,
    ): BlockSpec =
        BlockSpec.PiramidaSilazna(
            peak = PctPeak(pct = pct, plus = plus.takeIf { it != 0 }),
            items = items,
            rest = upTo(60),
        )

    private fun fullPyramid(
        items: List<ItemSpec>,
        pct: Pct,
        plus: Int,
        repeatPeak: Boolean,
    ): BlockSpec =
        BlockSpec.PiramidaPuna(
            peak = PctPeak(pct = pct, plus = plus.takeIf { it != 0 }, repeatPeak = repeatPeak.takeIf { it }),
            items = items,
            rest = MIN_REST,
        )

    private fun pyramidDay(week: Int): List<BlockSpec> {
        if (week <= 3) {
            val plus = week - 2
            return listOf(
                descendingPyramid(plain(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, ExerciseCode.PIKE_SKLEK), 0.4, plus),
                descendingPyramid(plain(ExerciseCode.NEUTRALNI_ZGIB, ExerciseCode.DECLINE_SKLEK), 0.35, plus),
                descendingPyramid(plain(ExerciseCode.AUSTRALIJSKI_CHIN_UP, ExerciseCode.SKULLCRUSHER), 0.3, plus),
                // Vrh 14 ~ 28% A, "aus. chin-up vrh - 1" (Sistem 11, D19-engine).
                descendingPyramid(plain(ExerciseCode.AUSTRALIJSKI_ZGIB, ExerciseCode.INCLINE_SKLEK), 0.3, plus - 1),
            )
        }
        // Vrh: 40% N / 40% N / 30% A, +1 nedeljno; ned. 6 = "pola koraka" (vrh 2x) za prve dve.
        val plusN =
            when (week) {
                4 -> 0
                5, 6 -> 1
                else -> 2
            }
        val plusA = if (week == 4) 0 else 1
        val repeat = week == 6
        return listOf(
            fullPyramid(
                plain(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, ExerciseCode.PIKE_SKLEK, ExerciseCode.INCLINE_SKLEK),
                0.4,
                plusN,
                repeat,
            ),
            fullPyramid(
                plain(ExerciseCode.NEUTRALNI_ZGIB, ExerciseCode.DECLINE_SKLEK, ExerciseCode.SKLEK),
                0.4,
                plusN,
                repeat,
            ),
            fullPyramid(
                plain(ExerciseCode.AUSTRALIJSKI_CHIN_UP, ExerciseCode.SKULLCRUSHER, ExerciseCode.BENCH_DIPS),
                0.3,
                plusA,
                false,
            ),
        )
    }

    // -----------------------------------------------------------------------
    // D6: EMOM (ned. 2-3 pojedinacno na 30s, od ned. 4 parovi; ned. 6-7 i AZ EMOM 120s)
    // -----------------------------------------------------------------------

    private fun emomDay(week: Int): List<BlockSpec> {
        if (week <= 3) {
            val rounds = if (week == 2) 12 else 14
            return emomSingles.map { emom(30, rounds, listOf(at(it, 0.2))) } + abs(week)
        }
        val interval =
            when (week) {
                4 -> 45
                5, 6 -> 40
                else -> 35
            }
        val rounds =
            when (week) {
                6 -> 16
                7 -> 14
                else -> 15
            }
        // Ned. 4: incline i bench 25%; od ned. 5: 20% (podaci 17 = klasicno zaokruzivanje, Sistem 11).
        val accessory: Pct = if (week == 4) 0.25 else 0.2
        val pairs =
            listOf(
                listOf(at(ExerciseCode.ZGIB, 0.2), at(ExerciseCode.PROPADANJE, 0.2)),
                listOf(at(ExerciseCode.CHIN_UP, 0.2), at(ExerciseCode.SKLEK, 0.2)),
                listOf(at(ExerciseCode.NEUTRALNI_ZGIB, 0.2), at(ExerciseCode.INCLINE_SKLEK, accessory)),
                listOf(at(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.2), at(ExerciseCode.BENCH_DIPS, accessory)),
            )
        val azEmom: List<BlockSpec> =
            if (week >= 6) listOf(emom(120, if (week == 6) 8 else 10, listOf(at(AZ, AZ_EMOM_PCT)))) else emptyList()
        return azEmom + pairs.map { emom(interval, rounds, it) } + abs(week)
    }

    // -----------------------------------------------------------------------
    // Nedelje
    // -----------------------------------------------------------------------

    private fun phase(week: Int): String =
        when (week) {
            2, 3 -> "Blok 1: pojedinačne vežbe i parovi"
            4, 5 -> "Blok 2: trojke i pune piramide"
            else -> "Blok 3: gustina + vrh"
        }

    private fun week(index: Int): TemplateWeek {
        val days =
            listOf(
                TemplateDay(DayRole.UPPER, 1, true, 1, "Teški dan", heavyDay(index)),
                TemplateDay(DayRole.NOGE, 1, false, 2, "Noge + HIIT", legsDayA(index)),
                TemplateDay(DayRole.UPPER, 2, false, 3, if (index <= 3) "Superset" else "Kompleks", supersetDay(index)),
                TemplateDay(
                    DayRole.UPPER,
                    4,
                    false,
                    4,
                    if (index <= 3) "Silazne piramide" else "Pune piramide",
                    pyramidDay(index),
                ),
                TemplateDay(DayRole.NOGE, 2, false, 5, "Noge + HIIT", legsDayB(index)),
                TemplateDay(DayRole.UPPER, 3, false, 6, "EMOM", emomDay(index)),
            )
        return TemplateWeek(index = index, phase = phase(index), rounding = "ceil", days = days)
    }

    /** Letnji, nedelje 2-7 (Sistem 7.1). Prioritet upper dana: D1, D3, D6 / D4 (PRD F3.4). Gradi se pri prvom citanju (D133). */
    override val weeks: List<TemplateWeek> by lazy { (2..7).map(::week) }

    /** Letnji bez apsolutnog zgiba (PRD F2.5: AZ < 5, prazno ili lakat rezim). */
    val weeksWithoutAZ: List<TemplateWeek> by lazy { withoutAZ(weeks) }
}
