package dev.trening.engine.templates

import dev.trening.engine.bases.MINIMUMS
import dev.trening.engine.bases.RIR_BONUS
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayType
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestDaySpec
import dev.trening.engine.model.TestProtocol

// Test nedelja (Sistem 2.2, 2.3), retest (9.5) i lakat varijanta (PRD F2.6, Sistem 13.3); TS `templates/test-week.ts`.

/** Definicija jednog testa (TS `TestDef`). */
data class TestDef(
    val code: TestCode,
    val exercise: ExerciseCode,
    val protocol: TestProtocol,
    /** Kratak naziv za naslov dana. */
    val name: String,
    val paused: Boolean = false,
    val intervalSec: Int? = null,
    val perLeg: Boolean = false,
    /** Vuca: u lakat varijanti se testira sa 2 u rezervi. */
    val pull: Boolean = false,
)

private const val BEEP_Z_SEC = 60
private const val BEEP_S_SEC = 30
private const val BEEP_P_SEC = 45
private const val DAYS_IN_WEEK = 7
private const val BURPI_DAY_INDEX = 2

private fun def(
    code: TestCode,
    exercise: ExerciseCode,
    protocol: TestProtocol,
    name: String,
    paused: Boolean = false,
    intervalSec: Int? = null,
    perLeg: Boolean = false,
    pull: Boolean = false,
): Pair<TestCode, TestDef> = code to TestDef(code, exercise, protocol, name, paused, intervalSec, perLeg, pull)

/** Sistem 2.1, 2.3 (beep: Z 60s, S 30s, P 45s). */
val TEST_DEFS: Map<TestCode, TestDef> =
    linkedMapOf(
        def(TestCode.AZ, ExerciseCode.APSOLUTNI_ZGIB, TestProtocol.MAX, "apsolutni zgib", pull = true),
        def(TestCode.Z, ExerciseCode.ZGIB, TestProtocol.MAX, "zgib", pull = true),
        def(TestCode.Zs, ExerciseCode.ZGIB, TestProtocol.MAX, "zgib sa zastajanjem", paused = true, pull = true),
        def(TestCode.N, ExerciseCode.NEUTRALNI_ZGIB, TestProtocol.MAX, "neutralni zgib", pull = true),
        def(
            TestCode.Ns,
            ExerciseCode.NEUTRALNI_ZGIB,
            TestProtocol.MAX,
            "neutralni zgib sa zastajanjem",
            paused = true,
            pull = true,
        ),
        def(TestCode.A, ExerciseCode.AUSTRALIJSKI_ZGIB, TestProtocol.MAX, "australijski zgib", pull = true),
        def(TestCode.P, ExerciseCode.PROPADANJE, TestProtocol.MAX, "propadanje"),
        def(TestCode.Ps, ExerciseCode.PROPADANJE, TestProtocol.MAX, "propadanje sa zastajanjem", paused = true),
        def(TestCode.S, ExerciseCode.SKLEK, TestProtocol.MAX, "sklek"),
        def(TestCode.B, ExerciseCode.BUGARSKI_CUCANJ, TestProtocol.MAX_60S, "bugarski čučanj", perLeg = true),
        def(TestCode.BUR, ExerciseCode.BURPI, TestProtocol.MAX_60S, "burpi"),
        def(TestCode.BEEP_Z, ExerciseCode.ZGIB, TestProtocol.BEEP, "beep zgib", intervalSec = BEEP_Z_SEC, pull = true),
        def(TestCode.BEEP_S, ExerciseCode.SKLEK, TestProtocol.BEEP, "beep sklek", intervalSec = BEEP_S_SEC),
        def(TestCode.BEEP_P, ExerciseCode.PROPADANJE, TestProtocol.BEEP, "beep propadanje", intervalSec = BEEP_P_SEC),
        def(TestCode.P_GUMA, ExerciseCode.PROPADANJE_GUMA, TestProtocol.MAX, "propadanje sa gumom"),
    )

private fun testDef(code: TestCode): TestDef = TEST_DEFS.getValue(code)

/** Sistem 2.2 / 9.5: dani 1-6, dan 7 odmor. Burpi (BUR) ide na dan 3 (D21-engine). */
private val NORMAL_DAYS: List<List<TestCode>> =
    listOf(
        listOf(TestCode.AZ, TestCode.P, TestCode.A),
        listOf(TestCode.Z, TestCode.Ps),
        listOf(TestCode.Zs, TestCode.B),
        listOf(TestCode.Ns, TestCode.S),
        listOf(TestCode.N, TestCode.BEEP_P),
        listOf(TestCode.BEEP_Z, TestCode.BEEP_S),
    )

/** Lakat varijanta (PRD F2.6): ne testira se AZ, Zs, Ns, P, Ps, beep Z, beep P. */
val ELBOW_EXCLUDED_TESTS: List<TestCode> =
    listOf(
        TestCode.AZ,
        TestCode.Zs,
        TestCode.Ns,
        TestCode.P,
        TestCode.Ps,
        TestCode.BEEP_Z,
        TestCode.BEEP_P,
    )

/** Uputstvo za test (PRD F2.1); [rir] samo u lakat varijanti (vuca sa ponavljanjima u rezervi). */
fun testInstructions(
    code: TestCode,
    rir: Int? = null,
): String {
    val d = testDef(code)
    val ex = getExercise(d.exercise).name
    val parts = mutableListOf<String>()
    when {
        d.protocol == TestProtocol.BEEP ->
            parts +=
                "$ex, beep test: EMOM ${d.intervalSec}s. U 1. intervalu 1 ponavljanje, u 2. 2, u 3. 3 i tako dalje, " +
                "svaki interval jedno više dok ne propustiš seriju. Rezultat = poslednji nivo koji si uspešno završio."

        d.protocol == TestProtocol.MAX_60S ->
            parts +=
                if (d.perLeg) {
                    "$ex: MAX za 60s, posebno leva i desna noga. Upiši slabiju nogu."
                } else {
                    "$ex: MAX za 60s."
                }

        rir != null ->
            parts +=
                "$ex: 1 serija do tehničkog otkaza sa $rir ponavljanja u rezervi" +
                (if (d.paused) ", dozvoljeno zastajanje" else ", bez zastajanja") +
                ". Upiši koliko si uradio, aplikacija dodaje $rir."

        else ->
            parts += "$ex: 1 × MAX ${if (d.paused) "sa zastajanjem (dozvoljeno višenje)" else "bez zastajanja"}."
    }
    if (code == TestCode.AZ) parts += "Ako je manje od 5 ili ne želiš, upiši 0 (plan bez apsolutnog zgiba)."
    val min = MINIMUMS[code]
    if (min != null && d.protocol == TestProtocol.MAX) {
        parts += "Ako uradiš manje od $min, ponovi test sa gumom i upiši oznaku gume (ista guma ide kroz ceo ciklus)."
    }
    return parts.joinToString(" ")
}

private fun testBlock(
    code: TestCode,
    rir: Int?,
): BlockSpec.Test {
    val d = testDef(code)
    return BlockSpec.Test(
        test = code,
        exercise = d.exercise,
        protocol = d.protocol,
        intervalSec = d.intervalSec,
        paused = if (d.paused) true else null,
        perLeg = if (d.perLeg) true else null,
        rir = rir,
        text = testInstructions(code, rir),
    )
}

private fun testDay(
    day: Int,
    tests: List<TestCode>,
    rirFor: (TestCode) -> Int?,
    weekday: ScheduleDay? = null,
): TestDaySpec =
    TestDaySpec(
        day = day,
        weekday = weekday,
        dayType = DayType.TEST,
        title = "Testovi: ${tests.joinToString(", ") { testDef(it).name }}",
        tests = tests,
        blocks = tests.map { testBlock(it, rirFor(it)) },
    )

private fun restDay(
    day: Int,
    kind: TestWeekKind,
    weekday: ScheduleDay? = null,
): TestDaySpec {
    val text =
        if (kind == TestWeekKind.RETEST) {
            "Odmor. Proveri rezultate i zaključaj nove maxeve (sledeći ciklus)."
        } else {
            "Odmor. Proveri rezultate i zaključaj maxeve."
        }
    return TestDaySpec(
        day = day,
        weekday = weekday,
        dayType = DayType.ODMOR,
        title = "Odmor",
        tests = emptyList(),
        blocks = if (day == DAYS_IN_WEEK) listOf(BlockSpec.Tekst(text)) else emptyList(),
    )
}

/** Da li je dan rasporeda `a` neposredno pre `b` (sa prelazom ned -> pon). */
private fun consecutive(
    a: Int,
    b: Int,
): Boolean = (a + 1) % DAYS_IN_WEEK == b || (b + 1) % DAYS_IN_WEEK == a

/**
 * Lakat raspodela (PRD F2.6, D21-engine): vuca (Z, A, N, sa 2 u rezervi) ide redom po upper slotovima
 * (Z na slot 1), S na slot 1, B i BUR na slot 2, beep S na poslednji slot. Ostali dani su odmor.
 * Dva dana sa testom vuce nikad nisu zaredom (inace `EngineException("invalid_schedule")`).
 */
private fun elbowWeek(
    schedule: Schedule,
    includeBurpi: Boolean,
    kind: TestWeekKind,
): List<TestDaySpec> {
    val days = ScheduleDay.entries
    val slots = days.withIndex().filter { (_, d) -> schedule[d] == ScheduleSlot.UPPER }
    val k = slots.size
    if (k == 0) throw EngineException("invalid_schedule", "Raspored nema upper dan za testove")
    val bySlot = List(k) { mutableListOf<TestCode>() }
    listOf(TestCode.Z, TestCode.A, TestCode.N).forEachIndexed { i, t -> bySlot[i % k] += t }
    bySlot[0] += TestCode.S
    val mid = minOf(1, k - 1)
    bySlot[mid] += TestCode.B
    if (includeBurpi) bySlot[mid] += TestCode.BUR
    bySlot[k - 1] += TestCode.BEEP_S

    val pullDays = slots.filterIndexed { si, _ -> bySlot[si].any { testDef(it).pull } }.map { it.index }
    for (a in pullDays.indices) {
        for (b in a + 1 until pullDays.size) {
            if (consecutive(pullDays[a], pullDays[b])) {
                throw EngineException(
                    "invalid_schedule",
                    "Testovi vuče bi bili dva dana zaredom (${days[pullDays[a]].code}, ${days[pullDays[b]].code})",
                )
            }
        }
    }

    val rir: (TestCode) -> Int? = { if (testDef(it).pull) RIR_BONUS else null }
    return days.mapIndexed { i, d ->
        val si = slots.indexOfFirst { it.value == d }
        if (si >= 0) testDay(i + 1, bySlot[si].toList(), rir, d) else restDay(i + 1, kind, d)
    }
}

/**
 * Test nedelja ili retest (7 dana). Normalna varijanta: Sistem 2.2 (retest 9.5 ima isti redosled) i ne zavisi od
 * rasporeda, pa su cetiri varijante (test/retest x burpi) izgradjene jednom. Burpi 60s se dodaje samo ako je
 * (sledeci) cilj izdrzljivost. Lakat varijanta: PRD F2.6.
 */
object TestWeekTemplate : TestWeekSource {
    private val normalWeeks: Map<Pair<TestWeekKind, Boolean>, List<TestDaySpec>> by lazy {
        buildMap {
            for (kind in TestWeekKind.entries) {
                for (burpi in listOf(false, true)) {
                    val days =
                        NORMAL_DAYS.mapIndexed { i, tests ->
                            val withBurpi = if (i == BURPI_DAY_INDEX && burpi) tests + TestCode.BUR else tests
                            testDay(i + 1, withBurpi, { null })
                        }
                    put(kind to burpi, days + restDay(DAYS_IN_WEEK, kind))
                }
            }
        }
    }

    override fun days(options: TestWeekOptions): List<TestDaySpec> {
        val goal = if (options.kind == TestWeekKind.RETEST) options.nextGoal else options.goal
        val includeBurpi = goal == Goal.IZDRZLJIVOST
        if (options.elbowMode) {
            val schedule =
                options.schedule ?: throw EngineException("invalid_spec", "Lakat test nedelja traži raspored")
            return elbowWeek(schedule, includeBurpi, options.kind)
        }
        return normalWeeks.getValue(options.kind to includeBurpi)
    }
}
