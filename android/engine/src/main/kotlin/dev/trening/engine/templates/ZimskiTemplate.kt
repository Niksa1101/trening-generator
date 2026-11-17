package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctPeak
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.SeriesShape
import dev.trening.engine.model.SumPctPeak
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TempoCode
import dev.trening.engine.model.TestCode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Zimski ("Beyond Limits", BW tezi), nedelje 2-7: Adaptation 2-3, Endurance 4-5 i MAXXING 6-7
// (Sistem 7.3, sve iz podataka; D24-engine, D69-engine). Port `templates/zimski.ts`, bez izmene vrednosti.
// Plan je bez AZ. Zaokruzivanje je uvek ceil (PRD D4); Endurance i MAXXING podaci koriste klasicno (Sistem 11).
// `day` = dan u nedelji (D8 -> 1 ... D13 -> 6); prioriteti upper dana po PRD F3.4:
// Dan 1 (tempo/top + TH/BH), Dan 4 (myo / penalty), pa naizmenicno Dan 6 (EMOM krug) / Dan 3.
// `zimski_design_v1` (Intenzitet) se ne portuje (D83).

private const val EMOM_SEC = 60
private val DOWN: List<Int> = listOf(6, 5, 4, 3, 2, 1)
private val DOWN5: List<Int> = listOf(5, 4, 3, 2, 1)

// ---------------------------------------------------------------------------
// Kratki zapisi
// ---------------------------------------------------------------------------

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

private fun ravne(
    sets: Int,
    item: ItemSpec,
    rest: RestSpec,
): BlockSpec = BlockSpec.Ravne(sets = sets, item = item, rest = rest)

private fun silazne(
    item: ItemSpec,
    from: Pct,
    to: Pct,
    sets: Int? = null,
): BlockSpec = BlockSpec.Silazne(from = from, to = to, sets = sets, item = item, rest = MIN_REST)

private fun tempo(
    code: TempoCode,
    sets: Int,
    item: ItemSpec,
    restSec: Int,
): BlockSpec = BlockSpec.Tempo(tempo = code, sets = sets, item = item, rest = sec(restSec))

private fun emom(
    rounds: Int,
    item: ItemSpec,
): BlockSpec = BlockSpec.Emom(intervalSec = EMOM_SEC, rounds = rounds, items = listOf(item))

/** Top serija + back-off (Sistem 4A/7.3): zgib od Zs, A od A. */
private fun top(
    exercise: ExerciseCode,
    pcts: List<Pct>,
    restSec: Int,
): BlockSpec {
    val base = if (exercise == ExerciseCode.ZGIB) TestCode.Zs else null
    return BlockSpec.TopBackoff(
        top = item(exercise, pcts.first(), base),
        backoff = pcts.drop(1),
        backoffBase = base,
        rest = sec(restSec),
    )
}

/** Active rest kao zaseban blok (vezba i sema u pauzama, Sistem 4G). */
private fun activeRest(
    exercise: ExerciseCode,
    scheme: List<Int>,
    windowSec: Int? = null,
): BlockSpec =
    BlockSpec.ActiveRest(
        text =
            if (windowSec == null) {
                "Active rest: dovoljno dugo da sledeća serija bude bez sečenja"
            } else {
                "Active rest: sve serije u ${windowSec}s"
            },
        exercise = exercise,
        scheme = scheme,
        windowSec = windowSec,
    )

/**
 * EMOM kruzni: svaka vezba na svoj minut, krug za krugom (D27/D34).
 * `meta.circuit` razlikuje ga od Beast EMOM-a (par vezbi u istom minutu).
 */
private fun emomCircuit(
    rounds: Int,
    items: List<ItemSpec>,
    roundOffsets: List<Pct>? = null,
): BlockSpec =
    BlockSpec.Emom(
        label = "EMOM kružni ×$rounds",
        intervalSec = EMOM_SEC,
        rounds = rounds,
        items = items,
        roundOffsets = roundOffsets,
        // D27/D34: "pauza 1-2 min posle kruga po potrebi"; MAXXING (D41/D48) to ne navodi.
        meta =
            if (roundOffsets != null) {
                JsonObject(mapOf("circuit" to JsonPrimitive(true)))
            } else {
                JsonObject(
                    mapOf(
                        "circuit" to JsonPrimitive(true),
                        "circuitRestText" to JsonPrimitive("posle kruga pauza 1–2 min po potrebi"),
                    ),
                )
            },
    )

/**
 * ABS-HIIT posle dana nogu (PRD F8.2): kombinovani `hiit` placeholder (`combo`), nivo iz
 * podataka (1, 1, 2, 2, 3, 3: raste na 2 nedelje, F8.3). 2 kruga sa pauzom 2-3 min u ned. 4-5
 * (PRD F8.2, D24-engine) i u ned. 7 (D44/D47); MAXXING ned. 6 (D37/D40) je 1 krug (D69-engine).
 */
private fun absHiit(week: Int): BlockSpec {
    val twoCircuits = week >= 4 && week != 6
    return hiitPlaceholder(
        week / 2,
        PlaceholderMeta(
            template = TemplateId.ZIMSKI.code,
            templateWeek = week,
            combo = true,
            circuits = if (twoCircuits) 2 else null,
            circuitRestSec = if (twoCircuits) 120 else null,
            circuitRestMaxSec = if (twoCircuits) 180 else null,
        ),
    )
}

/** JR/ladder: vrh po zbiru <= ceil(p x MAX) (D24-engine). */
private fun jr(
    ladder: Boolean,
    sets: Int,
    exercise: ExerciseCode,
    sumPct: Pct,
): BlockSpec =
    if (ladder) {
        BlockSpec.Ladder(sets = sets, peak = SumPctPeak(sumPct = sumPct), item = bare(exercise), rest = ACTIVE_REST)
    } else {
        BlockSpec.Jr(sets = sets, peak = SumPctPeak(sumPct = sumPct), item = bare(exercise), rest = ACTIVE_REST)
    }

// JR/ladder procenti (iz podataka: P 40 -> 1-6 / 1-7, S 58 -> 1-8 / 1-8; "~60% P").
private const val JR_P: Pct = 0.6
private const val LADDER_P: Pct = 0.7
private const val JR_S: Pct = 0.65
private const val LADDER_S: Pct = 0.65

// ---------------------------------------------------------------------------
// ADAPTATION (ned. 2-3, D8-D20)
// ---------------------------------------------------------------------------

private fun adaptation(w: Int): List<TemplateDay> {
    val weekIndex = 2 + w
    val tempoCode = if (w == 0) TempoCode.T30X0 else TempoCode.T20X0
    val d1 =
        listOf(
            tempo(tempoCode, 4, item(ExerciseCode.ZGIB, listOf(0.35, 0.4)[w]), 120),
            silazne(bare(ExerciseCode.PROPADANJE), 0.5, 0.3),
            ravne(4, item(ExerciseCode.ZGIB, listOf(0.6, 0.75)[w]), sec(120)),
            silazne(bare(ExerciseCode.SKLEK), 0.5, 0.3),
            ravne(3, item(ExerciseCode.AUSTRALIJSKI_ZGIB, listOf(0.6, 0.7)[w]), sec(120)),
            silazne(bare(ExerciseCode.INCLINE_SKLEK), 0.5, 0.3),
        )
    val d2 =
        listOf(
            ravne(6, item(ExerciseCode.SKOK_CUCANJ, 0.5), sec(60)),
            ravne(8, item(ExerciseCode.ISKORAK, 0.3), sec(60)),
            ravne(6, item(ExerciseCode.GLUTE_BRIDGE, 0.5), sec(60)),
            ravne(listOf(4, 3)[w], timed(ExerciseCode.WALL_SIT, listOf(60, 90)[w]), sec(60)),
            absHiit(weekIndex),
        )
    val d3 =
        listOf(
            ravne(5, item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, listOf(0.6, 0.65)[w]), ACTIVE_REST),
            ravne(6, item(ExerciseCode.NEUTRALNI_ZGIB, listOf(0.5, 0.55)[w]), ACTIVE_REST),
            ravne(5, item(ExerciseCode.AUSTRALIJSKI_ZGIB, listOf(0.5, 0.55)[w]), ACTIVE_REST),
            activeRest(ExerciseCode.CUCANJ, DOWN, 120),
        )
    val d4 =
        listOf(
            ravne(5, item(ExerciseCode.PROPADANJE, listOf(0.6, 0.65)[w]), ACTIVE_REST),
            ravne(5, item(ExerciseCode.SKLEK, listOf(0.5, 0.55)[w]), ACTIVE_REST),
            ravne(4, item(ExerciseCode.INCLINE_SKLEK, listOf(0.6, 0.65)[w]), ACTIVE_REST),
            ravne(4, item(ExerciseCode.BENCH_DIPS, listOf(0.5, 0.55)[w]), ACTIVE_REST),
            activeRest(ExerciseCode.AUSTRALIJSKI_ZGIB, DOWN5, 180),
        )
    val d5 =
        listOf(
            ravne(6, item(ExerciseCode.BUGARSKI_CUCANJ, listOf(0.4, 0.45)[w]), sec(60)),
            ravne(6, item(ExerciseCode.CUCANJ, 0.5), sec(60)),
            ravne(5, item(ExerciseCode.HAMSTRING_LEVER, listOf(0.3, 0.35)[w]), sec(60)),
            ravne(listOf(4, 3)[w], timed(ExerciseCode.WALL_SIT, listOf(60, 75)[w]), sec(60)),
            absHiit(weekIndex),
        )
    val d6 =
        listOf(
            tempo(tempoCode, 3, item(ExerciseCode.PROPADANJE, listOf(0.4, 0.45)[w]), 180),
            // "50->25% (8...4)": 5 serija (D11-engine).
            silazne(bare(ExerciseCode.ZGIB), 0.5, 0.25, 5),
            ravne(3, item(ExerciseCode.PROPADANJE, listOf(0.6, 0.7)[w]), sec(180)),
            silazne(bare(ExerciseCode.NEUTRALNI_ZGIB), 0.5, 0.25, 5),
            ravne(3, item(ExerciseCode.SKLEK, listOf(0.6, 0.7)[w]), sec(180)),
            silazne(bare(ExerciseCode.AUSTRALIJSKI_ZGIB), 0.45, 0.25),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "Tempo + ravne + silazne", d1),
        templateDay(DayRole.NOGE, 1, 2, "Noge + ABS-HIIT", d2),
        templateDay(DayRole.UPPER, 4, 3, "Vuča sa active rest", d3),
        templateDay(DayRole.UPPER, 2, 4, "Potisak sa active rest", d4),
        templateDay(DayRole.NOGE, 2, 5, "Noge + ABS-HIIT", d5),
        templateDay(DayRole.UPPER, 3, 6, "Mešano: tempo + silazne", d6),
    )
}

// ---------------------------------------------------------------------------
// ENDURANCE (ned. 4-5, D22-D34)
// ---------------------------------------------------------------------------

private data class Legs1(
    val sets: Int,
    val skokCucanj: Pct,
    val cucanj: Pct,
)

private data class Legs2(
    val sets: Int,
    val skokIskorak: Pct,
    val iskorak: Pct,
)

private data class SetsPct(
    val sets: Int,
    val pct: Pct,
)

private data class Wall(
    val sets: Int,
    val sec: Int,
)

private data class NeutralAustralian(
    val sets: Int,
    val n: Pct,
    val a: Pct,
)

private data class Legs3(
    val sets: Int,
    val bugarski: Pct,
    val cucanj: Pct,
)

private data class PhaseParams(
    val weekIndex: Int,
    val tempoPct: Pct,
    val emomPct: Pct,
    /** Z top + back-off (Zs) i A (od A). */
    val topZ: List<Pct>,
    val topA: List<Pct>,
    val topRestSec: Int,
    val legs1: Legs1,
    val legs2: Legs2,
    val gb1n: SetsPct,
    val wall: Wall,
    /** Serije: JR P, ladder P, JR S, ladder S. */
    val jrSets: List<Int>,
    val myo: List<Pct>,
    val na: NeutralAustralian,
    /** (Z + Incline) silazno: vrh 40% Z + `plus`. */
    val downPlus: Int,
    val legs3: Legs3,
    val zakorak: SetsPct,
    val hl1n: Pct,
    val circuitRounds: Int,
)

private fun phase(p: PhaseParams): List<TemplateDay> {
    val d1 =
        listOf(
            tempo(TempoCode.T20X0, 4, item(ExerciseCode.ZGIB, p.tempoPct), 180),
            emom(8, item(ExerciseCode.PROPADANJE, p.emomPct)),
            top(ExerciseCode.ZGIB, p.topZ, p.topRestSec),
            emom(8, item(ExerciseCode.SKLEK, p.emomPct)),
            top(ExerciseCode.AUSTRALIJSKI_ZGIB, p.topA, p.topRestSec),
            emom(8, item(ExerciseCode.INCLINE_SKLEK, p.emomPct)),
        )
    val d2 =
        listOf(
            BlockSpec.Superset(
                sets = p.legs1.sets,
                items =
                    listOf(
                        item(ExerciseCode.SKOK_CUCANJ, p.legs1.skokCucanj),
                        item(ExerciseCode.CUCANJ, p.legs1.cucanj),
                    ),
                rest = sec(60, 90),
            ),
            BlockSpec.Superset(
                sets = p.legs2.sets,
                items =
                    listOf(
                        item(ExerciseCode.SKOK_ISKORAK, p.legs2.skokIskorak),
                        item(ExerciseCode.ISKORAK, p.legs2.iskorak),
                    ),
                rest = sec(60, 90),
            ),
            ravne(p.gb1n.sets, item(ExerciseCode.GLUTE_BRIDGE_1N, p.gb1n.pct), sec(30)),
            ravne(p.wall.sets, timed(ExerciseCode.WALL_SIT, p.wall.sec), sec(60)),
            absHiit(p.weekIndex),
        )
    val d3 =
        listOf(
            jr(false, p.jrSets[0], ExerciseCode.PROPADANJE, JR_P),
            jr(true, p.jrSets[1], ExerciseCode.PROPADANJE, LADDER_P),
            jr(false, p.jrSets[2], ExerciseCode.SKLEK, JR_S),
            jr(true, p.jrSets[3], ExerciseCode.SKLEK, LADDER_S),
            activeRest(ExerciseCode.NEUTRALNI_ZGIB, DOWN5),
        )
    val d4 =
        listOf(
            BlockSpec.Myo(
                pcts = p.myo,
                tail = listOf(3, 2),
                item = bare(ExerciseCode.ZGIB, TestCode.Zs),
                rest = ACTIVE_REST,
            ),
            BlockSpec.Superset(
                sets = p.na.sets,
                items =
                    listOf(
                        item(ExerciseCode.NEUTRALNI_ZGIB, p.na.n),
                        item(ExerciseCode.AUSTRALIJSKI_ZGIB, p.na.a),
                    ),
                rest = ACTIVE_REST,
            ),
            // 7...1 -> 8...1 (Z 16): vrh 40% Z, +1 nedeljno (Sistem 6).
            BlockSpec.PiramidaSilazna(
                peak = PctPeak(pct = 0.4, base = TestCode.Z, plus = p.downPlus.takeIf { it != 0 }),
                items = listOf(bare(ExerciseCode.ZGIB), bare(ExerciseCode.INCLINE_SKLEK)),
                rest = MIN_REST,
            ),
            activeRest(ExerciseCode.INCLINE_SKLEK, DOWN),
        )
    val d5 =
        listOf(
            BlockSpec.Superset(
                sets = p.legs3.sets,
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, p.legs3.bugarski),
                        item(ExerciseCode.CUCANJ, p.legs3.cucanj),
                    ),
                rest = sec(60, 90),
            ),
            ravne(p.zakorak.sets, item(ExerciseCode.ZAKORAK, p.zakorak.pct), sec(60)),
            ravne(4, item(ExerciseCode.HAMSTRING_LEVER_1N, p.hl1n), sec(60)),
            absHiit(p.weekIndex),
        )
    val d6 =
        listOf(
            emomCircuit(
                p.circuitRounds,
                listOf(
                    item(ExerciseCode.ZGIB, 0.35),
                    item(ExerciseCode.PROPADANJE, 0.4),
                    item(ExerciseCode.NEUTRALNI_ZGIB, 0.4),
                    item(ExerciseCode.SKLEK, 0.4),
                    item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, 0.4),
                    item(ExerciseCode.INCLINE_SKLEK, 0.35),
                    item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.4),
                    item(ExerciseCode.BENCH_DIPS, 0.35),
                ),
            ),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "Tempo + top serije + EMOM", d1),
        templateDay(DayRole.NOGE, 1, 2, "Noge + ABS-HIIT", d2),
        templateDay(DayRole.UPPER, 4, 3, "JR / ladder + active rest", d3),
        templateDay(DayRole.UPPER, 2, 4, "Myo setovi + superset", d4),
        templateDay(DayRole.NOGE, 2, 5, "Noge + ABS-HIIT", d5),
        templateDay(DayRole.UPPER, 3, 6, "EMOM kružni", d6),
    )
}

private val ENDURANCE: List<PhaseParams> =
    listOf(
        PhaseParams(
            weekIndex = 4,
            tempoPct = 0.5,
            emomPct = 0.35,
            topZ = listOf(0.8, 0.7, 0.6),
            topA = listOf(0.8, 0.7, 0.6),
            topRestSec = 180,
            legs1 = Legs1(5, 0.4, 0.3),
            legs2 = Legs2(5, 0.2, 0.15),
            gb1n = SetsPct(5, 0.3),
            wall = Wall(4, 90),
            jrSets = listOf(3, 3, 3, 3),
            myo = listOf(0.8, 0.7, 0.6, 0.5),
            na = NeutralAustralian(5, 0.45, 0.4),
            downPlus = 0,
            legs3 = Legs3(5, 0.3, 0.4),
            zakorak = SetsPct(5, 0.4),
            hl1n = 0.2,
            circuitRounds = 5,
        ),
        PhaseParams(
            weekIndex = 5,
            tempoPct = 0.5,
            emomPct = 0.35,
            topZ = listOf(0.85, 0.75, 0.65, 0.55),
            topA = listOf(0.85, 0.75, 0.65, 0.55),
            topRestSec = 180,
            legs1 = Legs1(6, 0.4, 0.3),
            legs2 = Legs2(5, 0.2, 0.15),
            gb1n = SetsPct(6, 0.3),
            wall = Wall(3, 100),
            jrSets = listOf(4, 3, 3, 3),
            myo = listOf(0.85, 0.75, 0.65, 0.55),
            na = NeutralAustralian(4, 0.6, 0.5),
            downPlus = 1,
            legs3 = Legs3(6, 0.3, 0.4),
            zakorak = SetsPct(5, 0.4),
            hl1n = 0.25,
            circuitRounds = 6,
        ),
    )

// ---------------------------------------------------------------------------
// MAXXING (ned. 6-7, D36-D48; Sistem 7.3, D69-engine)
// ---------------------------------------------------------------------------

/** Kruzni EMOM sa opadajucim ponavljanjima: D41 5 krugova (-5%/krug), D48 6 (krug 3 ponovljen). */
private val MAXXING_ROUNDS: List<List<Pct>> =
    listOf(
        listOf(0.0, -0.05, -0.1, -0.15, -0.2),
        listOf(0.0, -0.05, -0.1, -0.1, -0.15, -0.2),
    )

/** Zgib 4 + 5s TH/BH + 3 + 5s TH/BH + 2: delovi odozdo, dno 10% Z, korak 5% (Sistem 1.3). */
private fun thBh(hold: HoldCode): BlockSpec =
    BlockSpec.ThBh(
        sets = 3,
        hold = hold,
        holdSec = 5,
        from = 0.2,
        to = 0.1,
        item = bare(ExerciseCode.ZGIB),
        rest = sec(180),
    )

/** Zbir 1...n, n...1 = n(n+1) <= ceil(75% x MAX): P 40 -> 30 -> n = 5, S 58 -> 44 -> n = 6. */
private fun pyramid(
    exercise: ExerciseCode,
    sets: Int,
): BlockSpec =
    BlockSpec.Ladder(
        sets = sets,
        shape = SeriesShape.PIRAMIDA,
        peak = SumPctPeak(sumPct = 0.75, repeatPeak = true),
        item = bare(exercise),
        rest = ACTIVE_REST,
    )

private fun maxxing(w: Int): List<TemplateDay> {
    val weekIndex = 6 + w
    val legSets = 5 + w
    val d1 =
        listOf(
            // D36 19/18/16 = 90/85/75% Zs; D43 23/17/15 = 105/80/70% Zs (ceil).
            top(
                ExerciseCode.ZGIB,
                listOf(listOf(0.9, 0.85, 0.75), listOf(1.05, 0.8, 0.7))[w],
                180,
            ),
            emom(5, item(ExerciseCode.PROPADANJE, 0.4)),
            thBh(HoldCode.TH),
            emom(5, item(ExerciseCode.SKLEK, 0.4)),
            thBh(HoldCode.BH),
            emom(5, item(ExerciseCode.INCLINE_SKLEK, 0.45)),
        )
    val d2 =
        listOf(
            BlockSpec.Kompleks(
                sets = legSets,
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, 0.35),
                        item(ExerciseCode.SKOK_CUCANJ, 0.4),
                        item(ExerciseCode.CUCANJ, 0.4),
                        timed(ExerciseCode.WALL_SIT, 60),
                    ),
                rest = sec(60, 90),
            ),
            BlockSpec.Superset(
                sets = legSets,
                items =
                    listOf(
                        item(ExerciseCode.GLUTE_BRIDGE_1N, 0.35),
                        item(ExerciseCode.GLUTE_BRIDGE, 0.5),
                    ),
                rest = sec(30, 60),
            ),
            absHiit(weekIndex),
        )
    val d3 =
        listOf(
            jr(false, 4, ExerciseCode.PROPADANJE, JR_P),
            pyramid(ExerciseCode.PROPADANJE, 3),
            jr(false, 3, ExerciseCode.SKLEK, JR_S),
            pyramid(ExerciseCode.SKLEK, 3 + w),
            activeRest(ExerciseCode.NEUTRALNI_ZGIB, DOWN5),
        )
    val d4 =
        listOf(
            // D39 27/23/19/15, D46 29/25/21/17: odozdo 70% (80%) Zs, korak ceil(15% x Zs) = 4.
            BlockSpec.Penalty(
                from = listOf(1.15, 1.25)[w],
                to = listOf(0.7, 0.8)[w],
                stepPct = 0.15,
                sets = 4,
                item = bare(ExerciseCode.ZGIB, TestCode.Zs),
                penalty = item(ExerciseCode.SKLEK, 0.4),
                rest = sec(120),
            ),
            BlockSpec.Superset(
                sets = 4,
                items =
                    listOf(
                        item(ExerciseCode.NEUTRALNI_ZGIB, 0.6),
                        item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.5),
                    ),
                rest = ACTIVE_REST,
            ),
            // 8...1 u obe nedelje: vrh 50% N (sir. neutralni, Sistem 3).
            BlockSpec.PiramidaSilazna(
                peak = PctPeak(pct = 0.5),
                items = listOf(bare(ExerciseCode.SIROKI_NEUTRALNI_ZGIB), bare(ExerciseCode.INCLINE_SKLEK)),
                rest = MIN_REST,
            ),
            activeRest(ExerciseCode.INCLINE_SKLEK, DOWN),
        )
    val d5 =
        listOf(
            BlockSpec.Kompleks(
                sets = legSets,
                items =
                    listOf(
                        item(ExerciseCode.BUGARSKI_CUCANJ, 0.3),
                        item(ExerciseCode.ZAKORAK, 0.35),
                        item(ExerciseCode.GLUTE_BRIDGE_1N, 0.4),
                    ),
                rest = sec(60, 90),
            ),
            BlockSpec.Kompleks(
                sets = legSets,
                items =
                    listOf(
                        item(ExerciseCode.ISKORAK, 0.4),
                        item(ExerciseCode.CUCANJ, 0.5),
                        item(ExerciseCode.HAMSTRING_LEVER_1N, 0.3),
                    ),
                rest = sec(45, 60),
            ),
            absHiit(weekIndex),
        )
    val offsets = MAXXING_ROUNDS[w]
    val d6 =
        listOf(
            // Krug 1; svaki sledeci krug po `roundOffsets` (klasicno zaokruzivanje u podacima).
            emomCircuit(
                offsets.size,
                listOf(
                    item(ExerciseCode.ZGIB, 0.55),
                    item(ExerciseCode.PROPADANJE, 0.55),
                    item(ExerciseCode.NEUTRALNI_ZGIB, 0.55),
                    item(ExerciseCode.SKLEK, 0.55),
                    item(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, 0.45),
                    item(ExerciseCode.INCLINE_SKLEK, 0.45),
                    item(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.5),
                    item(ExerciseCode.BENCH_DIPS, 0.45),
                ),
                offsets,
            ),
        )
    return listOf(
        templateDay(DayRole.UPPER, 1, 1, "Top serije + TH/BH + EMOM", d1),
        templateDay(DayRole.NOGE, 1, 2, "Noge + ABS-HIIT", d2),
        templateDay(DayRole.UPPER, 4, 3, "JR / piramide + active rest", d3),
        templateDay(DayRole.UPPER, 2, 4, "Penalty serije + superset", d4),
        templateDay(DayRole.NOGE, 2, 5, "Noge + ABS-HIIT", d5),
        templateDay(DayRole.UPPER, 3, 6, "EMOM kružni (opadajuće)", d6),
    )
}

private fun week(
    index: Int,
    phase: String,
    days: List<TemplateDay>,
): TemplateWeek = TemplateWeek(index = index, phase = phase, rounding = "ceil", days = days)

/**
 * Sablon `zimski_maxxing_v2` (6 razvojnih nedelja, ciklus nedelje 2-7; test nedelja je 1). Podaci se prave jednom
 * (`lazy`), `weeks` ne gradi sablon iznova pri svakom pozivu.
 */
object ZimskiTemplate : TemplateDefinition {
    override val id: TemplateId = TemplateId.ZIMSKI
    override val version: String = "zimski_maxxing_v2"
    override val goal: Goal = Goal.MAX
    override val trainingWeeks: Int = 6

    /** `index` = nedelja ciklusa po Sistemu (2-7). */
    override val weeks: List<TemplateWeek> by lazy {
        listOf(
            week(2, "adaptation", adaptation(0)),
            week(3, "adaptation", adaptation(1)),
            week(4, "endurance", phase(ENDURANCE[0])),
            week(5, "endurance", phase(ENDURANCE[1])),
            week(6, "maxxing", maxxing(0)),
            week(7, "maxxing", maxxing(1)),
        )
    }

    /** Varijanta bez apsolutnog zgiba (PRD F2.5), `withoutAZ(ZIMSKI_WEEKS)` u TS-u: Zimski nema AZ, pa je jednaka `weeks`. */
    val weeksWithoutAZ: List<TemplateWeek> by lazy { withoutAZ(weeks) }
}
