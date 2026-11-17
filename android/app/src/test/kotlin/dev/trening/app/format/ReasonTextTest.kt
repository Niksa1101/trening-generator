package dev.trening.app.format

import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.Scope
import dev.trening.engine.periodization.HorizonWarning
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.templates.Templates
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.resolveTests
import dev.trening.engine.week.SlotMapOptions
import dev.trening.engine.week.mapSlots
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReasonTextTest {
    /** Primeri vrednosti za svaki kljuc argumenta koji neki tekst cita. */
    private val sample =
        mapOf(
            "sets" to "2",
            "test" to "Z",
            "region" to "elbow",
            "capPct" to "0.75",
            "kind" to "heavy_grip",
            "slot" to "2",
            "templateBlock" to "1",
            "from" to "myo",
            "intervalSec" to "60",
            "templateDay" to "4",
            "title" to "Silazne piramide",
            "role" to "upper",
            "weekday" to "cet",
            "cause" to "schedule",
            "horizonWeeks" to "12",
            "extensionWeeks" to "4",
            "fittingCycles" to "2",
            "requiredWeeks" to "25",
        )

    private fun argsFor(code: ReasonCode): Map<String, String> =
        ReasonText.specOf(code).args.associateWith { sample.getValue(it) }

    @Test
    fun `svaki ReasonCode ima tekst i svaki njegov argument ima primer`() {
        for (code in ReasonCode.entries) {
            val spec = ReasonText.specOf(code)
            assertTrue(
                sample.keys.containsAll(spec.args),
                "${code.code}: argument bez primera u testu: ${spec.args - sample.keys}",
            )
            val full = ReasonText.of(code, argsFor(code))
            val bare = ReasonText.of(code, emptyMap())
            for (text in listOf(full, bare)) {
                assertTrue(text.isNotBlank(), code.code)
                assertTrue(text.endsWith('.'), "${code.code}: tekst se zavrsava tackom: $text")
                for (bad in listOf("null", "{", "}", "\$", "?")) {
                    assertFalse(bad in text, "${code.code}: neocekivano '$bad' u '$text'")
                }
            }
            if (spec.args.isNotEmpty()) assertNotEquals(bare, full, "${code.code}: argumenti se ne koriste")
        }
    }

    @Test
    fun `isti tekst se ne ponavlja za razlicite kodove`() {
        val byText = ReasonCode.entries.groupBy { ReasonText.of(it, argsFor(it)) }
        val duplicated = byText.filterValues { it.size > 1 }
        assertTrue(duplicated.isEmpty(), "duplirani tekstovi: ${duplicated.mapValues { (_, v) -> v.map { it.code } }}")
    }

    @Test
    fun `primeri iz PRD-a`() {
        assertEquals(
            "Danas 2 serije manje zbog umora.",
            ReasonText.of(
                ReasonCode.READINESS_YELLOW_SINGLE,
                mapOf("sets" to "2"),
            ),
        )
        assertEquals(
            "Danas 1 serija manje zbog umora.",
            ReasonText.of(
                ReasonCode.READINESS_YELLOW_SINGLE,
                mapOf("sets" to "1"),
            ),
        )
        assertEquals(
            "Danas 5 serija manje zbog umora.",
            ReasonText.of(
                ReasonCode.READINESS_YELLOW_SINGLE,
                mapOf("sets" to "5"),
            ),
        )
        assertEquals(
            "Test Z se ne radi dok traje povreda.",
            ReasonText.of(ReasonCode.INJURY_FORBIDDEN_FAMILY, mapOf("test" to "Z")),
        )
        assertEquals(
            "Početni TM za beep S: uzet iz rezultata testa.",
            ReasonText.of(ReasonCode.TM_INITIAL, mapOf("test" to "BEEP_S")),
        )
    }

    @Test
    fun `nepoznate vrednosti argumenata ne ruse tekst`() {
        val odd =
            mapOf(
                "test" to "XYZ",
                "region" to "kuk",
                "from" to "nepoznato",
                "weekday" to "x",
                "capPct" to "abc",
                "sets" to "x",
            )
        for (code in ReasonCode.entries) {
            val text = ReasonText.of(code, odd)
            assertFalse("null" in text, code.code)
        }
    }

    @Test
    fun `argumenti koje engine zaista upisuje se citaju (SlotMapper)`() {
        fun sched(vararg slots: ScheduleSlot): Schedule = ScheduleDay.entries.zip(slots.toList()).toMap()
        val up = ScheduleSlot.UPPER
        val legs = ScheduleSlot.NOGE
        val rest = ScheduleSlot.ODMOR
        val schedules =
            listOf(
                sched(up, legs, rest, up, legs, up, rest),
                sched(up, legs, up, rest, up, legs, up),
                sched(up, rest, legs, rest, up, rest, rest),
                sched(up, legs, up, rest, up, rest, up),
            )
        val mods = mutableListOf<Modification>()
        for (template in Templates.all) {
            for (week in template.weeks) {
                for (schedule in schedules) {
                    for (elbow in listOf(false, true)) {
                        mods +=
                            mapSlots(
                                week,
                                schedule,
                                week.index,
                                RuleConfigs.V1,
                                SlotMapOptions(elbowSlot3EmomOnly = elbow),
                            ).modifications
                    }
                }
            }
        }
        checkEngineMods(mods)
        val reasons = mods.map { it.reason }.toSet()
        assertTrue(ReasonCode.SLOT_OMITTED in reasons && ReasonCode.SLOT_DEHEAVY in reasons, "reasons: $reasons")
    }

    @Test
    fun `argumenti koje engine zaista upisuje se citaju (resolveTests)`() {
        val input =
            TestResolutionInput(
                goal = Goal.MAX,
                elbowMode = true,
                elbowPhase = ElbowPhase.L1,
                dipsPhase = DipsPhase.P1,
            )
        val out = resolveTests(input, RuleConfigs.V1, LocalDate.of(2026, 11, 16))
        checkEngineMods(out.modifications)
        assertTrue(out.modifications.isNotEmpty())
    }

    private fun checkEngineMods(mods: List<Modification>) {
        for (mod in mods) {
            val spec = ReasonText.specOf(mod.reason)
            assertTrue(
                spec.args.containsAll(mod.args.keys),
                "${mod.reason.code}: engine pise ${mod.args.keys}, tekst cita ${spec.args}",
            )
            val text = ReasonText.of(mod)
            assertFalse("null" in text || "{" in text, text)
            if (mod.args.isNotEmpty()) assertNotEquals(ReasonText.of(mod.reason, emptyMap()), text, mod.reason.code)
        }
    }

    @Test
    fun `slot_omitted razlikuje raspored i lakat`() {
        val args = sample + ("cause" to "schedule")
        assertEquals(
            "Dan „Silazne piramide” je izostavljen zbog rasporeda: nema mesta za njega (četvrtak).",
            ReasonText.of(ReasonCode.SLOT_OMITTED, args),
        )
        assertEquals(
            "Dan „Silazne piramide” je izostavljen: lakat režim ne dozvoljava treći dan sa vučom.",
            ReasonText.of(ReasonCode.SLOT_OMITTED, args + ("cause" to "elbow_slot3")),
        )
    }

    @Test
    fun `slot_heavy_cap pise procenat iz argumenta`() {
        val text = ReasonText.of(ReasonCode.SLOT_HEAVY_CAP, mapOf("kind" to "pre_heavy", "capPct" to "0.75"))
        assertTrue("na 75%" in text, text)
    }

    @Test
    fun `upozorenje horizonta (macrocycle_extend i macrocycle_fewer_cycles)`() {
        val fewer =
            HorizonWarning(
                requiredWeeks = 25,
                horizonWeeks = 12,
                suggestion = ReasonCode.MACROCYCLE_FEWER_CYCLES,
                extensionWeeks = 13,
                fittingCycles = 1,
            )
        assertEquals(
            "Svi ciljevi ne staju u 12 nedelja. Plan je skraćen na 1 ciklus. Za sve ciljeve treba 25 nedelja. " +
                "Ili produži plan za 13 nedelja.",
            ReasonText.of(fewer),
        )
        val extend =
            HorizonWarning(
                requiredWeeks = 8,
                horizonWeeks = 6,
                suggestion = ReasonCode.MACROCYCLE_EXTEND,
                extensionWeeks = 2,
            )
        assertEquals(
            "Ni prvi ciklus ne staje u 6 nedelja. Produži plan za 2 nedelje ili smanji ciljeve.",
            ReasonText.of(extend),
        )
    }

    @Test
    fun `tekst izmene koristi razlog iz Modification`() {
        val mod =
            Modification(
                seq = 1,
                stage = PipelineStage.READINESS,
                reason = ReasonCode.READINESS_YELLOW_SINGLE,
                source = RuleRef("rules-2026.11-v1", "readiness.yellow"),
                target = ItemRef(),
                scope = Scope.SESSION,
                requiresConfirmation = false,
                action = AdjustmentAction.REDUCE_SETS,
                args = mapOf("sets" to "2"),
            )
        assertEquals("Danas 2 serije manje zbog umora.", ReasonText.of(mod))
    }
}
