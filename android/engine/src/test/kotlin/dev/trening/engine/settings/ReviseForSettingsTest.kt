package dev.trening.engine.settings

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DEFAULT_FIXED_ITEMS
import dev.trening.engine.model.DayType
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedPlan
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.stringOrNull
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.testing.Fixtures
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

class ReviseForSettingsTest {
    private val config = RuleConfigs.current

    private fun plan(name: String): GeneratedPlan =
        EngineJson.decodeFromJsonElement(
            GeneratedPlan.serializer(),
            Fixtures.jsonObject("parity/$name.json").getValue("output").jsonObject,
        )

    private val letnji = plan("cycle-letnji-normal-default-small")
    private val start = LocalDate.parse(letnji.days.first().date)
    private val from = start.plusDays(14)

    private fun revise(
        rules: SettingsRules = SettingsRules(),
        days: List<GeneratedDay> = letnji.days,
        elbow: Boolean = false,
        at: LocalDate = from,
    ) = reviseForSettings(SettingsRevisionInput(at, days, elbow, SettingsRules(), rules), config, at)

    private fun List<GeneratedDay>.items() = flatMap { day -> day.blocks.flatMap { it.items } }

    private fun List<GeneratedDay>.fixedBlocks(code: ExerciseCode) =
        flatMap { it.blocks }.filter {
            it.kind == BlockKind.TEKST && it.meta.stringOrNull(MetaKeys.EXERCISE_CODE) == code.code
        }

    @Test
    fun `ista podesavanja ne menjaju sacuvan plan nijednog sablona`() {
        val names =
            Fixtures
                .list("parity", "cycle-")
                .map { it.removePrefix("parity/").removeSuffix(".json") }
                .filter { Regex("cycle-(letnji|beast|zimski)-(normal|elbow)-.*").matches(it) }
        assertTrue(names.size > 10)
        for (name in names) {
            val stored = plan(name)
            val first = LocalDate.parse(stored.days.first().date)
            val elbow = name.contains("elbow")
            val result =
                reviseForSettings(
                    SettingsRevisionInput(first, stored.days, elbow, SettingsRules(), SettingsRules()),
                    config,
                    first,
                )
            assertFalse(result.changed, name)
            assertEquals(stored.days, result.days, name)
            assertTrue(result.modifications.isEmpty(), name)
        }
    }

    @Test
    fun `zabrana zgibova uklanja ih samo od effective_from`() {
        val rules = SettingsRules(listOf(Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.ZGIB)))
        val result = revise(rules)
        assertTrue(result.changed)
        assertTrue(result.days.all { LocalDate.parse(it.date) >= from })
        assertTrue(result.days.items().none { getExercise(it.exerciseCode).family == ExerciseFamily.ZGIB })
        assertTrue(result.changedDates.all { it >= from })
        assertTrue(result.modifications.isNotEmpty())
        assertTrue(result.modifications.all { it.target.date in result.changedDates })
        assertEquals((1..result.modifications.size).toList(), result.modifications.map { it.seq })
        val unchanged = result.days.filter { LocalDate.parse(it.date) !in result.changedDates }
        val stored = letnji.days.associateBy { it.date }
        assertTrue(unchanged.all { it == stored[it.date] })
    }

    @Test
    fun `uklonjena oprema izbacuje vezbe koje je traze`() {
        val result = revise(SettingsRules(removedEquipment = listOf(EquipmentKind.PULLUP_BAR)))
        assertTrue(result.changed)
        assertTrue(result.days.items().none { EquipmentKind.PULLUP_BAR in getExercise(it.exerciseCode).equipment })
        assertTrue(letnji.days.items().any { EquipmentKind.PULLUP_BAR in getExercise(it.exerciseCode).equipment })
    }

    @Test
    fun `iskljucen rehab se uklanja, izmenjen tekst prehaba se prepisuje`() {
        val fixed = DEFAULT_FIXED_ITEMS.copy(rehabEnabled = false, prehabText = "Rotatori ramena")
        assertTrue(letnji.days.fixedBlocks(ExerciseCode.REHAB_PODLAKTICE).isNotEmpty())
        val result = revise(SettingsRules(fixedItems = fixed))
        assertTrue(result.days.fixedBlocks(ExerciseCode.REHAB_PODLAKTICE).isEmpty())
        val prehab = result.days.fixedBlocks(ExerciseCode.PREHAB_RAMENA)
        assertTrue(prehab.isNotEmpty())
        assertTrue(prehab.all { it.text == "Rotatori ramena" })
        val removals = result.modifications.filter { it.reason == ReasonCode.USER_CHOICE }
        assertTrue(removals.isNotEmpty())
        assertTrue(removals.all { it.action == AdjustmentAction.REMOVE_BLOCK && it.changeSource == ChangeSource.USER })
    }

    @Test
    fun `dan bez rada postaje odmor`() {
        val rules =
            SettingsRules(
                restrictions = listOf(Restriction(RestrictionKind.FORBID_PATTERN, pattern = Pattern.NOGE)),
                fixedItems = DEFAULT_FIXED_ITEMS.copy(prehabEnabled = false),
            )
        val legsOnly =
            letnji.days.map { day ->
                day.copy(
                    blocks =
                        day.blocks.filter { block ->
                            block.items.isNotEmpty() &&
                                block.items.all { getExercise(it.exerciseCode).pattern == Pattern.NOGE }
                        },
                )
            }
        val result = revise(rules, legsOnly)
        val rest = result.roleOverrides.keys
        assertTrue(rest.isNotEmpty())
        assertTrue(result.roleOverrides.values.all { it == TrainingDayRole.REST })
        val byDate = result.days.associateBy { it.date }
        assertTrue(rest.all { byDate.getValue(it).dayType == DayType.ODMOR && byDate.getValue(it).blocks.isEmpty() })
    }

    @Test
    fun `tolerisana doza vazi samo u lakat rezimu i samo smanjuje`() {
        val stored = plan("cycle-beast-elbow-L4P4-default-small")
        val first = LocalDate.parse(stored.days.first().date)
        val exercise =
            stored.days
                .items()
                .first { it.exerciseCode == ExerciseCode.SKLEK && (it.reps ?: 0) > 2 }
                .exerciseCode
        val rules = SettingsRules(tolerated = listOf(ToleratedVolume(exercise, repsPerSet = 2)))
        val normal =
            reviseForSettings(SettingsRevisionInput(first, stored.days, false, SettingsRules(), rules), config, first)
        assertFalse(normal.changed)
        val elbow =
            reviseForSettings(SettingsRevisionInput(first, stored.days, true, SettingsRules(), rules), config, first)
        assertTrue(elbow.changed)
        assertTrue(
            elbow.days
                .items()
                .filter { it.exerciseCode == exercise }
                .all { (it.reps ?: 0) <= 2 },
        )
    }

    @Test
    fun `ista izmena pre i posle ne menja nista`() {
        val rules = SettingsRules(listOf(Restriction(RestrictionKind.FORBID_HANG)))
        val result = reviseForSettings(SettingsRevisionInput(from, letnji.days, false, rules, rules), config, from)
        assertFalse(result.changed)
        assertTrue(result.modifications.isEmpty())
    }

    @Test
    fun `isti ulaz daje isti izlaz`() {
        val rules = SettingsRules(listOf(Restriction(RestrictionKind.FORBID_HANG)))
        assertEquals(revise(rules), revise(rules))
    }
}
