@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

/**
 * Pecat svakog v2 izlaza (TECH 4.9), upisuje se uz snapshot i reviziju (DB). Pravi ga
 * `dev.trening.engine.provenance.EngineStamps.create`.
 */
@Serializable
data class EngineStamp(
    val engineVersion: String,
    val legacyRulesVersion: String,
    val ruleConfigId: String,
    /** SHA-256 JCS-a efektivne konfiguracije (default + korisnicki pragovi). */
    val ruleConfigHash: String,
    val evaluationDate: LocalDate,
    /** v2 `inputsHash` = SHA-256 JCS-a `{input, ruleConfigId, overrides, on}`. */
    val inputsHash: String,
)
