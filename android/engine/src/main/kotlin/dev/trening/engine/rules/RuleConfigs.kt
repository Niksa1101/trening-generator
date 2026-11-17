package dev.trening.engine.rules

import dev.trening.engine.canonical.Canonical
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom

/** Registar konfiguracija pravila (TECH 4.8). Snapshot cuva `ruleConfigId` i `ruleConfigHash`. */
object RuleConfigs {
    const val V1_ID: String = "rules-2026.11-v1"

    private val affectedStop = listOf(SafetyAction.STOP_AFFECTED, SafetyAction.SEEK_ASSESSMENT)
    private val urgent = listOf(SafetyAction.STOP_SESSION, SafetyAction.URGENT_CARE)

    /** Inicijalne heuristike PRD v2 (F7, F16-F20, TECH 4.6). */
    val V1: RuleConfig =
        RuleConfig(
            id = V1_ID,
            readiness =
                ReadinessRules(
                    sleepHoursYellowBelow = 6.0,
                    energyYellowAtMost = 2,
                    fatigueYellowAtLeast = 4,
                    stressYellowAtLeast = 4,
                    yellowMultiReductionMinFraction = 0.15,
                    yellowMultiReductionMaxFraction = 0.25,
                    yellowMultiSignals = 2,
                    personalBaselineMinDays = 7,
                ),
            trend = TrendRules(windowSessions = 3, badSessionsInWindow = 2, performanceDropFraction = 0.10),
            trainingMax =
                TrainingMaxRules(
                    revisionMaxIncreaseFraction = 0.05,
                    revisionMaxIncreaseReps = 1,
                    conservativeFactor = 1.0,
                ),
            deload =
                DeloadRules(
                    plannedReductionMinFraction = 0.30,
                    plannedReductionMaxFraction = 0.50,
                    transitionWeeksDefault = 2,
                ),
            specialization =
                SpecializationRules(
                    inclineReductionMinFraction = 0.30,
                    inclineReductionMaxFraction = 0.50,
                    decline =
                        AccessoryRange(
                            setsMin = 1,
                            setsMax = 2,
                            repsMin = 8,
                            repsMax = 15,
                            rirMin = 2,
                            rirMax = 4,
                            restSecMin = 90,
                            restSecMax = 150,
                            exposuresPerWeek = 1,
                        ),
                    lateralRaise =
                        AccessoryRange(
                            setsMin = 1,
                            setsMax = 2,
                            repsMin = 12,
                            repsMax = 20,
                            rirMin = 3,
                            rirMax = 4,
                            restSecMin = 60,
                            restSecMax = 90,
                            exposuresPerWeek = 2,
                        ),
                    progressionExposuresAtTop = 2,
                    exposuresPerWeekMax = 3,
                ),
            elbow =
                ElbowRules(
                    weeklyGrowthCapFraction = 0.15,
                    minPhaseWeeks = 2,
                    deloadAfterDevelopmentWeeks = 3,
                    proposalMinDays = 14,
                    proposalMinTrainings = 3,
                ),
            validator = ValidatorRules(maxFixpointPasses = 3),
            hardStop =
                listOf(
                    HardStopRule(SafetySymptom.SHARP_PAIN, affectedStop),
                    HardStopRule(SafetySymptom.TINGLING, affectedStop),
                    HardStopRule(SafetySymptom.NUMBNESS, affectedStop),
                    HardStopRule(SafetySymptom.NEW_SWELLING, affectedStop),
                    HardStopRule(SafetySymptom.SUDDEN_WEAKNESS, affectedStop),
                    HardStopRule(SafetySymptom.PROGRESSIVE_PAIN, affectedStop),
                    HardStopRule(SafetySymptom.NIGHT_PAIN, affectedStop),
                    HardStopRule(SafetySymptom.CHEST_PAIN, urgent),
                    HardStopRule(SafetySymptom.FAINTING, urgent),
                    HardStopRule(SafetySymptom.SEVERE_DYSPNEA, urgent),
                    HardStopRule(SafetySymptom.PALPITATIONS, urgent),
                    HardStopRule(SafetySymptom.ACUTE_ILLNESS, listOf(SafetyAction.STOP_SESSION)),
                ),
            combinable =
                listOf(
                    CombinablePair(ReasonCode.PLANNED_DELOAD, ReasonCode.READINESS_YELLOW_MULTI),
                    CombinablePair(ReasonCode.TAPER, ReasonCode.READINESS_YELLOW_MULTI),
                ),
            overrideBounds =
                mapOf(
                    RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW.code to OverrideBound(5.0, 8.0),
                    RuleOverrideKey.READINESS_ENERGY_YELLOW_AT_MOST.code to OverrideBound(1.0, 3.0),
                    RuleOverrideKey.READINESS_FATIGUE_YELLOW_AT_LEAST.code to OverrideBound(3.0, 5.0),
                    RuleOverrideKey.READINESS_STRESS_YELLOW_AT_LEAST.code to OverrideBound(3.0, 5.0),
                    RuleOverrideKey.READINESS_YELLOW_MULTI_REDUCTION_MIN.code to OverrideBound(0.10, 0.25),
                    RuleOverrideKey.READINESS_YELLOW_MULTI_REDUCTION_MAX.code to OverrideBound(0.15, 0.30),
                    RuleOverrideKey.TREND_PERFORMANCE_DROP.code to OverrideBound(0.05, 0.20),
                    RuleOverrideKey.TRAINING_MAX_CONSERVATIVE_FACTOR.code to OverrideBound(0.85, 1.0),
                    RuleOverrideKey.DELOAD_PLANNED_REDUCTION_MIN.code to OverrideBound(0.30, 0.50),
                    RuleOverrideKey.DELOAD_PLANNED_REDUCTION_MAX.code to OverrideBound(0.30, 0.50),
                    RuleOverrideKey.SPECIALIZATION_INCLINE_REDUCTION_MIN.code to OverrideBound(0.0, 0.50),
                    RuleOverrideKey.SPECIALIZATION_INCLINE_REDUCTION_MAX.code to OverrideBound(0.0, 0.50),
                ),
        )

    /** Sve konfiguracije po id-u. Stare se nikad ne brisu ni menjaju (snapshot ih referencira). */
    val byId: Map<String, RuleConfig> = listOf(V1).associateBy { it.id }

    /** Trenutna konfiguracija za nove odluke. */
    val current: RuleConfig = V1

    /** Konfiguracija po id-u; nepoznat id je greska ulaza. */
    fun get(id: String): RuleConfig =
        byId[id] ?: throw EngineException("unknown_rule_config", "Nepoznata konfiguracija pravila: $id")

    /** Kanonski JSON konfiguracije (DB `rule_config.effective_json`). */
    fun canonicalJson(config: RuleConfig): String =
        Canonical.canonicalJson(EngineJson.encodeToJsonElement(RuleConfig.serializer(), config))

    /** `ruleConfigHash` = SHA-256 JCS-a konfiguracije (TECH 4.8); za efektivnu: `hash(overrides.applyTo(config))`. */
    fun hash(config: RuleConfig): String = Canonical.sha256Hex(canonicalJson(config))
}
