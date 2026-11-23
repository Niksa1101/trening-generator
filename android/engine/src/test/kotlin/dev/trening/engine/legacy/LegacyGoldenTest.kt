package dev.trening.engine.legacy

import dev.trening.engine.bases.maxTable
import dev.trening.engine.blocks.expandBlocks
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.holds
import dev.trening.engine.model.intOrNull
import dev.trening.engine.rest.RestValue
import dev.trening.engine.rest.formatRest
import dev.trening.engine.templates.Templates
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Golden
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import kotlin.math.abs

@Golden
class LegacyGoldenTest {
    private val fixtureJson = Json { ignoreUnknownKeys = true }

    @TestFactory
    fun `golden days and documented exceptions`(): List<DynamicTest> =
        listOf(TemplateId.LETNJI, TemplateId.BEAST, TemplateId.ZIMSKI).flatMap { template ->
            val fixture = load(template)
            val templates = Templates.getTemplate(template)
            val coordinates = templates.flatMap { week -> week.days.map { week.index to it.day } }
            assertEquals(coordinates, fixture.days.map { it.week to it.day }, template.code)
            val maxes = maxTable(fixture.maxes)

            fixture.days.map { day ->
                DynamicTest.dynamicTest("${template.code} D${day.planDay ?: day.abs} (${day.week}/${day.day})") {
                    val spec = templates.single { it.index == day.week }.days.single { it.day == day.day }
                    val expanded = expandBlocks(spec.blocks, maxes, ExpandContext(template = template))
                    val (placeholders, blocks) =
                        expanded.partition {
                            it.meta[MetaKeys.PLACEHOLDER]?.jsonPrimitive?.booleanOrNull ==
                                true
                        }
                    day.placeholders?.let { expected ->
                        assertEquals(
                            expected,
                            placeholders.map { Placeholder(it.kind.code, it.meta.intOrNull(MetaKeys.LEVEL)) },
                        )
                    }
                    assertEquals(day.data.size, blocks.size, "broj blokova")
                    assertEquals(
                        day.expected,
                        blocks.zip(day.expected).map { (block, expected) ->
                            block.normalized(expected, template)
                        },
                    )
                    val exceptions = fixture.exceptions.filter { it.belongsTo(day) }
                    assertExceptions(day, exceptions)
                }
            } +
                DynamicTest.dynamicTest("${template.code}: svi izuzeci pripadaju tacno jednom danu") {
                    for (exception in fixture.exceptions) {
                        assertEquals(1, fixture.days.count { exception.belongsTo(it) }, exception.reason)
                    }
                }
        }

    @Test
    fun `AT25 Zimski D36 do D49 ima 12 MAXXING dana bez faze Intenzitet`() {
        val weeks = Templates.getTemplate(TemplateId.ZIMSKI)
        assertEquals(
            listOf("adaptation", "adaptation", "endurance", "endurance", "maxxing", "maxxing"),
            weeks.map { it.phase },
        )
        val fixture = load(TemplateId.ZIMSKI)
        assertEquals(36, fixture.days.size)
        assertEquals(
            (36..49).filterNot { it == 42 || it == 49 },
            fixture.days.filter { it.week in 6..7 }.map { it.abs },
        )
        assertEquals(45, fixture.exceptions.count { it.abs in 36..49 })
    }

    private fun load(template: TemplateId): Fixture =
        fixtureJson.decodeFromString(Fixtures.text("golden/${template.code}.json"))

    private fun assertExceptions(
        day: Day,
        exceptions: List<ExceptionEntry>,
    ) {
        // Prepisujemo iskljucivo vrednosti na dokumentovanim koordinatama i zatim poredimo ceo dan.
        val corrected = day.data.toMutableList()
        for (exception in exceptions) {
            assertTrue(exception.reason.isNotBlank())
            val before = corrected[exception.block]
            val expected = day.expected[exception.block]
            val description = "blok ${exception.block}: ${exception.reason}"
            corrected[exception.block] =
                if (exception.field == "rest") {
                    assertEquals(JsonPrimitive(before.rest), exception.data, description)
                    assertEquals(JsonPrimitive(expected.rest), exception.generated, description)
                    assertNotEquals(before.rest, expected.rest, description)
                    before.copy(rest = expected.rest)
                } else {
                    val index = exception.item ?: 0
                    val items = before.items.toMutableList()
                    val previous = items[index]
                    val target = expected.items[index]
                    val set = exception.set
                    if (set == null) {
                        assertDifference(previous, target, exception, description)
                        items[index] = target
                    } else {
                        val scheme = previous.jsonArray.toMutableList()
                        val next = target.jsonArray[set]
                        assertDifference(scheme[set], next, exception, description)
                        scheme[set] = next
                        items[index] = JsonArray(scheme)
                    }
                    before.copy(items = items)
                }
        }
        assertEquals(day.expected, corrected, "odstupanja moraju biti iscrpno dokumentovana")
    }

    private fun assertDifference(
        before: JsonElement,
        after: JsonElement,
        exception: ExceptionEntry,
        description: String,
    ) {
        assertEquals(before, exception.data, description)
        exception.generated?.let { assertEquals(after, it, description) }
        assertEquals(1, abs(before.jsonPrimitive.int - after.jsonPrimitive.int), description)
    }

    private fun GeneratedBlock.normalized(
        expected: Block,
        template: TemplateId,
    ): Block =
        Block(
            items = items.map { it.normalized() },
            rest = if (template == TemplateId.LETNJI) letnjiRest() else legacyRest(),
            sets = sets.takeIf { expected.sets != null },
            tail = meta[MetaKeys.MYO_TAIL]?.jsonArray,
            hold = meta.holds?.let { "${it.code} ${it.sec}" },
        )

    private fun GeneratedItem.normalized(): JsonElement =
        when {
            durationSec != null -> buildJsonObject { put("sec", durationSec) }
            note == "MAX" -> JsonPrimitive("MAX")
            note == "do otkaza" -> JsonPrimitive("otkaz")
            reps != null -> JsonPrimitive(reps)
            else -> JsonArray(repsScheme.orEmpty().map(::JsonPrimitive))
        }

    private fun GeneratedBlock.letnjiRest(): String =
        formatRest(RestValue(restKind, restSec, meta.intOrNull(MetaKeys.REST_MAX_SEC), restPerRepSec), emomIntervalSec)

    private fun GeneratedBlock.legacyRest(): String =
        when (restKind) {
            RestKind.FIKSNA -> {
                val max = meta.intOrNull(MetaKeys.REST_MAX_SEC)
                if (max != null && max != restSec) "$restSec-$max" else "$restSec"
            }
            RestKind.DO -> "do $restSec"
            RestKind.MINIMALNA -> "min"
            RestKind.EMOM -> "emom $emomIntervalSec"
            RestKind.PO_PONAVLJANJU ->
                "talas " +
                    meta[MetaKeys.GROUP_REST_SEC]?.jsonArray.orEmpty().joinToString("/") { it.jsonPrimitive.content }
            RestKind.ACTIVE_REST -> restSec?.let { "active $it" } ?: "active"
            RestKind.NEMA -> ""
        }

    @Serializable
    private data class Fixture(
        val maxes: Map<TestCode, Int>,
        val days: List<Day>,
        val exceptions: List<ExceptionEntry>,
    )

    @Serializable
    private data class Day(
        val abs: Int? = null,
        val planDay: Int? = null,
        val week: Int,
        val day: Int,
        val data: List<Block>,
        val expected: List<Block>,
        val placeholders: List<Placeholder>? = null,
    )

    @Serializable
    private data class Block(
        val items: List<JsonElement>,
        val rest: String,
        val sets: Int? = null,
        val tail: JsonArray? = null,
        val hold: String? = null,
    )

    @Serializable
    private data class Placeholder(
        val kind: String,
        val level: Int?,
    )

    @Serializable
    private data class ExceptionEntry(
        val abs: Int? = null,
        val week: Int? = null,
        val day: Int? = null,
        val block: Int,
        val item: Int? = null,
        val set: Int? = null,
        val field: String? = null,
        val data: JsonElement,
        val generated: JsonElement? = null,
        val reason: String,
    ) {
        fun belongsTo(candidate: Day): Boolean =
            if (abs !=
                null
            ) {
                candidate.planDay == null && abs == candidate.abs
            } else {
                week == candidate.week &&
                    day == candidate.day
            }
    }
}
