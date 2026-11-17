package dev.trening.engine.rules

import dev.trening.engine.model.EngineException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlin.math.floor

/**
 * Zatvorena lista korisnickih pragova (PRD F22, TECH 4.8). Opseg je u `RuleConfig.overrideBounds`, pa nova
 * konfiguracija moze da ga suzi. Hard stop (F17 simptomi), lakat plafoni i validator nemaju kljuc (AT11).
 * Append-only: nov kljuc ide na kraj, uz granicu u konfiguraciji.
 */
enum class RuleOverrideKey(
    val code: String,
    /** Vrednost mora biti ceo broj (skale, broj treninga). */
    val integer: Boolean,
    private val read: (RuleConfig) -> Double,
    private val write: (RuleConfig, Double) -> RuleConfig,
) {
    READINESS_SLEEP_HOURS_YELLOW_BELOW(
        "readiness.sleep_hours_yellow_below",
        false,
        { it.readiness.sleepHoursYellowBelow },
        { c, v -> c.copy(readiness = c.readiness.copy(sleepHoursYellowBelow = v)) },
    ),
    READINESS_ENERGY_YELLOW_AT_MOST(
        "readiness.energy_yellow_at_most",
        true,
        { it.readiness.energyYellowAtMost.toDouble() },
        { c, v -> c.copy(readiness = c.readiness.copy(energyYellowAtMost = v.toInt())) },
    ),
    READINESS_FATIGUE_YELLOW_AT_LEAST(
        "readiness.fatigue_yellow_at_least",
        true,
        { it.readiness.fatigueYellowAtLeast.toDouble() },
        { c, v -> c.copy(readiness = c.readiness.copy(fatigueYellowAtLeast = v.toInt())) },
    ),
    READINESS_STRESS_YELLOW_AT_LEAST(
        "readiness.stress_yellow_at_least",
        true,
        { it.readiness.stressYellowAtLeast.toDouble() },
        { c, v -> c.copy(readiness = c.readiness.copy(stressYellowAtLeast = v.toInt())) },
    ),
    READINESS_YELLOW_MULTI_REDUCTION_MIN(
        "readiness.yellow_multi_reduction_min",
        false,
        { it.readiness.yellowMultiReductionMinFraction },
        { c, v -> c.copy(readiness = c.readiness.copy(yellowMultiReductionMinFraction = v)) },
    ),
    READINESS_YELLOW_MULTI_REDUCTION_MAX(
        "readiness.yellow_multi_reduction_max",
        false,
        { it.readiness.yellowMultiReductionMaxFraction },
        { c, v -> c.copy(readiness = c.readiness.copy(yellowMultiReductionMaxFraction = v)) },
    ),
    TREND_PERFORMANCE_DROP(
        "trend.performance_drop",
        false,
        { it.trend.performanceDropFraction },
        { c, v -> c.copy(trend = c.trend.copy(performanceDropFraction = v)) },
    ),
    TRAINING_MAX_CONSERVATIVE_FACTOR(
        "training_max.conservative_factor",
        false,
        { it.trainingMax.conservativeFactor },
        { c, v -> c.copy(trainingMax = c.trainingMax.copy(conservativeFactor = v)) },
    ),
    DELOAD_PLANNED_REDUCTION_MIN(
        "deload.planned_reduction_min",
        false,
        { it.deload.plannedReductionMinFraction },
        { c, v -> c.copy(deload = c.deload.copy(plannedReductionMinFraction = v)) },
    ),
    DELOAD_PLANNED_REDUCTION_MAX(
        "deload.planned_reduction_max",
        false,
        { it.deload.plannedReductionMaxFraction },
        { c, v -> c.copy(deload = c.deload.copy(plannedReductionMaxFraction = v)) },
    ),
    SPECIALIZATION_INCLINE_REDUCTION_MIN(
        "specialization.incline_reduction_min",
        false,
        { it.specialization.inclineReductionMinFraction },
        { c, v -> c.copy(specialization = c.specialization.copy(inclineReductionMinFraction = v)) },
    ),
    SPECIALIZATION_INCLINE_REDUCTION_MAX(
        "specialization.incline_reduction_max",
        false,
        { it.specialization.inclineReductionMaxFraction },
        { c, v -> c.copy(specialization = c.specialization.copy(inclineReductionMaxFraction = v)) },
    ),
    ;

    fun valueIn(config: RuleConfig): Double = read(config)

    internal fun applyTo(
        config: RuleConfig,
        value: Double,
    ): RuleConfig = write(config, value)

    companion object {
        fun fromCode(code: String): RuleOverrideKey? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Korisnicki pragovi (`training_profile.rule_overrides_json`): `{ kljuc: broj }`. Pravi se samo kroz `of`/`fromJson`,
 * koji odbijaju nepoznat kljuc, vrednost van `[min, max]`, neceo broj za celobrojan kljuc i min > max posle
 * primene. Kljucevi su sortirani po kodu, pa je JSON (i hes) deterministican.
 */
class RuleOverrides private constructor(
    val values: Map<RuleOverrideKey, Double>,
) {
    /** `{ kod: broj }`, kljucevi sortirani po kodu. */
    fun toJson(): JsonObject = JsonObject(values.entries.associate { (k, v) -> k.code to JsonPrimitive(v) })

    /**
     * Spoj: vrednosti iz `other` pobedjuju po kljucu (npr. podrazumevano pa korisnik). Rezultat se ponovo proverava.
     * Radi nad razlikama od baze: kljuc koji je u `other` jednak baznoj vrednosti je vec izbacen u `of`, pa raniji
     * sloj ostaje.
     */
    fun merge(
        other: RuleOverrides,
        config: RuleConfig,
    ): RuleOverrides = of(values.mapKeys { it.key.code } + other.values.mapKeys { it.key.code }, config)

    /** Efektivna konfiguracija (DB `rule_config.effective_json`); id ostaje isti, hes se menja. */
    fun applyTo(config: RuleConfig): RuleConfig = values.entries.fold(config) { c, (k, v) -> k.applyTo(c, v) }

    fun isEmpty(): Boolean = values.isEmpty()

    override fun equals(other: Any?): Boolean = other is RuleOverrides && other.values == values

    override fun hashCode(): Int = values.hashCode()

    override fun toString(): String = "RuleOverrides(${toJson()})"

    companion object {
        val NONE: RuleOverrides = RuleOverrides(emptyMap())

        /**
         * Proverava i pravi pragove; greska je `EngineException("invalid_override")`. Kljucevi cija je vrednost
         * jednaka baznoj iz `config` se izbacuju (nisu izmena), pa je `between(config, of(p).applyTo(config)) == of(p)`
         * i hes ulaza je isti pre i posle cuvanja.
         */
        fun of(
            raw: Map<String, Double>,
            config: RuleConfig,
        ): RuleOverrides {
            val checked =
                raw.entries.sortedBy { it.key }.associate { (code, value) ->
                    val key = RuleOverrideKey.fromCode(code) ?: invalid("Nepoznat prag: $code")
                    val bound = config.overrideBounds[code] ?: invalid("Prag $code nema opseg u ${config.id}")
                    if (!value.isFinite() || value < bound.min || value > bound.max) {
                        invalid("Prag $code = $value je van [${bound.min}, ${bound.max}]")
                    }
                    if (key.integer && floor(value) != value) invalid("Prag $code mora biti ceo broj")
                    key to value
                }
            val overrides = RuleOverrides(checked.filter { (key, value) -> key.valueIn(config) != value })
            val effective = overrides.applyTo(config)
            requireOrdered(
                effective.readiness.yellowMultiReductionMinFraction,
                effective.readiness.yellowMultiReductionMaxFraction,
            )
            requireOrdered(effective.deload.plannedReductionMinFraction, effective.deload.plannedReductionMaxFraction)
            requireOrdered(
                effective.specialization.inclineReductionMinFraction,
                effective.specialization.inclineReductionMaxFraction,
            )
            return overrides
        }

        /**
         * Pragovi po kojima se `effective` razlikuje od `base` (samo kljucevi iz liste, sortirano). Engine dobija
         * efektivnu konfiguraciju, pa ovako vraca `overrides` za v2 `inputsHash` bez dodatnog parametra.
         */
        fun between(
            base: RuleConfig,
            effective: RuleConfig,
        ): RuleOverrides =
            RuleOverrides(
                RuleOverrideKey.entries
                    .sortedBy { it.code }
                    .filter { it.valueIn(base) != it.valueIn(effective) }
                    .associateWith { it.valueIn(effective) },
            )

        /** Iz `rule_overrides_json`; svaka vrednost mora biti broj. */
        fun fromJson(
            json: JsonObject,
            config: RuleConfig,
        ): RuleOverrides =
            of(
                json.mapValues { (code, v) ->
                    (v as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: invalid("Prag $code nije broj")
                },
                config,
            )

        private fun requireOrdered(
            min: Double,
            max: Double,
        ) {
            if (min > max) invalid("Donja granica $min je veca od gornje $max")
        }

        private fun invalid(message: String): Nothing = throw EngineException("invalid_override", message)
    }
}
