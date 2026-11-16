package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Pct
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Deload posle sablona (Sistem 9.2-9.4): dve nedelje po 4 dana treninga. Port `templates/deload.ts`.
 * Racuna se iz maxeva ciklusa (PRD F3.3): isti `expandBlocks` kao trening nedelje, sa maxevima iz test nedelje.
 * Letnji: standardno (AZ ostaje u oba dana). Beast: D1 po 2 serije, D6 1 krug, burpi u nedelji 2.
 * Zimski: D8 jedna serija vise na 60%. Guma se prenosi kroz maxeve (`band`).
 * Nedelje se grade jednom po sablonu, ne pri svakom pozivu.
 */
object DeloadTemplate : DeloadSource {
    /** Meta EMOM bloka: svaki interval sledeca vezba (krug = 4 intervala), D20-engine. */
    private const val META_ROTATE = "rotate"

    /** Meta teksta "Otvarac": broj nivoa beep ritma. */
    private const val META_LEVELS = "levels"

    private const val BEEP_INTERVAL_SEC = 60
    private const val BEEP_LEVELS = 5

    private fun straight(
        sets: Int,
        exercise: ExerciseCode,
        pct: Pct,
        rest: RestSpec,
    ): BlockSpec = BlockSpec.Ravne(sets = sets, item = at(exercise, pct), rest = rest)

    private fun superset(
        sets: Int,
        items: List<ItemSpec>,
        rest: RestSpec,
    ): BlockSpec = BlockSpec.Superset(sets = sets, items = items, rest = rest)

    private fun upper(
        day: Int,
        priority: Int,
        title: String,
        blocks: List<BlockSpec>,
        heavyGrip: Boolean = false,
    ): TemplateDay =
        TemplateDay(
            role = DayRole.UPPER,
            priority = priority,
            heavyGrip = heavyGrip,
            day = day,
            title = title,
            blocks = blocks,
        )

    private fun legs(
        day: Int,
        title: String,
        blocks: List<BlockSpec>,
    ): TemplateDay =
        TemplateDay(
            role = DayRole.NOGE,
            priority = 1,
            heavyGrip = false,
            day = day,
            title = title,
            blocks = blocks,
        )

    /** Deload nedelja 1 (Sistem 9.2): D1, D2, D4, D6; D3, D5, D7 odmor. */
    private fun deload1(template: TemplateId): TemplateWeek {
        val beast = template == TemplateId.BEAST
        // 9.4 Beast: D1 sve vezbe po 2 serije, D6 samo 1 krug.
        val d1Sets = if (beast) 2 else 3
        return TemplateWeek(
            index = 1,
            phase = "Deload 1",
            rounding = "ceil",
            days =
                listOf(
                    upper(
                        1,
                        1,
                        "Deload: AZ, zgib, propadanje",
                        listOf(
                            straight(2, ExerciseCode.APSOLUTNI_ZGIB, 0.5, sec(150)),
                            straight(d1Sets, ExerciseCode.ZGIB, 0.5, sec(180)),
                            straight(d1Sets, ExerciseCode.PROPADANJE, 0.5, sec(180)),
                        ),
                        heavyGrip = true,
                    ),
                    legs(
                        2,
                        "Deload: noge + ABS lagano",
                        listOf(
                            straight(3, ExerciseCode.BUGARSKI_CUCANJ, 0.3, sec(60)),
                            straight(3, ExerciseCode.CUCANJ, 0.4, sec(60)),
                            straight(3, ExerciseCode.GLUTE_BRIDGE, 0.4, sec(60)),
                            absPlaceholder(
                                1,
                                PlaceholderMeta(
                                    template = "deload",
                                    templateWeek = 1,
                                    intensity = PlaceholderIntensity.LAGANO,
                                ),
                            ),
                        ),
                    ),
                    upper(
                        4,
                        2,
                        "Deload: superseti",
                        listOf(
                            superset(
                                3,
                                listOf(at(ExerciseCode.NEUTRALNI_ZGIB, 0.3), at(ExerciseCode.SKLEK, 0.3)),
                                sec(120),
                            ),
                            superset(
                                3,
                                listOf(at(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.3), at(ExerciseCode.INCLINE_SKLEK, 0.3)),
                                sec(120),
                            ),
                        ),
                    ),
                    upper(
                        6,
                        3,
                        "Deload: EMOM 60s",
                        listOf(
                            BlockSpec.Emom(
                                label = if (beast) "EMOM 60s, 1 krug" else "EMOM 60s, 2 kruga",
                                intervalSec = 60,
                                rounds = if (beast) 1 else 2,
                                items =
                                    listOf(
                                        at(ExerciseCode.ZGIB, 0.2),
                                        at(ExerciseCode.SKLEK, 0.2),
                                        at(ExerciseCode.PROPADANJE, 0.2),
                                        at(ExerciseCode.AUSTRALIJSKI_ZGIB, 0.2),
                                    ),
                                meta = JsonObject(mapOf(META_ROTATE to JsonPrimitive(true))),
                            ),
                        ),
                    ),
                ),
        )
    }

    /** Deload nedelja 2 (Sistem 9.3): D8, D9, D11, D12; D10, D13, D14 odmor. */
    private fun deload2(template: TemplateId): TemplateWeek {
        // 9.4 Zimski: u D8 jedna serija vise na 60% (Z i P).
        val d8Sets = if (template == TemplateId.ZIMSKI) 4 else 3
        val d9 =
            mutableListOf(
                straight(3, ExerciseCode.BUGARSKI_CUCANJ, 0.4, sec(60)),
                straight(3, ExerciseCode.SKOK_CUCANJ, 0.4, sec(60)),
                straight(3, ExerciseCode.GLUTE_BRIDGE, 0.45, sec(60)),
            )
        if (template == TemplateId.BEAST) {
            // 9.4 Beast: burpi se vraca u deload nedelji 2, 1 krug EMOM-a sa 20% BUR (D20-engine).
            d9 +=
                BlockSpec.Emom(
                    label = "EMOM 60s, burpi 1 krug",
                    intervalSec = 60,
                    rounds = 1,
                    items = listOf(at(ExerciseCode.BURPI, 0.2)),
                )
        }
        d9 +=
            hiitPlaceholder(
                1,
                PlaceholderMeta(template = "deload", templateWeek = 2, intensity = PlaceholderIntensity.POLA),
            )
        return TemplateWeek(
            index = 2,
            phase = "Deload 2",
            rounding = "ceil",
            days =
                listOf(
                    upper(
                        1,
                        1,
                        "Deload: AZ, zgib, propadanje, sklek",
                        listOf(
                            straight(2, ExerciseCode.APSOLUTNI_ZGIB, 0.6, sec(150)),
                            straight(d8Sets, ExerciseCode.ZGIB, 0.6, sec(240)),
                            straight(d8Sets, ExerciseCode.PROPADANJE, 0.6, sec(240)),
                            straight(2, ExerciseCode.SKLEK, 0.5, sec(180)),
                        ),
                        heavyGrip = true,
                    ),
                    legs(2, "Deload: noge + ½ HIIT", d9.toList()),
                    upper(
                        4,
                        2,
                        "Otvarač",
                        listOf(
                            straight(2, ExerciseCode.ZGIB, 0.7, sec(240, 300)),
                            straight(2, ExerciseCode.PROPADANJE, 0.7, sec(240, 300)),
                            straight(2, ExerciseCode.SKLEK, 0.6, sec(240, 300)),
                            straight(2, ExerciseCode.AUSTRALIJSKI_ZGIB, 0.6, sec(240, 300)),
                            BlockSpec.Tekst(
                                text =
                                    "Proba beep ritma: zgib EMOM 60s, nivoi 1 → 5 " +
                                        "(1 ponavljanje u 1. intervalu, 2 u 2. … 5 u 5.).",
                                exercise = ExerciseCode.ZGIB,
                                meta =
                                    JsonObject(
                                        mapOf(
                                            MetaKeys.BEEP_INTERVAL_SEC to JsonPrimitive(BEEP_INTERVAL_SEC),
                                            META_LEVELS to JsonPrimitive(BEEP_LEVELS),
                                        ),
                                    ),
                            ),
                        ),
                    ),
                    upper(
                        5,
                        3,
                        "Lagano + mobilnost",
                        listOf(
                            straight(2, ExerciseCode.ZGIB, 0.3, sec(90)),
                            straight(2, ExerciseCode.PROPADANJE, 0.3, sec(90)),
                            straight(2, ExerciseCode.SKLEK, 0.3, sec(90)),
                            straight(2, ExerciseCode.AUSTRALIJSKI_ZGIB, 0.3, sec(90)),
                            BlockSpec.Tekst(text = "Mobilnost", exercise = ExerciseCode.MOBILNOST),
                        ),
                    ),
                ),
        )
    }

    private val byTemplate: Map<TemplateId, List<TemplateWeek>> =
        TemplateId.entries.associateWith { listOf(deload1(it), deload2(it)) }

    override fun weeks(template: TemplateId): List<TemplateWeek> = byTemplate.getValue(template)
}
