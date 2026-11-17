package dev.trening.engine.rules

import dev.trening.engine.model.EngineException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** `RuleOverrides` (TECH 4.8): zatvorena lista, opsezi, deterministicki spoj, bez hard stop kljuca (AT11). */
class RuleOverridesTest {
    private val v1 = RuleConfigs.V1

    private fun invalid(block: () -> Unit) {
        val e = assertThrows<EngineException> { block() }
        assertEquals("invalid_override", e.code)
    }

    @Test
    fun `svaki kljuc ima opseg koji sadrzi podrazumevanu vrednost, i obrnuto`() {
        assertEquals(RuleOverrideKey.entries.map { it.code }.toSet(), v1.overrideBounds.keys)
        RuleOverrideKey.entries.forEach { key ->
            val bound = v1.overrideBounds.getValue(key.code)
            assertTrue(bound.min <= key.valueIn(v1) && key.valueIn(v1) <= bound.max, key.code)
            assertEquals(key, RuleOverrideKey.fromCode(key.code))
        }
        assertEquals(null, RuleOverrideKey.fromCode("nepostojeci"))
    }

    @Test
    fun `hard stop, lakat plafoni i validator nemaju kljuc`() {
        val forbidden = listOf("hard_stop", "hardstop", "safety", "symptom", "elbow", "validator", "combinable")
        RuleOverrideKey.entries.forEach { key ->
            assertTrue(forbidden.none { key.code.contains(it) }, key.code)
            // Primena bilo kog praga (na granicama) ne dira bezbednosni deo konfiguracije.
            val bound = v1.overrideBounds.getValue(key.code)
            for (v in listOf(bound.min, bound.max)) {
                val raw = mapOf(key.code to v)
                val effective =
                    runCatching { RuleOverrides.of(raw, v1) }.getOrNull()?.applyTo(v1) ?: continue
                assertEquals(v1.hardStop, effective.hardStop, key.code)
                assertEquals(v1.elbow, effective.elbow, key.code)
                assertEquals(v1.validator, effective.validator, key.code)
                assertEquals(v1.combinable, effective.combinable, key.code)
            }
        }
    }

    @Test
    fun `odbija nepoznat kljuc, vrednost van opsega, neceo broj i min vece od max`() {
        invalid { RuleOverrides.of(mapOf("hard_stop.tingling" to 0.0), v1) }
        invalid { RuleOverrides.of(mapOf("elbow.weekly_growth_cap" to 0.2), v1) }
        invalid { RuleOverrides.of(mapOf("readiness.sleep_hours_yellow_below" to 4.5), v1) }
        invalid { RuleOverrides.of(mapOf("readiness.sleep_hours_yellow_below" to 8.5), v1) }
        invalid { RuleOverrides.of(mapOf("readiness.sleep_hours_yellow_below" to Double.NaN), v1) }
        invalid { RuleOverrides.of(mapOf("readiness.energy_yellow_at_most" to 2.5), v1) }
        invalid { RuleOverrides.of(mapOf("training_max.conservative_factor" to 1.1), v1) }
        invalid {
            RuleOverrides.of(
                mapOf("readiness.yellow_multi_reduction_min" to 0.25, "readiness.yellow_multi_reduction_max" to 0.15),
                v1,
            )
        }
        invalid {
            RuleOverrides.of(
                mapOf("deload.planned_reduction_min" to 0.45, "deload.planned_reduction_max" to 0.4),
                v1,
            )
        }
        invalid {
            RuleOverrides.of(
                mapOf(
                    "specialization.incline_reduction_min" to 0.5,
                    "specialization.incline_reduction_max" to 0.1,
                ),
                v1,
            )
        }
        // Opseg je iz konfiguracije: bez granice za kljuc nema praga.
        invalid { RuleOverrides.of(mapOf("trend.performance_drop" to 0.1), v1.copy(overrideBounds = emptyMap())) }
    }

    @Test
    fun `fromJson trazi brojeve`() {
        val ok = RuleOverrides.fromJson(buildJsonObject { put("readiness.energy_yellow_at_most", 3) }, v1)
        assertEquals(3, ok.applyTo(v1).readiness.energyYellowAtMost)
        invalid { RuleOverrides.fromJson(buildJsonObject { put("readiness.energy_yellow_at_most", "3") }, v1) }
        invalid { RuleOverrides.fromJson(buildJsonObject { put("readiness.energy_yellow_at_most", true) }, v1) }
        invalid { RuleOverrides.fromJson(JsonObject(mapOf("trend.performance_drop" to JsonObject(emptyMap()))), v1) }
        assertTrue(RuleOverrides.fromJson(JsonObject(emptyMap()), v1).isEmpty())
    }

    @Test
    fun `primena menja samo zadate pragove`() {
        val o =
            RuleOverrides.of(
                mapOf(
                    "readiness.sleep_hours_yellow_below" to 7.0,
                    "readiness.fatigue_yellow_at_least" to 5.0,
                    "readiness.stress_yellow_at_least" to 3.0,
                    "readiness.yellow_multi_reduction_min" to 0.2,
                    "readiness.yellow_multi_reduction_max" to 0.3,
                    "trend.performance_drop" to 0.15,
                    "training_max.conservative_factor" to 0.9,
                    "deload.planned_reduction_min" to 0.35,
                    "deload.planned_reduction_max" to 0.45,
                    "specialization.incline_reduction_min" to 0.1,
                    "specialization.incline_reduction_max" to 0.4,
                ),
                v1,
            )
        val e = o.applyTo(v1)
        assertEquals(7.0, e.readiness.sleepHoursYellowBelow)
        assertEquals(5, e.readiness.fatigueYellowAtLeast)
        assertEquals(3, e.readiness.stressYellowAtLeast)
        assertEquals(0.2, e.readiness.yellowMultiReductionMinFraction)
        assertEquals(0.3, e.readiness.yellowMultiReductionMaxFraction)
        assertEquals(0.15, e.trend.performanceDropFraction)
        assertEquals(0.9, e.trainingMax.conservativeFactor)
        assertEquals(0.35, e.deload.plannedReductionMinFraction)
        assertEquals(0.45, e.deload.plannedReductionMaxFraction)
        assertEquals(0.1, e.specialization.inclineReductionMinFraction)
        assertEquals(0.4, e.specialization.inclineReductionMaxFraction)
        assertEquals(v1.id, e.id)
        assertEquals(v1.readiness.energyYellowAtMost, e.readiness.energyYellowAtMost)
        assertNotEquals(RuleConfigs.hash(v1), RuleConfigs.hash(e))
        // Izvedeni pragovi iz efektivne konfiguracije su isti kao zadati.
        assertEquals(o, RuleOverrides.between(v1, e))
        assertEquals(RuleOverrides.NONE, RuleOverrides.between(v1, v1))
    }

    @Test
    fun `spoj je deterministican, kasniji pobedjuje, JSON je sortiran`() {
        val a = RuleOverrides.of(mapOf("trend.performance_drop" to 0.15, "readiness.energy_yellow_at_most" to 3.0), v1)
        val b = RuleOverrides.of(mapOf("trend.performance_drop" to 0.05), v1)
        val ab = a.merge(b, v1)
        assertEquals(0.05, ab.values.getValue(RuleOverrideKey.TREND_PERFORMANCE_DROP))
        assertEquals(3.0, ab.values.getValue(RuleOverrideKey.READINESS_ENERGY_YELLOW_AT_MOST))
        assertEquals(0.15, b.merge(a, v1).values.getValue(RuleOverrideKey.TREND_PERFORMANCE_DROP))
        assertEquals(listOf("readiness.energy_yellow_at_most", "trend.performance_drop"), ab.toJson().keys.toList())
        assertEquals(JsonPrimitive(0.05), ab.toJson()["trend.performance_drop"])
        // Redosled ulaza ne menja rezultat.
        val reversed =
            RuleOverrides.of(mapOf("readiness.energy_yellow_at_most" to 3.0, "trend.performance_drop" to 0.05), v1)
        assertEquals(ab, reversed)
        assertEquals(ab.hashCode(), reversed.hashCode())
        assertEquals(ab.toString(), reversed.toString())
        assertTrue(RuleOverrides.NONE.merge(RuleOverrides.NONE, v1).isEmpty())
        assertNotEquals(ab, Any())
    }

    @Test
    fun `prag jednak podrazumevanoj vrednosti nije izmena i izbacuje se`() {
        val defaultDrop = RuleOverrideKey.TREND_PERFORMANCE_DROP.valueIn(v1)
        val same = RuleOverrides.of(mapOf("trend.performance_drop" to defaultDrop), v1)
        assertEquals(RuleOverrides.NONE, same)
        assertTrue(same.isEmpty())
        // Mesovito: samo stvarna izmena ostaje.
        val mixed =
            RuleOverrides.of(
                mapOf("trend.performance_drop" to defaultDrop, "readiness.energy_yellow_at_most" to 3.0),
                v1,
            )
        assertEquals(listOf("readiness.energy_yellow_at_most"), mixed.toJson().keys.toList())
        // `between(base, of(p).applyTo(base)) == of(p)`, i za izbacene kljuceve.
        for (o in listOf(same, mixed, RuleOverrides.NONE)) {
            assertEquals(o, RuleOverrides.between(v1, o.applyTo(v1)))
        }
        // Vrednost van opsega se i dalje odbija, bez obzira na izbacivanje.
        invalid { RuleOverrides.of(mapOf("trend.performance_drop" to 5.0), v1) }
        // Kasniji sloj koji ne menja nista (vrednost jednaka baznoj) ne ponistava raniji: `merge` radi nad razlikama.
        val a = RuleOverrides.of(mapOf("trend.performance_drop" to 0.15), v1)
        val back = RuleOverrides.of(mapOf("trend.performance_drop" to defaultDrop), v1)
        assertEquals(a, a.merge(back, v1))
    }
}
