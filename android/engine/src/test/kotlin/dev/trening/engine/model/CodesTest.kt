package dev.trening.engine.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Kodovi enum-a su isti kao TS (`catalog.json` -> `enums`), DB 2.1 i `@SerialName` (D100). */
class CodesTest {
    private val enums =
        ModelFixtureSupport
            .load("parity/catalog.json")
            .jsonObject
            .getValue("enums")
            .jsonObject

    private fun tsCodes(name: String): List<String> = enums.getValue(name).jsonArray.map { it.jsonPrimitive.content }

    /** `v2Extra`: vrednosti koje v2 (DB 2.1, T009) dodaje posle TS kodova. */
    private inline fun <reified E> check(
        tsName: String,
        v2Extra: List<String> = emptyList(),
    ) where E : Enum<E>, E : Coded {
        val codes = enumValues<E>().map { it.code }
        assertEquals(tsCodes(tsName) + v2Extra, codes, tsName)
        assertEquals(codes.size, codes.toSet().size, "$tsName: kodovi su jedinstveni")
        // @SerialName svake vrednosti je njen code.
        val descriptor = serializer<E>().descriptor
        assertEquals(codes, (0 until descriptor.elementsCount).map(descriptor::getElementName), tsName)
        // Citanje i pisanje JSON-a je po kodu.
        for (e in enumValues<E>()) {
            assertEquals("\"${e.code}\"", EngineJson.encodeToString(serializer<E>(), e))
            assertEquals(e, EngineJson.decodeFromString(serializer<E>(), "\"${e.code}\""))
            assertEquals(e, fromCode<E>(e.code))
        }
        assertNull(fromCode<E>("nepostojeci_kod"))
    }

    @Test
    fun `enum-i iz types ts imaju iste kodove i redosled`() {
        check<TestCode>("TEST_CODES")
        check<Goal>("GOALS")
        check<TemplateId>("TEMPLATE_IDS")
        check<MaxSource>("MAX_SOURCES")
        check<ElbowPhase>("ELBOW_PHASES")
        check<DipsPhase>("DIPS_PHASES")
        check<BlockKind>("BLOCK_KINDS")
        check<RestKind>("REST_KINDS")
        check<WeekKind>("WEEK_KINDS", listOf("taper", "reaktivni_deload", "bridge", "pauza", "kalibracija"))
        check<DayType>("DAY_TYPES")
        check<DayRole>("DAY_ROLES")
        check<Pattern>("PATTERNS")
        check<ScheduleDay>("SCHEDULE_DAYS")
        check<ScheduleSlot>("SCHEDULE_SLOTS")
        check<TestProtocol>("TEST_PROTOCOLS", listOf("submaks_rir", "kalibracija"))
        check<ExerciseCode>("EXERCISE_CODES", listOf("odrucenje_bucicama"))
        check<ExerciseFamily>("EXERCISE_FAMILIES", listOf("akcesorija"))
        check<Grip>("GRIPS")
    }

    @Test
    fun `ostali enum-i`() {
        assertEquals(listOf("30X0", "20X0"), TempoCode.entries.map { it.code })
        assertEquals(listOf("TH", "BH"), HoldCode.entries.map { it.code })
        assertEquals(listOf("lestvica", "piramida"), SeriesShape.entries.map { it.code })
        assertEquals(listOf("silazna", "puna", "lestvica"), PyramidKind.entries.map { it.code })
        assertEquals(listOf("reps", "sec", "tekst"), DoseUnit.entries.map { it.code })
        assertEquals(TempoCode.T30X0, EngineJson.decodeFromString(serializer<TempoCode>(), "\"30X0\""))
    }

    @Test
    fun `DB 2_1 - v1 enum-i (D100)`() {
        assertEquals(
            listOf("AZ", "Z", "Zs", "N", "Ns", "A", "P", "Ps", "S", "B", "BUR", "BEEP_Z", "BEEP_S", "BEEP_P", "P_GUMA"),
            TestCode.entries.map { it.code },
        )
        assertEquals(listOf("max", "izdrzljivost", "izgled"), Goal.entries.map { it.code })
        assertEquals(listOf("zimski", "beast", "letnji"), TemplateId.entries.map { it.code })
        assertEquals(
            listOf("test", "trening", "lakat_deload", "deload", "retest"),
            WeekKind.entries.take(5).map { it.code },
        )
        assertEquals(listOf("upper", "noge", "odmor", "test"), DayType.entries.map { it.code })
        assertEquals(listOf("L0", "L1", "L2", "L3", "L4"), ElbowPhase.entries.map { it.code })
        assertEquals(listOf("P0", "P1", "P2", "P3", "P4"), DipsPhase.entries.map { it.code })
        assertEquals(
            listOf(
                "fiksna",
                "do",
                "minimalna",
                "emom",
                "po_ponavljanju",
                "active_rest",
                "nema",
            ),
            RestKind.entries.map {
                it.code
            },
        )
        assertEquals(22, BlockKind.entries.size)
        assertTrue(BlockKind.entries.any { it.code == "th_bh" } && BlockKind.entries.any { it.code == "penalty" })
        assertNotNull(fromCode<ScheduleDay>("pon"))
    }

    @Test
    fun `raspored - kljucevi mape su kodovi dana, redosled je ponedeljak prvi`() {
        assertEquals(ScheduleDay.PON, ScheduleDay.entries.first())
        val schedule: Schedule = ScheduleDay.entries.associateWith { ScheduleSlot.UPPER }
        val json = EngineJson.encodeToString(serializer<Schedule>(), schedule)
        assertTrue(json.startsWith("{\"pon\":\"upper\",\"uto\""), json)
        assertEquals(schedule, EngineJson.decodeFromString(serializer<Schedule>(), json))
        val list: KSerializer<List<TestCode>> = ListSerializer(serializer())
        assertEquals(listOf(TestCode.AZ, TestCode.Zs), EngineJson.decodeFromString(list, "[\"AZ\",\"Zs\"]"))
    }
}
