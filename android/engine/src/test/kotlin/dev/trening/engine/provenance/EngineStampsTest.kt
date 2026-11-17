package dev.trening.engine.provenance

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.LEGACY_RULES_VERSION
import dev.trening.engine.V2Samples
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.periodization.MacrocycleInput
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import dev.trening.engine.rules.RuleOverrides
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** `EngineStamp` i v2 `inputsHash` (TECH 4.9, AT26): deterministicni, osetljivi na ulaz, pravila i datum. */
class EngineStampsTest {
    private val v1 = RuleConfigs.V1
    private val on = LocalDate.of(2026, 11, 16)
    private val input = V2Samples.macrocycleInput

    private fun stamp(
        i: MacrocycleInput = input,
        config: dev.trening.engine.rules.RuleConfig = v1,
        date: LocalDate = on,
    ) = EngineStamps.create(MacrocycleInput.serializer(), i, config, date)

    @Test
    fun `isti ulaz, konfiguracija i datum daju isti pecat`() {
        val a = stamp()
        assertEquals(a, stamp())
        assertEquals(a, stamp(input.copy()))
        assertEquals(ENGINE_VERSION, a.engineVersion)
        assertEquals(LEGACY_RULES_VERSION, a.legacyRulesVersion)
        assertEquals(RuleConfigs.V1_ID, a.ruleConfigId)
        assertEquals(RuleConfigs.hash(v1), a.ruleConfigHash)
        assertEquals(on, a.evaluationDate)
        assertEquals(64, a.inputsHash.length)
    }

    @Test
    fun `drugi datum, ulaz ili prag daju drugi hes`() {
        val a = stamp()
        assertNotEquals(a.inputsHash, stamp(date = on.plusDays(1)).inputsHash)
        assertNotEquals(a.inputsHash, stamp(i = input.copy(horizonWeeks = 52)).inputsHash)
        val effective = RuleOverrides.of(mapOf("trend.performance_drop" to 0.15), v1).applyTo(v1)
        val withOverride = stamp(config = effective)
        assertNotEquals(a.inputsHash, withOverride.inputsHash)
        assertNotEquals(a.ruleConfigHash, withOverride.ruleConfigHash)
        assertEquals(a.ruleConfigId, withOverride.ruleConfigId)
    }

    @Test
    fun `hes je SHA-256 JCS-a ovojnice input, ruleConfigId, overrides, on`() {
        val raw = JsonPrimitive("x")
        val overrides = RuleOverrides.of(mapOf("readiness.energy_yellow_at_most" to 3.0), v1)
        val preimage = EngineStamps.inputsPreimage(raw, v1.id, overrides, on)
        assertEquals(
            """{"input":"x","on":"2026-11-16","overrides":{"readiness.energy_yellow_at_most":3},""" +
                """"ruleConfigId":"rules-2026.11-v1"}""",
            Canonical.canonicalJson(preimage),
        )
        assertEquals(
            Canonical.sha256Hex(Canonical.canonicalJson(preimage)),
            EngineStamps.inputsHash(raw, v1.id, overrides, on),
        )
        // Pragovi se izvode iz efektivne konfiguracije.
        assertEquals(overrides, EngineStamps.overridesOf(overrides.applyTo(v1)))
        assertEquals(
            EngineStamps.inputsHash(raw, v1.id, overrides, on),
            EngineStamps.create(raw, overrides.applyTo(v1), on).inputsHash,
        )
        // Konfiguracija van registra (npr. u testu) nema izvedenih pragova.
        assertEquals(RuleOverrides.NONE, EngineStamps.overridesOf(v1.copy(id = "test-only")))
        assertEquals(JsonObject(emptyMap()), RuleOverrides.NONE.toJson())
    }

    @Test
    fun `hes pecata je isti posle cuvanja i citanja pragova, i za prag jednak podrazumevanom`() {
        val raw = JsonPrimitive("x")
        val defaultDrop = RuleOverrideKey.TREND_PERFORMANCE_DROP.valueIn(v1)
        for (p in listOf(
            emptyMap(),
            mapOf("trend.performance_drop" to defaultDrop),
            mapOf("trend.performance_drop" to 0.15, "readiness.energy_yellow_at_most" to 3.0),
        )) {
            val overrides = RuleOverrides.of(p, v1)
            val stored = overrides.toJson()
            val effective = overrides.applyTo(v1)
            assertEquals(
                EngineStamps.create(raw, effective, on).inputsHash,
                EngineStamps.inputsHash(raw, v1.id, RuleOverrides.fromJson(stored, v1), on),
                p.toString(),
            )
        }
    }
}
