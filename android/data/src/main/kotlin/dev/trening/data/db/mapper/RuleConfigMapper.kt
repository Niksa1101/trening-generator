package dev.trening.data.db.mapper

import dev.trening.data.db.entity.RuleConfigEntity
import dev.trening.engine.ENGINE_VERSION
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import kotlinx.serialization.json.JsonObject
import java.time.Instant

/**
 * Red `rule_config` za efektivnu konfiguraciju = [base] + [overrides] (DB 3.1, TECH 4.8): `effective_json` je
 * kanonski JSON, `config_hash` njegov SHA-256, pa isti ulaz uvek daje isti red (dedup u
 * `ProfileDao.ensureRuleConfig`).
 */
fun ruleConfigEntity(
    overrides: RuleOverrides,
    createdAt: Instant,
    base: RuleConfig = RuleConfigs.current,
    engineVersion: String = ENGINE_VERSION,
): RuleConfigEntity {
    val effective = overrides.applyTo(base)
    return RuleConfigEntity(
        configHash = RuleConfigs.hash(effective),
        engineVersion = engineVersion,
        ruleConfigVersion = base.id,
        overridesJson = overrides.toJsonString(),
        effectiveJson = RuleConfigs.canonicalJson(effective),
        createdAt = createdAt,
    )
}

/** Efektivna konfiguracija iz `effective_json`; ista kao ona koja je dala `config_hash`. */
fun RuleConfigEntity.toEffectiveConfig(): RuleConfig =
    EngineStorageJson.decodeFromString(RuleConfig.serializer(), effectiveJson)

/** Korisnički pragovi iz `overrides_json`, proveravani prema podrazumevanima verzije `rule_config_version`. */
fun RuleConfigEntity.toOverrides(): RuleOverrides {
    val element = EngineStorageJson.parseToJsonElement(overridesJson)
    require(element is JsonObject) { "overrides_json mora biti JSON objekat" }
    return RuleOverrides.fromJson(element, RuleConfigs.get(ruleConfigVersion))
}
