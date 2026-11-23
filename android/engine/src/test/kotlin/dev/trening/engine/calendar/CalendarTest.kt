package dev.trening.engine.calendar

import dev.trening.engine.legacy.CycleCalendarWeek
import dev.trening.engine.legacy.cycleCalendar
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonParity
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory
import java.time.LocalDate

/** Port `calendar.test.ts` + vektori `units.json` -> `calendar` (TS 1.1.0). */
class CalendarTest {
    private fun d(iso: String): LocalDate = LocalDate.parse(iso)

    private fun invalidDate(block: () -> Any?) {
        val e = assertThrows(EngineException::class.java) { block() }
        assertEquals("invalid_date", e.code)
    }

    /** H. Hinnant `days_from_civil`, kao u TS-u: nezavisna provera `toEpochDay`. */
    private fun daysFromCivil(
        y: Int,
        m: Int,
        d: Int,
    ): Int {
        val yy = if (m <= 2) y - 1 else y
        val era = Math.floorDiv(yy, 400)
        val yoe = yy - era * 400
        val mp = (m + 9) % 12
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097 + doe - 719468
    }

    // --- paritet (units.json)

    @TestFactory
    @Parity
    fun `vektori iz units json`(): List<DynamicTest> {
        val cases =
            Fixtures
                .jsonObject("parity/units.json")
                .getValue("sections")
                .jsonObject
                .getValue("calendar")
                .jsonArray
                .map { it.jsonObject }
        assertTrue(cases.size >= 50, "Ocekivano bar 50 vektora, nadjeno ${cases.size}")
        return cases.map { case ->
            DynamicTest.dynamicTest(case.getValue("name").jsonPrimitive.content) { runVector(case) }
        }
    }

    private fun evaluate(input: JsonObject): Any {
        val iso = input["iso"]?.jsonPrimitive?.content.orEmpty()
        return when (val fn = input.getValue("fn").jsonPrimitive.content) {
            "toDayNumber" -> toDayNumber(iso)
            "weekdayIndex" -> weekdayIndex(iso)
            "weekdayOf" -> weekdayOf(iso).code
            "fromDayNumber" -> fromDayNumber(input.getValue("n").jsonPrimitive.int)
            "addDays" -> addDays(iso, input.getValue("days").jsonPrimitive.int)
            "diffDays" -> diffDays(input.getValue("a").jsonPrimitive.content, input.getValue("b").jsonPrimitive.content)
            "cycleCalendar" -> cycleCalendarJson(input)
            else -> error("Nepoznata funkcija u vektoru: $fn")
        }
    }

    /** `cycleCalendar` vektor: kalendar iz `buildCalendar` kao JSON niz (poredi se sa TS izlazom). */
    private fun cycleCalendarJson(input: JsonObject): JsonElement =
        EngineJson.encodeToJsonElement(
            ListSerializer(CycleCalendarWeek.serializer()),
            cycleCalendar(
                goal = Goal.entries.first { it.code == input.getValue("goal").jsonPrimitive.content },
                startDate = input.getValue("startDate").jsonPrimitive.content,
                elbowMode = input.getValue("elbowMode").jsonPrimitive.boolean,
                template =
                    input["template"]?.jsonPrimitive?.content?.let { code ->
                        TemplateId.entries.first { it.code == code }
                    },
            ),
        )

    private fun runVector(case: JsonObject) {
        val input = case.getValue("input").jsonObject
        val error = case["error"]?.jsonObject
        if (error != null) {
            val e = assertThrows(EngineException::class.java) { evaluate(input) }
            assertEquals(error.getValue("code").jsonPrimitive.content, e.code)
            assertEquals(error.getValue("message").jsonPrimitive.content, e.message)
        } else {
            val actual = evaluate(input)
            if (actual is JsonElement) {
                JsonParity.assertEqual(case.getValue("name").jsonPrimitive.content, case.getValue("output"), actual)
                return
            }
            val expected = case.getValue("output").jsonPrimitive
            assertEquals(if (actual is Int) expected.int else expected.content, actual)
        }
    }

    // --- port calendar.test.ts

    @Test
    fun `broj dana od epohe i nazad`() {
        assertEquals(0, toDayNumber("1970-01-01"))
        assertEquals(11017, toDayNumber("2000-03-01"))
        assertEquals("2000-03-01", fromDayNumber(11017))
        assertEquals("1969-12-31", fromDayNumber(-1))
    }

    @Test
    fun `prelazi meseca, godine i prestupne godine`() {
        assertEquals("2027-01-04", addDays("2026-12-28", 7))
        assertEquals("2028-02-29", addDays("2028-02-28", 1))
        assertEquals("2027-03-01", addDays("2027-02-28", 1))
        assertEquals("2100-03-01", addDays("2100-02-28", 1))
        assertEquals("2000-02-29", addDays("2000-02-28", 1))
        assertEquals("2026-03-30", addDays("2026-03-29", 1)) // DST u Evropi ne utice
        assertEquals(69, diffDays("2026-11-16", "2027-01-24"))
    }

    @Test
    fun `krug 1600-2400 poredi se sa nezavisnom implementacijom`() {
        val first = toDayNumber("1600-01-01")
        val last = toDayNumber("2400-12-31")
        for (n in first..last) {
            val date = dateOfDayNumber(n)
            assertEquals(n, daysFromCivil(date.year, date.monthValue, date.dayOfMonth), "$date")
            assertEquals(n, toDayNumber(fromDayNumber(n)), "$date")
        }
    }

    @Test
    fun `dan u nedelji (pon = 0)`() {
        assertEquals(ScheduleDay.PON, weekdayOf("2026-11-16"))
        assertEquals(ScheduleDay.SRE, weekdayOf("2026-11-11"))
        assertEquals(ScheduleDay.CET, weekdayOf("1970-01-01"))
        assertEquals(6, weekdayIndex("2026-11-22"))
        assertEquals(ScheduleDay.PON, weekdayOf("1969-12-29"))
    }

    @Test
    fun `odbija neispravne datume`() {
        for (bad in listOf("2026-1-01", "2026-13-01", "2026-02-29", "2026-04-31", "2026-00-10", "2026-01-00", "x")) {
            invalidDate { toDayNumber(bad) }
        }
        invalidDate { parseIsoDate("2026-02-30 ") }
        invalidDate { parseIsoDate("") }
    }

    // --- LocalDate sloj

    @Test
    fun `nedelja pocinje ponedeljkom`() {
        // Nedelja 2026-11-16 (pon) ... 2026-11-22 (ned): indeksi 0..6, sledeci ponedeljak opet 0.
        val monday = d("2026-11-16")
        val days = (0..7).map { weekdayIndex(addDays(monday, it)) }
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 0), days)
        assertEquals(ScheduleDay.entries, (0..6).map { weekdayOf(addDays(monday, it)) })
        assertEquals(ScheduleDay.NED, weekdayOf(d("2026-11-22")))
    }

    @Test
    fun `LocalDate preklopi daju isto kao string preklopi`() {
        val a = d("2026-12-28")
        val b = d("2027-01-04")
        assertEquals(toDayNumber("2026-12-28"), toDayNumber(a))
        assertEquals(toDayNumber(a), a.toEpochDay().toInt())
        assertEquals(b, addDays(a, 7))
        assertEquals(addDays("2026-12-28", 7), formatIsoDate(addDays(a, 7)))
        assertEquals(7, diffDays(a, b))
        assertEquals(-7, diffDays(b, a))
        assertEquals(diffDays("2026-12-28", "2027-01-04"), diffDays(a, b))
        assertEquals(weekdayIndex("2026-12-28"), weekdayIndex(a))
        assertEquals(weekdayOf("2026-12-28"), weekdayOf(a))
        assertEquals(a, dateOfDayNumber(toDayNumber(a)))
        assertEquals(a, parseIsoDate("2026-12-28"))
    }

    @Test
    fun `prelaz meseca i godine unazad i unapred`() {
        assertEquals(d("2025-12-31"), addDays(d("2026-01-01"), -1))
        assertEquals(d("2024-02-29"), addDays(d("2024-03-01"), -1))
        assertEquals(366, diffDays(d("2024-01-01"), d("2025-01-01")))
        assertEquals(365, diffDays(d("2025-01-01"), d("2026-01-01")))
        assertEquals("2026-01-01", addDays("2025-12-31", 1))
    }

    @Test
    fun `format dopunjava godinu nulama`() {
        assertEquals("0001-01-01", formatIsoDate(LocalDate.of(1, 1, 1)))
        assertEquals("0000-02-29", fromDayNumber(toDayNumber("0000-02-29")))
        assertEquals("9999-12-31", addDays("9999-12-30", 1))
    }
}
