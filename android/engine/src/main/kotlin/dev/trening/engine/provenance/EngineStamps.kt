package dev.trening.engine.provenance

import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.LEGACY_RULES_VERSION
import dev.trening.engine.calendar.formatIsoDate
import dev.trening.engine.canonical.Canonical
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import kotlinx.serialization.SerializationStrategy
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.LocalDate

/**
 * v2 hes ulaza i `EngineStamp` (TECH 4.9). Engine funkcije dobijaju **efektivnu** konfiguraciju
 * (`overrides.applyTo(RuleConfigs.get(id))`); pragovi za hes se izvode poredjenjem sa osnovnom konfiguracijom
 * istog id-a. Isti ulaz, konfiguracija i datum daju isti pecat.
 */
object EngineStamps {
    /** Ovojnica koja se hesira: `{input, ruleConfigId, overrides, on}` (`on` kao ISO datum). */
    fun inputsPreimage(
        input: JsonElement,
        ruleConfigId: String,
        overrides: RuleOverrides,
        on: LocalDate,
    ): JsonObject =
        JsonObject(
            mapOf(
                "input" to input,
                "ruleConfigId" to JsonPrimitive(ruleConfigId),
                "overrides" to overrides.toJson(),
                "on" to JsonPrimitive(formatIsoDate(on)),
            ),
        )

    /** v2 `inputsHash` = `sha256(JCS({input, ruleConfigId, overrides, on}))`. */
    fun inputsHash(
        input: JsonElement,
        ruleConfigId: String,
        overrides: RuleOverrides,
        on: LocalDate,
    ): String = Canonical.inputsHash(inputsPreimage(input, ruleConfigId, overrides, on))

    /** Pragovi efektivne konfiguracije u odnosu na registrovanu sa istim id-em (nepoznat id: bez pragova). */
    fun overridesOf(config: RuleConfig): RuleOverrides =
        RuleConfigs.byId[config.id]?.let { RuleOverrides.between(it, config) } ?: RuleOverrides.NONE

    /** Pecat za ulaz koji je vec JSON. */
    fun create(
        input: JsonElement,
        config: RuleConfig,
        on: LocalDate,
    ): EngineStamp =
        EngineStamp(
            engineVersion = ENGINE_VERSION,
            legacyRulesVersion = LEGACY_RULES_VERSION,
            ruleConfigId = config.id,
            ruleConfigHash = RuleConfigs.hash(config),
            evaluationDate = on,
            inputsHash = inputsHash(input, config.id, overridesOf(config), on),
        )

    /** Pecat za tipizovan ulaz (kodira se strogim `EngineJson`). */
    fun <T> create(
        serializer: SerializationStrategy<T>,
        input: T,
        config: RuleConfig,
        on: LocalDate,
    ): EngineStamp = create(EngineJson.encodeToJsonElement(serializer, input), config, on)
}
