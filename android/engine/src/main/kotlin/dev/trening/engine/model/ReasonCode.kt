package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Zatvoren katalog razloga izmena (D100): unija DB 2.3 i TECH 4.7. Konstanta je SCREAMING_SNAKE, a `code`
 * je lowercase snake_case koji ide u bazu (`reason_code`) i u `provenance_json`. Kad DB i TECH imenuju isti
 * pojam, vazi ime iz DB-a (npr. TECH `SLOT_PRE_HEAVY_CAP` je `slot_heavy_cap`). Grupa iz TECH-a je
 * `Modification.stage`, ne deo koda.
 *
 * Append-only (README 5): nov kod se dodaje na kraj, uz srpski tekst u `:app` `format/` (T036).
 */
@Serializable
enum class ReasonCode(
    override val code: String,
) : Coded {
    // DB 2.3: Plan
    @SerialName("initial_plan")
    INITIAL_PLAN("initial_plan"),

    // DB 2.3: Readiness (F16)
    @SerialName("readiness_yellow_single")
    READINESS_YELLOW_SINGLE("readiness_yellow_single"),

    @SerialName("readiness_yellow_multi")
    READINESS_YELLOW_MULTI("readiness_yellow_multi"),

    @SerialName("readiness_red")
    READINESS_RED("readiness_red"),

    @SerialName("missing_check_in")
    MISSING_CHECK_IN("missing_check_in"),

    @SerialName("local_pain")
    LOCAL_PAIN("local_pain"),

    // DB 2.3: Povreda i bezbednost (F17)
    @SerialName("safety_stop")
    SAFETY_STOP("safety_stop"),

    @SerialName("injury_activated")
    INJURY_ACTIVATED("injury_activated"),

    @SerialName("injury_tightened")
    INJURY_TIGHTENED("injury_tightened"),

    @SerialName("injury_released")
    INJURY_RELEASED("injury_released"),

    // DB 2.3: L/P odluke
    @SerialName("phase_forward")
    PHASE_FORWARD("phase_forward"),

    @SerialName("phase_repeat")
    PHASE_REPEAT("phase_repeat"),

    @SerialName("phase_back")
    PHASE_BACK("phase_back"),

    @SerialName("phase_immediate_regression")
    PHASE_IMMEDIATE_REGRESSION("phase_immediate_regression"),

    // DB 2.3: Prelazne faze (F18.1)
    @SerialName("planned_deload")
    PLANNED_DELOAD("planned_deload"),

    @SerialName("reactive_deload")
    REACTIVE_DELOAD("reactive_deload"),

    @SerialName("injury_deload")
    INJURY_DELOAD("injury_deload"),

    @SerialName("taper")
    TAPER("taper"),

    @SerialName("deload_merge")
    DELOAD_MERGE("deload_merge"),

    // DB 2.3: Pomocne faze
    @SerialName("bridge_entry")
    BRIDGE_ENTRY("bridge_entry"),

    @SerialName("bridge_exit")
    BRIDGE_EXIT("bridge_exit"),

    @SerialName("pause_entry")
    PAUSE_ENTRY("pause_entry"),

    @SerialName("pause_exit")
    PAUSE_EXIT("pause_exit"),

    // DB 2.3: Retest (F18.2)
    @SerialName("retest_deferred")
    RETEST_DEFERRED("retest_deferred"),

    @SerialName("retest_partial")
    RETEST_PARTIAL("retest_partial"),

    @SerialName("retest_submax")
    RETEST_SUBMAX("retest_submax"),

    // DB 2.3: Training max (F19)
    @SerialName("tm_initial")
    TM_INITIAL("tm_initial"),

    @SerialName("tm_trend_down")
    TM_TREND_DOWN("tm_trend_down"),

    @SerialName("tm_trend_up")
    TM_TREND_UP("tm_trend_up"),

    @SerialName("tm_manual")
    TM_MANUAL("tm_manual"),

    @SerialName("tm_protocol_change")
    TM_PROTOCOL_CHANGE("tm_protocol_change"),

    // DB 2.3: Podesavanja koja menjaju buducnost
    @SerialName("schedule_change")
    SCHEDULE_CHANGE("schedule_change"),

    @SerialName("equipment_change")
    EQUIPMENT_CHANGE("equipment_change"),

    @SerialName("equipment_missing")
    EQUIPMENT_MISSING("equipment_missing"),

    // DB 2.3: Budzet, +15%, finalni validator, doza 0
    @SerialName("budget_cap")
    BUDGET_CAP("budget_cap"),

    @SerialName("weekly_growth_cap")
    WEEKLY_GROWTH_CAP("weekly_growth_cap"),

    @SerialName("rounding_cap")
    ROUNDING_CAP("rounding_cap"),

    @SerialName("dose_zero_omitted")
    DOSE_ZERO_OMITTED("dose_zero_omitted"),

    // DB 2.3: Specijalizacija (F20)
    @SerialName("specialization_rebalance")
    SPECIALIZATION_REBALANCE("specialization_rebalance"),

    @SerialName("incline_reduced")
    INCLINE_REDUCED("incline_reduced"),

    @SerialName("accessory_added")
    ACCESSORY_ADDED("accessory_added"),

    @SerialName("accessory_omitted")
    ACCESSORY_OMITTED("accessory_omitted"),

    // DB 2.3: Double progression (F20.3)
    @SerialName("accessory_load_up")
    ACCESSORY_LOAD_UP("accessory_load_up"),

    @SerialName("accessory_reps_up")
    ACCESSORY_REPS_UP("accessory_reps_up"),

    @SerialName("accessory_set_up")
    ACCESSORY_SET_UP("accessory_set_up"),

    @SerialName("accessory_reduce")
    ACCESSORY_REDUCE("accessory_reduce"),

    // DB 2.3: Korisnik
    @SerialName("user_reduce")
    USER_REDUCE("user_reduce"),

    @SerialName("user_skip")
    USER_SKIP("user_skip"),

    @SerialName("user_choice")
    USER_CHOICE("user_choice"),

    // DB 2.3: Periodizacija (F14.3, AT27)
    @SerialName("next_cycle_recommendation")
    NEXT_CYCLE_RECOMMENDATION("next_cycle_recommendation"),

    @SerialName("macrocycle_extend")
    MACROCYCLE_EXTEND("macrocycle_extend"),

    @SerialName("macrocycle_fewer_cycles")
    MACROCYCLE_FEWER_CYCLES("macrocycle_fewer_cycles"),

    // DB 2.3: Raspored (F3.4)
    @SerialName("slot_heavy_cap")
    SLOT_HEAVY_CAP("slot_heavy_cap"),

    // TECH 4.7 SLOT_*
    @SerialName("slot_deheavy")
    SLOT_DEHEAVY("slot_deheavy"),

    @SerialName("slot_omitted")
    SLOT_OMITTED("slot_omitted"),

    @SerialName("slot_emom_only")
    SLOT_EMOM_ONLY("slot_emom_only"),

    // TECH 4.7 INJURY_*
    @SerialName("injury_phase_cap")
    INJURY_PHASE_CAP("injury_phase_cap"),

    @SerialName("injury_forbidden_family")
    INJURY_FORBIDDEN_FAMILY("injury_forbidden_family"),

    @SerialName("injury_substitution")
    INJURY_SUBSTITUTION("injury_substitution"),

    @SerialName("injury_hold_bh_to_th")
    INJURY_HOLD_BH_TO_TH("injury_hold_bh_to_th"),

    @SerialName("injury_penalty_removed")
    INJURY_PENALTY_REMOVED("injury_penalty_removed"),

    @SerialName("injury_tolerated_reference")
    INJURY_TOLERATED_REFERENCE("injury_tolerated_reference"),

    // TECH 4.7 TM_*
    @SerialName("tm_conservative_factor")
    TM_CONSERVATIVE_FACTOR("tm_conservative_factor"),

    @SerialName("tm_derived")
    TM_DERIVED("tm_derived"),

    @SerialName("tm_deferred")
    TM_DEFERRED("tm_deferred"),

    // TECH 4.7 SPEC_*
    @SerialName("spec_decline_added")
    SPEC_DECLINE_ADDED("spec_decline_added"),

    @SerialName("spec_lateral_raise")
    SPEC_LATERAL_RAISE("spec_lateral_raise"),

    @SerialName("spec_no_equipment")
    SPEC_NO_EQUIPMENT("spec_no_equipment"),

    @SerialName("spec_no_budget")
    SPEC_NO_BUDGET("spec_no_budget"),

    @SerialName("spec_rehab_protected")
    SPEC_REHAB_PROTECTED("spec_rehab_protected"),

    // TECH 4.7 BUDGET_*, PROGRESSION_*
    @SerialName("budget_accessory_dropped")
    BUDGET_ACCESSORY_DROPPED("budget_accessory_dropped"),

    @SerialName("progression_one_dimension")
    PROGRESSION_ONE_DIMENSION("progression_one_dimension"),

    // TECH 4.7 VALIDATOR_*
    @SerialName("validator_forbidden_in_hidden_block")
    VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK("validator_forbidden_in_hidden_block"),

    @SerialName("validator_cap_exceeded")
    VALIDATOR_CAP_EXCEEDED("validator_cap_exceeded"),

    @SerialName("validator_no_safe_solution")
    VALIDATOR_NO_SAFE_SOLUTION("validator_no_safe_solution"),

    // T023 (D149): odbijanja prelaza stanja (DB 5.9). Srpski tekst dodaje T036.
    @SerialName("transition_not_allowed")
    TRANSITION_NOT_ALLOWED("transition_not_allowed"),

    @SerialName("guard_battery_missing")
    GUARD_BATTERY_MISSING("guard_battery_missing"),

    @SerialName("guard_baseline_missing")
    GUARD_BASELINE_MISSING("guard_baseline_missing"),

    @SerialName("guard_active_cycle_exists")
    GUARD_ACTIVE_CYCLE_EXISTS("guard_active_cycle_exists"),

    @SerialName("guard_cycle_in_progress")
    GUARD_CYCLE_IN_PROGRESS("guard_cycle_in_progress"),

    @SerialName("guard_macrocycle_not_ready")
    GUARD_MACROCYCLE_NOT_READY("guard_macrocycle_not_ready"),

    @SerialName("guard_skip_reason_missing")
    GUARD_SKIP_REASON_MISSING("guard_skip_reason_missing"),

    @SerialName("guard_session_closed")
    GUARD_SESSION_CLOSED("guard_session_closed"),

    @SerialName("guard_confirmation_missing")
    GUARD_CONFIRMATION_MISSING("guard_confirmation_missing"),

    @SerialName("guard_criteria_unmet")
    GUARD_CRITERIA_UNMET("guard_criteria_unmet"),

    @SerialName("guard_stale_basis")
    GUARD_STALE_BASIS("guard_stale_basis"),

    @SerialName("guard_battery_locked")
    GUARD_BATTERY_LOCKED("guard_battery_locked"),
}
