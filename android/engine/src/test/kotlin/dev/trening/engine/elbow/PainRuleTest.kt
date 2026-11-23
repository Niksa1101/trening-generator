package dev.trening.engine.elbow

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.Side
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.Golden
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/** Pravilo bola i `proposePhase`: vektori `elbow.json` i `units.json`, po jedan slucaj za svaki red Sistema 13.4. */
@Golden
class PainRuleTest {
    private fun logsOf(
        i: JsonObject,
        key: String,
    ) = EngineJson.decodeFromJsonElement(ListSerializer(PainLogEntry.serializer()), i.getValue(key))

    private fun kindOf(i: JsonObject): PhaseKind =
        EngineJson.decodeFromJsonElement(PhaseKind.serializer(), i.getValue("kind"))

    // --- paritet

    @TestFactory
    @Parity
    fun classifyTrainingVectors() =
        ElbowVectors.run("classifyTraining") { i ->
            EngineJson.encodeToJsonElement(
                PhaseDecisionKind.serializer(),
                classifyTraining(
                    i.getValue("during").jsonPrimitive.intOrNull,
                    i.getValue("nextDay").jsonPrimitive.intOrNull,
                ),
            )
        }

    @TestFactory
    @Parity
    fun trainingPainsVectors() =
        ElbowVectors.run("trainingPains") { i ->
            EngineJson.encodeToJsonElement(
                ListSerializer(TrainingPain.serializer()),
                trainingPains(logsOf(i, "logs"), kindOf(i)),
            )
        }

    @TestFactory
    @Parity
    fun worstTrainingVectors() =
        ElbowVectors.run("worstTraining") { i ->
            val worst = worstTraining(trainingPains(logsOf(i, "logs"), kindOf(i)))
            if (worst == null) JsonNull else EngineJson.encodeToJsonElement(TrainingPain.serializer(), worst)
        }

    /** `reason` je srpski tekst koji gradi `:app` (D143); model nosi samo strukturu, pa se tekst u poredjenju preskace. */
    private val ignoreReason = JsonComparator.DEFAULT_IGNORED + "\$[*].reason"
    private val incompleteLegacyCases =
        setOf("proposePhase: samo tokom (bez sutradan)", "proposePhase: samo sutradan")

    private fun proposals(input: JsonObject): List<PhaseProposal> {
        val options = EngineJson.decodeFromJsonElement(ProposeOptions.serializer(), input.getValue("options"))
        val history =
            EngineJson.decodeFromJsonElement(
                ListSerializer(PhaseHistoryEntry.serializer()),
                input.getValue("history"),
            )
        return proposePhase(logsOf(input, "painLogs"), history, input.getValue("today").jsonPrimitive.content, options)
    }

    private fun runPropose(
        vectors: List<JsonObject>,
        label: String,
    ): List<DynamicTest> =
        vectors.map { case ->
            val name = case.getValue("name").jsonPrimitive.content
            DynamicTest.dynamicTest("$label $name") {
                val i = case.getValue("input").jsonObject
                val error = case["error"]?.jsonObject
                val call = { EngineJson.encodeToJsonElement(ListSerializer(PhaseProposal.serializer()), proposals(i)) }
                if (error == null) {
                    val diffs = JsonComparator.differences(case.getValue("output"), call(), ignoreReason)
                    assertTrue(diffs.isEmpty(), "$name: ${diffs.joinToString("; ")}")
                } else {
                    val thrown = runCatching { call() }.exceptionOrNull()
                    if (thrown is EngineException) {
                        assertEquals(error.getValue("code").jsonPrimitive.content, thrown.code, name)
                        assertEquals(error.getValue("message").jsonPrimitive.content, thrown.message, name)
                    } else {
                        // Razlomljen skor: `score` je `Int`, pa ulaz odbija dekoder, bez TS poruke.
                        assertTrue(thrown is SerializationException && name.contains("razlomljen"), "$name: $thrown")
                    }
                }
            }
        }

    @TestFactory
    @Parity
    fun proposePhaseVectors(): List<DynamicTest> =
        runPropose(
            ElbowVectors.cases("proposePhase").filterNot {
                it.getValue("name").jsonPrimitive.content in
                    incompleteLegacyCases
            },
            "elbow.json",
        )

    @TestFactory
    fun at12RequiresBothPainLogs(): List<DynamicTest> {
        val cases = ElbowVectors.cases("proposePhase").associateBy { it.getValue("name").jsonPrimitive.content }
        return incompleteLegacyCases.map { name ->
            DynamicTest.dynamicTest("AT12 $name") {
                val case = cases.getValue(name)
                val legacy = case.getValue("output").jsonArray
                assertEquals(
                    listOf("napred", "napred"),
                    legacy.map {
                        it.jsonObject
                            .getValue("decision")
                            .jsonPrimitive.content
                    },
                )
                assertTrue(proposals(case.getValue("input").jsonObject).isEmpty())
            }
        }
    }

    @TestFactory
    @Parity
    fun proposePhaseUnitVectors(): List<DynamicTest> {
        val cases =
            Fixtures
                .jsonObject("parity/units.json")
                .getValue("sections")
                .jsonObject
                .getValue("proposePhase")
                .jsonArray
                .map { it.jsonObject }
        assertTrue(cases.isNotEmpty())
        return runPropose(cases, "units.json")
    }

    // --- Sistem 13.4: po jedan slucaj za svaki red tabele

    private var nextId = 0

    /** Unosi jednog treninga (`tokom` i/ili `sutradan`). */
    private fun training(
        day: String,
        date: String,
        during: Int?,
        nextDay: Int?,
        exercise: ExerciseCode? = null,
        arm: Side = Side.LEVI,
        side: PainLocation = PainLocation.SPOLJA,
    ): List<PainLogEntry> =
        listOfNotNull(
            during?.let { PainLogEntry("d${nextId++}", day, date, PainMoment.TOKOM, arm, side, it, exercise) },
            nextDay?.let { PainLogEntry("n${nextId++}", day, date, PainMoment.SUTRADAN, arm, side, it, exercise) },
        )

    private val opts = ProposeOptions(startDate = "2026-11-23")

    /** Dva dobra treninga (<= 3 / isto) + `third`; 14 dana i 3 treninga od 23.11. do 7.12. */
    private fun window(third: List<PainLogEntry>): List<PainLogEntry> =
        training("w0", "2026-11-23", 2, 2) + training("w1", "2026-11-30", 3, 3) + third

    private fun l(
        logs: List<PainLogEntry>,
        today: String = "2026-12-07",
        history: List<PhaseHistoryEntry> = emptyList(),
        options: ProposeOptions = opts,
    ): PhaseProposal? = proposePhase(logs, history, today, options).firstOrNull { it.kind == PhaseKind.L }

    @Test
    fun `red 1 tokom najvise 3 i sutradan isto ili bolje vodi napred`() {
        val p = checkNotNull(l(window(training("w2", "2026-12-07", 3, 2))))
        assertEquals(PhaseDecisionKind.NAPRED, p.decision)
        assertEquals("L0", p.from)
        assertEquals("L1", p.to)
        assertEquals(3, p.trainings)
        assertEquals("2026-11-23", p.windowStart)
    }

    @Test
    fun `red 2 tokom 4 ili 5 ponavlja fazu`() {
        for (score in listOf(4, 5)) {
            val p = checkNotNull(l(window(training("w2", "2026-12-07", score, score))))
            assertEquals(PhaseDecisionKind.PONOVI, p.decision, "tokom $score")
            assertEquals("L0", p.to)
        }
    }

    @Test
    fun `red 3 sutradan malo gore ponavlja fazu`() {
        val p = checkNotNull(l(window(training("w2", "2026-12-07", 2, 3))))
        assertEquals(PhaseDecisionKind.PONOVI, p.decision)
        assertEquals("L0", p.to)
        // 1-2 gore: "malo gore, prodje do podne".
        assertEquals(PhaseDecisionKind.PONOVI, classifyTraining(1, 2))
    }

    @Test
    fun `red 4 tokom preko 5 ili sutradan preko 5 vodi nazad odmah`() {
        val history = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L2, "2026-12-01"))
        // Samo jedan trening i 4 dana: nazad ne ceka 14 dana ni 3 treninga.
        val cases = listOf(training("a", "2026-12-04", 6, null), training("a", "2026-12-04", null, 6))
        for (logs in cases) {
            val p = checkNotNull(l(logs, "2026-12-05", history))
            assertEquals(PhaseDecisionKind.NAZAD, p.decision)
            assertEquals("L2", p.from)
            assertEquals("L1", p.to)
            assertEquals("2026-12-01", p.windowStart)
        }
    }

    @Test
    fun `red 5 sutradan gore za 3 ili vise vodi nazad`() {
        val p = checkNotNull(l(window(training("w2", "2026-12-07", 1, 4))))
        assertEquals(PhaseDecisionKind.NAZAD, p.decision)
        assertEquals("L0", p.to)
        assertEquals(PhaseDecisionKind.NAZAD, classifyTraining(0, 3))
    }

    @Test
    fun `napred i ponovi cekaju 14 dana i 3 treninga`() {
        val good = window(training("w2", "2026-12-07", 2, 2))
        assertNull(l(good, "2026-12-06"))
        assertNull(l(training("w0", "2026-11-23", 2, 2) + training("w1", "2026-11-30", 2, 2), "2026-12-07"))
        assertEquals(PhaseDecisionKind.NAPRED, l(good, "2026-12-07")?.decision)
        assertNull(l(emptyList()))
    }

    @Test
    fun `posle L4 nema sledece faze`() {
        val start = ElbowPhases(ElbowPhase.L4, DipsPhase.P0)
        assertNull(l(window(training("w2", "2026-12-07", 2, 2)), options = ProposeOptions("2026-11-23", start)))
    }

    @Test
    fun `gori lakat i gora strana odlucuju`() {
        val logs =
            window(
                training("w2", "2026-12-07", 2, 2, arm = Side.LEVI, side = PainLocation.SPOLJA) +
                    training("w2", "2026-12-07", 4, 1, arm = Side.DESNI, side = PainLocation.UNUTRA),
            )
        val p = checkNotNull(l(logs))
        assertEquals(PhaseDecisionKind.PONOVI, p.decision)
        assertEquals(4, p.worst.during)
        assertEquals(2, p.worst.nextDay)
        assertEquals("w2", p.worst.planDayId)
    }

    @Test
    fun `najgori trening bira tezina odluke pa skor pa kasniji datum`() {
        val a = TrainingPain("a", "2026-11-23", 4, 4, PhaseDecisionKind.PONOVI, listOf("a"))
        val b = TrainingPain("b", "2026-11-30", 4, 5, PhaseDecisionKind.PONOVI, listOf("b"))
        val c = TrainingPain("c", "2026-12-07", 4, 5, PhaseDecisionKind.PONOVI, listOf("c"))
        val n = TrainingPain("n", "2026-12-14", 6, 6, PhaseDecisionKind.NAZAD, listOf("n"))
        assertEquals("c", worstTraining(listOf(a, b, c))?.planDayId)
        assertEquals("n", worstTraining(listOf(n, a, c))?.planDayId)
        assertEquals("n", worstTraining(listOf(a, c, n))?.planDayId)
        assertNull(worstTraining(emptyList()))
    }

    @Test
    fun `P faza ne ide automatski na P0 iz P2-P4`() {
        val logs = training("p0", "2026-12-04", 6, null, ExerciseCode.PROPADANJE)
        for ((from, to) in listOf(
            DipsPhase.P2 to "P1",
            DipsPhase.P3 to "P2",
            DipsPhase.P4 to "P3",
            DipsPhase.P1 to "P0",
            DipsPhase.P0 to "P0",
        )) {
            val history = listOf(PhaseHistoryEntry.Dips(from, "2026-12-01"))
            val p = proposePhase(logs, history, "2026-12-05", opts).single { it.kind == PhaseKind.P }
            assertEquals(from.code, p.from)
            assertEquals(to, p.to, "iz ${from.code}")
            assertEquals(PhaseDecisionKind.NAZAD, p.decision)
        }
    }

    @Test
    fun `L i P su nezavisni i unos po vezbi ide u svoju vrstu`() {
        val logs =
            training("l0", "2026-11-23", 2, 2, ExerciseCode.ZGIB) +
                training("l1", "2026-11-30", 2, 2, ExerciseCode.ZGIB) +
                training("l2", "2026-12-07", 2, 2, ExerciseCode.ZGIB) +
                training("p0", "2026-12-07", 6, null, ExerciseCode.PROPADANJE)
        val out = proposePhase(logs, emptyList(), "2026-12-07", opts)
        assertEquals(listOf(PhaseKind.L, PhaseKind.P), out.map { it.kind })
        assertEquals(PhaseDecisionKind.NAPRED, out[0].decision)
        assertEquals(PhaseDecisionKind.NAZAD, out[1].decision)
        assertEquals("P0", out[1].to)
    }

    @Test
    fun `dodatni nepotpuni trening blokira samo fazu kojoj pripada`() {
        val complete = window(training("w2", "2026-12-07", 2, 2))
        for ((exercise, advances) in listOf(ExerciseCode.ZGIB to PhaseKind.P, ExerciseCode.PROPADANJE to PhaseKind.L)) {
            val logs = complete + training("w3", "2026-12-07", 2, null, exercise)
            val proposal = proposePhase(logs, emptyList(), "2026-12-07", opts).single()
            assertEquals(advances, proposal.kind)
            assertEquals(PhaseDecisionKind.NAPRED, proposal.decision)
        }
    }

    @Test
    fun `potvrdjena promena pomera pocetak prozora, buduca promena se ignorise`() {
        val logs = window(training("w2", "2026-12-07", 2, 2))
        val reset = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L1, "2026-12-05"))
        assertNull(l(logs, "2026-12-07", reset))
        val future = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L3, "2026-12-20"))
        assertEquals("L0", l(logs, "2026-12-07", future)?.from)
        // Promena pre pocetka ciklusa ne pomera prozor unazad.
        val early = listOf(PhaseHistoryEntry.Elbow(ElbowPhase.L3, "2026-11-01"))
        assertEquals("L0", l(logs, "2026-12-07", early)?.from)
    }

    @Test
    fun `skor van 0-10 je invalid_input`() {
        for (bad in listOf(-1, 11)) {
            val logs =
                listOf(PainLogEntry("a", "d", "2026-11-23", PainMoment.TOKOM, Side.LEVI, PainLocation.SPOLJA, bad))
            val e = assertThrows(EngineException::class.java) { trainingPains(logs, PhaseKind.L) }
            assertEquals("invalid_input", e.code)
            assertEquals("Skor bola mora biti 0–10, dobijeno $bad", e.message)
        }
    }

    @Test
    fun `v2 trenuci bola se u legacy pravilu ne broje`() {
        val extra =
            listOf(
                PainLogEntry("x1", "w2", "2026-12-07", PainMoment.PRE_TRENINGA, Side.LEVI, PainLocation.SPOLJA, 9),
                PainLogEntry("x2", "w2", "2026-12-07", PainMoment.POSLE, Side.LEVI, PainLocation.SPOLJA, 9),
            )
        assertEquals(emptyList<TrainingPain>(), trainingPains(extra, PhaseKind.L))
    }

    @Test
    fun `trening sa unosima obe strane uzima najgore i sortira po datumu`() {
        val logs =
            training("b", "2026-12-01", 2, 2) + training("a", "2026-11-23", 3, 1) + training("a", "2026-11-22", 1, 1)
        val out = trainingPains(logs, PhaseKind.L)
        assertEquals(listOf("a", "b"), out.map { it.planDayId })
        assertEquals("2026-11-22", out.first().date)
        assertEquals(3, out.first().during)
        assertTrue(out.first().ids.size == 4 && out.first().ids == out.first().ids.sorted())
    }

    @Test
    fun `fasada Engine proposePhase delegira na paket elbow`() {
        val on = java.time.LocalDate.parse("2026-12-07")
        val logs = window(training("w2", "2026-12-07", 2, 2))
        val viaFacade =
            dev.trening.engine.Engine
                .proposePhase(logs, emptyList(), on, opts)
        assertEquals(proposePhase(logs, emptyList(), "2026-12-07", opts), viaFacade)
        assertEquals(2, viaFacade.size)
    }
}
