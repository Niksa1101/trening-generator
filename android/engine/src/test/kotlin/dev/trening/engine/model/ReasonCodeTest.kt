package dev.trening.engine.model

import kotlinx.serialization.serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Katalog razloga (D100): format, jedinstvenost, ceo DB 2.3 i preimenovani TECH 4.7 kodovi. */
class ReasonCodeTest {
    private val codes = ReasonCode.entries.map { it.code }

    /** DB 2.3, prepisano iz tabele. */
    private val db23 =
        """
        initial_plan readiness_yellow_single readiness_yellow_multi readiness_red missing_check_in local_pain
        safety_stop injury_activated injury_tightened injury_released
        phase_forward phase_repeat phase_back phase_immediate_regression
        planned_deload reactive_deload injury_deload taper deload_merge
        bridge_entry bridge_exit pause_entry pause_exit
        retest_deferred retest_partial retest_submax
        tm_initial tm_trend_down tm_trend_up tm_manual tm_protocol_change
        schedule_change equipment_change equipment_missing
        budget_cap weekly_growth_cap rounding_cap dose_zero_omitted
        specialization_rebalance incline_reduced accessory_added accessory_omitted
        accessory_load_up accessory_reps_up accessory_set_up accessory_reduce
        user_reduce user_skip user_choice
        next_cycle_recommendation macrocycle_extend macrocycle_fewer_cycles
        slot_heavy_cap
        """.split(Regex("\\s+")).filter {
            it.isNotBlank()
        }

    /** D100: TECH ime -> DB kod. */
    private val renamed =
        mapOf(
            "SLOT_PRE_HEAVY_CAP" to "slot_heavy_cap",
            "INJURY_HARD_STOP" to "safety_stop",
            "DELOAD_PLANNED" to "planned_deload",
            "DELOAD_REACTIVE" to "reactive_deload",
            "DELOAD_INJURY" to "injury_deload",
            "DELOAD_MERGED" to "deload_merge",
            "TAPER" to "taper",
            "READINESS_YELLOW_HOLD" to "readiness_yellow_single",
            "READINESS_YELLOW_REDUCE" to "readiness_yellow_multi",
            "READINESS_RED_STOP" to "readiness_red",
            "READINESS_MISSING_NO_INCREASE" to "missing_check_in",
            "TM_FROM_OBSERVED" to "tm_initial",
            "BUDGET_FAMILY_LIMIT" to "budget_cap",
            "PROGRESSION_WEEKLY_CAP" to "weekly_growth_cap",
            "ROUNDING_CAP_RECHECK" to "rounding_cap",
            "ZERO_DOSE_OMITTED" to "dose_zero_omitted",
            "SPEC_INCLINE_REDUCED" to "incline_reduced",
        )

    /** Ostali TECH 4.7 kodovi, malim slovima. */
    private val techLowercase =
        listOf(
            "SLOT_DEHEAVY",
            "SLOT_OMITTED",
            "SLOT_EMOM_ONLY",
            "INJURY_PHASE_CAP",
            "INJURY_FORBIDDEN_FAMILY",
            "INJURY_SUBSTITUTION",
            "INJURY_HOLD_BH_TO_TH",
            "INJURY_PENALTY_REMOVED",
            "INJURY_TOLERATED_REFERENCE",
            "TM_CONSERVATIVE_FACTOR",
            "TM_DERIVED",
            "TM_DEFERRED",
            "SPEC_DECLINE_ADDED",
            "SPEC_LATERAL_RAISE",
            "SPEC_NO_EQUIPMENT",
            "SPEC_NO_BUDGET",
            "SPEC_REHAB_PROTECTED",
            "BUDGET_ACCESSORY_DROPPED",
            "PROGRESSION_ONE_DIMENSION",
            "VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK",
            "VALIDATOR_CAP_EXCEEDED",
            "VALIDATOR_NO_SAFE_SOLUTION",
        )

    @Test
    fun `svaki kod je lowercase snake_case, jedinstven i jednak imenu konstante`() {
        val format = Regex("^[a-z][a-z0-9_]*$")
        ReasonCode.entries.forEach {
            assertTrue(format.matches(it.code), it.code)
            assertEquals(it.name.lowercase(), it.code)
        }
        assertEquals(codes.size, codes.toSet().size)
    }

    @Test
    fun `katalog sadrzi ceo DB 2_3`() {
        assertEquals(53, db23.size)
        assertEquals(emptyList<String>(), db23 - codes.toSet())
    }

    @Test
    fun `TECH 4_7 kodovi su u katalogu, preimenovani po D100`() {
        assertEquals(emptyList<String>(), renamed.values - codes.toSet())
        assertEquals(emptyList<String>(), techLowercase.map { it.lowercase() } - codes.toSet())
        // TECH imena koja D100 preimenuje ne postoje kao zaseban kod (osim TAPER, gde su ista).
        val stale = renamed.keys.map { it.lowercase() }.filter { it != "taper" && it in codes }
        assertEquals(emptyList<String>(), stale)
    }

    @Test
    fun `JSON je kod`() {
        val ser = serializer<ReasonCode>()
        ReasonCode.entries.forEach {
            assertEquals("\"${it.code}\"", EngineJson.encodeToString(ser, it))
            assertEquals(it, EngineJson.decodeFromString(ser, "\"${it.code}\""))
            assertEquals(it, fromCode<ReasonCode>(it.code))
        }
    }
}
