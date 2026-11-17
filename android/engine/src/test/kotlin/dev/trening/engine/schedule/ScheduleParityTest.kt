package dev.trening.engine.schedule

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory

/**
 * Vektori iz `parity/schedule.json` (TS 1.1.0): konstante, `validateSchedule`, `slotOrder`, `slotModifiers`,
 * `deHeavyBlock`, `deHeavyDay`, `emomOnlyDay`, `enforceMinEmom` i `mapWeek` (sve vrste sablona, deload, bez AZ).
 * Raspored sa vrednoscu koju tip ne moze da izrazi (npr. `"trening"`) ili bez dana stize kao mapa bez tog dana;
 * `validateSchedule` ga odbija istom porukom kao TS.
 */
@Parity
class ScheduleParityTest {
    private val root: JsonObject = Fixtures.jsonObject("parity/schedule.json")
    private val sections: JsonObject = root.getValue("sections").jsonObject

    private fun cases(section: String): List<JsonObject> =
        sections
            .getValue(section)
            .jsonArray
            .map { it.jsonObject }
            .also { assertTrue(it.isNotEmpty(), section) }

    private fun JsonObject.name(): String = getValue("name").jsonPrimitive.content

    private fun scheduleOf(e: JsonElement): Schedule =
        e.jsonObject.entries
            .mapNotNull { (k, v) ->
                val day = fromCode<ScheduleDay>(k)
                val slot = fromCode<ScheduleSlot>(v.jsonPrimitive.content)
                if (day != null && slot != null) day to slot else null
            }.toMap()

    private fun run(
        section: String,
        block: (JsonObject) -> JsonElement,
    ): List<DynamicTest> = runNamed(section) { input, _ -> block(input) }

    /** Kao [run], ali `block` dobija i ime vektora (za vektore ciji ulaz se ne moze zadati istim tipom). */
    private fun runNamed(
        section: String,
        block: (JsonObject, String) -> JsonElement,
    ): List<DynamicTest> =
        cases(section).map { case ->
            DynamicTest.dynamicTest(case.name()) {
                val input = case.getValue("input").jsonObject
                val expectedError = case["error"]?.jsonObject
                if (expectedError != null) {
                    val thrown =
                        assertInstanceOf(
                            EngineException::class.java,
                            runCatching { block(input, case.name()) }.exceptionOrNull(),
                            case.name(),
                        )
                    assertEquals(expectedError.getValue("code").jsonPrimitive.content, thrown.code, case.name())
                    assertEquals(expectedError.getValue("message").jsonPrimitive.content, thrown.message, case.name())
                } else {
                    val diffs = JsonComparator.differences(case.getValue("output"), block(input, case.name()))
                    assertTrue(diffs.isEmpty(), "${case.name()}: ${diffs.joinToString("; ")}")
                }
            }
        }

    @TestFactory
    fun constants(): List<DynamicTest> {
        val c = root.getValue("constants").jsonObject

        fun dbl(key: String) = c.getValue(key).jsonPrimitive.double

        fun int(key: String) = c.getValue(key).jsonPrimitive.int
        return listOf(
            DynamicTest.dynamicTest("procenti i brojevi") {
                assertEquals(dbl("PRE_HEAVY_PULL_CAP"), PRE_HEAVY_PULL_CAP)
                assertEquals(dbl("DE_HEAVY_PCT"), DE_HEAVY_PCT)
                assertEquals(dbl("DE_HEAVY_PENALTY_PCT"), DE_HEAVY_PENALTY_PCT)
                assertEquals(int("DE_HEAVY_SETS"), DE_HEAVY_SETS)
                assertEquals(int("PRE_HEAVY_MAX_GAP"), PRE_HEAVY_MAX_GAP)
                assertEquals(int("ELBOW_MIN_EMOM_SEC"), ELBOW_MIN_EMOM_SEC)
                assertEquals(c.getValue("OMITTED_REASON").jsonPrimitive.content, OMITTED_REASON)
            },
            DynamicTest.dynamicTest("DE_HEAVY_MYO") {
                assertEquals(c.getValue("DE_HEAVY_MYO").jsonArray.map { it.jsonPrimitive.double }, DE_HEAVY_MYO)
            },
            DynamicTest.dynamicTest("SCHEDULE_RULES") {
                val r = c.getValue("SCHEDULE_RULES").jsonObject
                assertEquals(
                    ScheduleRules(
                        r.getValue("minUpper").jsonPrimitive.int,
                        r.getValue("maxUpper").jsonPrimitive.int,
                        r.getValue("minLegs").jsonPrimitive.int,
                        r.getValue("maxLegs").jsonPrimitive.int,
                    ),
                    SCHEDULE_RULES,
                )
            },
        )
    }

    @TestFactory
    fun validateScheduleVectors() =
        run("validateSchedule") { i ->
            validateSchedule(
                scheduleOf(i.getValue("schedule")),
                i.getValue("elbowMode").jsonPrimitive.booleanOrNull == true,
            )
            JsonNull
        }

    /**
     * Vektor "slotOrder bez upper dana": skripta za izvoz upisuje u `input.schedule` raspored sa jednim upper danom
     * (`bad[2]`), a funkciju poziva rasporedom bez upper dana (pon = odmor). Zato se za taj vektor koristi stvarno
     * pozvani raspored (zapisano u odluci uz T015).
     */
    private val noUpperSchedule: Schedule =
        mapOf(
            ScheduleDay.PON to ScheduleSlot.ODMOR,
            ScheduleDay.UTO to ScheduleSlot.NOGE,
            ScheduleDay.SRE to ScheduleSlot.ODMOR,
            ScheduleDay.CET to ScheduleSlot.ODMOR,
            ScheduleDay.PET to ScheduleSlot.ODMOR,
            ScheduleDay.SUB to ScheduleSlot.ODMOR,
            ScheduleDay.NED to ScheduleSlot.ODMOR,
        )

    @TestFactory
    fun slotOrderVectors() =
        runNamed("slotOrder") { i, name ->
            val weekStart = checkNotNull(fromCode<ScheduleDay>(i.getValue("weekStart").jsonPrimitive.content))
            val recorded = scheduleOf(i.getValue("schedule"))
            // Vektor "bez upper dana" se prepoznaje po imenu; ostali rasporedi su ispravni.
            val schedule = if (name == NO_UPPER_VECTOR) noUpperSchedule else recorded
            EngineJson.encodeToJsonElement(SlotOrder.serializer(), slotOrder(schedule, weekStart))
        }

    @TestFactory
    fun slotModifiersCapPctVectors() =
        run("slotModifiersCapPct") { i ->
            val caps = EngineJson.decodeFromJsonElement(SlotCaps.serializer(), i.getValue("caps"))
            val q = i.getValue("query").jsonObject
            val query =
                PctQuery(
                    blockKind = checkNotNull(fromCode<BlockKind>(q.getValue("blockKind").jsonPrimitive.content)),
                    exercise = checkNotNull(fromCode<ExerciseCode>(q.getValue("exercise").jsonPrimitive.content)),
                    pattern =
                        q["pattern"]?.takeIf { it !is JsonNull }?.let {
                            fromCode<Pattern>(
                                it.jsonPrimitive.content,
                            )
                        },
                    base =
                        q["base"]?.takeIf { it !is JsonNull }?.let {
                            fromCode<TestCode>(
                                it.jsonPrimitive.content,
                            )
                        },
                    pct = q.getValue("pct").jsonPrimitive.double,
                )
            val hook = slotModifiers(caps).capPct
            JsonObject(
                mapOf(
                    "capPct" to JsonPrimitive(hook?.invoke(query) ?: query.pct),
                    "hasCapPct" to JsonPrimitive(hook != null),
                ),
            )
        }

    @TestFactory
    fun deHeavyBlockVectors() =
        run("deHeavyBlock") { i ->
            val spec = EngineJson.decodeFromJsonElement(BlockSpec.serializer(), i.getValue("spec"))
            val out = deHeavyBlock(spec)
            JsonObject(
                mapOf(
                    "block" to EngineJson.encodeToJsonElement(BlockSpec.serializer(), out),
                    "changed" to JsonPrimitive(out !== spec),
                    "isNearFailureBlock" to JsonPrimitive(isNearFailureBlock(spec)),
                ),
            )
        }

    @TestFactory
    fun deHeavyDayVectors() =
        run("deHeavyDay") { i ->
            EngineJson.encodeToJsonElement(TemplateDay.serializer(), deHeavyDay(dayOf(i)))
        }

    @TestFactory
    fun emomOnlyDayVectors() =
        run("emomOnlyDay") { i ->
            EngineJson.encodeToJsonElement(TemplateDay.serializer(), emomOnlyDay(dayOf(i)))
        }

    @TestFactory
    fun enforceMinEmomVectors() =
        run("enforceMinEmom") { i ->
            val block = EngineJson.decodeFromJsonElement(GeneratedBlock.serializer(), i.getValue("block"))
            val out = enforceMinEmom(block, i.getValue("min").jsonPrimitive.int)
            EngineJson.encodeToJsonElement(GeneratedBlock.serializer(), out)
        }

    @TestFactory
    fun mapWeekVectors() =
        run("mapWeek") { i ->
            val template = i.getValue("template").jsonPrimitive.content
            val index = i.getValue("templateWeek").jsonPrimitive.int
            val week = weekOf(template, i.getValue("source").jsonPrimitive.content, index)
            val o = i.getValue("options").jsonObject
            val options =
                MapWeekOptions(
                    weekStart =
                        o["weekStart"]?.let { checkNotNull(fromCode<ScheduleDay>(it.jsonPrimitive.content)) }
                            ?: ScheduleDay.PON,
                    elbowSlot3EmomOnly = o["elbowSlot3EmomOnly"]?.jsonPrimitive?.booleanOrNull == true,
                )
            val mapped =
                mapWeek(week, scheduleOf(i.getValue("schedule")), i.getValue("weekIndex").jsonPrimitive.int, options)
            EngineJson.encodeToJsonElement(MappedWeek.serializer(), mapped)
        }

    private fun dayOf(input: JsonObject): TemplateDay =
        EngineJson.decodeFromJsonElement(TemplateDay.serializer(), input.getValue("day"))

    private fun weekOf(
        template: String,
        source: String,
        index: Int,
    ): TemplateWeek {
        val list =
            when (source) {
                "deload" -> deloadWeeks(template)
                "bezAZ" -> weeksOf(template, "weeksWithoutAZ")
                else -> weeksOf(template, "weeks")
            }
        return list.first { it.index == index }
    }

    private fun weeksOf(
        template: String,
        key: String,
    ): List<TemplateWeek> = decodeWeeks(Fixtures.jsonObject("parity/templates/$template.json").getValue(key))

    private fun deloadWeeks(template: String): List<TemplateWeek> =
        decodeWeeks(
            Fixtures
                .jsonObject("parity/templates/deload.json")
                .getValue("byTemplate")
                .jsonObject
                .getValue(template)
                .jsonObject
                .getValue("weeks"),
        )

    private fun decodeWeeks(e: JsonElement): List<TemplateWeek> =
        EngineJson.decodeFromJsonElement(ListSerializer(TemplateWeek.serializer()), e)

    private companion object {
        /** Vektor kome fixture belezi raspored `bad[2]`, a TS ga zove rasporedom bez upper dana. */
        const val NO_UPPER_VECTOR = "slotOrder bez upper dana"
    }
}
