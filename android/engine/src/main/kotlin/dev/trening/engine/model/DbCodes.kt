package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Novi enum-i iz DB 2.2 (D100, T009). `code` je TEXT u bazi; DbCodesTest poredi kodove sa DB 2.2.
// Vrednosti se samo dodaju (append-only); promena postojeceg koda menja bazu i snapshot-e.

/** `macrocycle_status`: Stanje makrociklusa (TECH 5.3). */
@Serializable
enum class MacrocycleStatus(
    override val code: String,
) : Coded {
    @SerialName("draft")
    DRAFT("draft"),

    @SerialName("active")
    ACTIVE("active"),

    @SerialName("review")
    REVIEW("review"),

    @SerialName("completed")
    COMPLETED("completed"),

    @SerialName("archived")
    ARCHIVED("archived"),
}

/** `cycle_status`: Stanje ciklusa (TECH 5.3; `testing` ukljucuje kalibraciju, `deload` taper). */
@Serializable
enum class CycleStatus(
    override val code: String,
) : Coded {
    @SerialName("proposed")
    PROPOSED("proposed"),

    @SerialName("testing")
    TESTING("testing"),

    @SerialName("calibrating")
    CALIBRATING("calibrating"),

    @SerialName("training")
    TRAINING("training"),

    @SerialName("deload")
    DELOAD("deload"),

    @SerialName("taper")
    TAPER("taper"),

    @SerialName("retesting")
    RETESTING("retesting"),

    @SerialName("bridge")
    BRIDGE("bridge"),

    @SerialName("paused")
    PAUSED("paused"),

    @SerialName("assessment_required")
    ASSESSMENT_REQUIRED("assessment_required"),

    @SerialName("completed")
    COMPLETED("completed"),

    @SerialName("aborted")
    ABORTED("aborted"),

    @SerialName("discarded")
    DISCARDED("discarded"),
}

/** `session_status`: Stanje sesije (TECH 5.3). */
@Serializable
enum class SessionStatus(
    override val code: String,
) : Coded {
    @SerialName("planned")
    PLANNED("planned"),

    @SerialName("ready")
    READY("ready"),

    @SerialName("adjusted")
    ADJUSTED("adjusted"),

    @SerialName("in_progress")
    IN_PROGRESS("in_progress"),

    @SerialName("completed")
    COMPLETED("completed"),

    @SerialName("partial")
    PARTIAL("partial"),

    @SerialName("skipped")
    SKIPPED("skipped"),
}

/** `decision_status`: Stanje predloga; `obsolete` = zamenjen novijim predlogom ili promenom stanja. */
@Serializable
enum class DecisionStatus(
    override val code: String,
) : Coded {
    @SerialName("proposed")
    PROPOSED("proposed"),

    @SerialName("confirmed")
    CONFIRMED("confirmed"),

    @SerialName("rejected")
    REJECTED("rejected"),

    @SerialName("expired")
    EXPIRED("expired"),

    @SerialName("obsolete")
    OBSOLETE("obsolete"),
}

/** `change_source`: Ko je napravio izmenu (`safety` = hard stop, odmah; `system` = datum/raspored). */
@Serializable
enum class ChangeSource(
    override val code: String,
) : Coded {
    @SerialName("engine")
    ENGINE("engine"),

    @SerialName("user")
    USER("user"),

    @SerialName("safety")
    SAFETY("safety"),

    @SerialName("system")
    SYSTEM("system"),

    @SerialName("restore")
    RESTORE("restore"),
}

/** `plan_version_kind`: Vrsta verzije plana. */
@Serializable
enum class PlanVersionKind(
    override val code: String,
) : Coded {
    @SerialName("baseline")
    BASELINE("baseline"),

    @SerialName("revision")
    REVISION("revision"),
}

/** `plan_layer`: Nivo plana: `plan` (baseline/odobrena revizija) ili `session` (snapshot sesije). */
@Serializable
enum class PlanLayer(
    override val code: String,
) : Coded {
    @SerialName("plan")
    PLAN("plan"),

    @SerialName("session")
    SESSION("session"),
}

/** `adjustment_scope`: Opseg izmene plana. */
@Serializable
enum class AdjustmentScope(
    override val code: String,
) : Coded {
    @SerialName("set")
    SET("set"),

    @SerialName("item")
    ITEM("item"),

    @SerialName("block")
    BLOCK("block"),

    @SerialName("session")
    SESSION("session"),

    @SerialName("week")
    WEEK("week"),

    @SerialName("cycle")
    CYCLE("cycle"),

    @SerialName("macrocycle")
    MACROCYCLE("macrocycle"),
}

/** `adjustment_action`: Vrsta izmene plana. */
@Serializable
enum class AdjustmentAction(
    override val code: String,
) : Coded {
    @SerialName("reduce_sets")
    REDUCE_SETS("reduce_sets"),

    @SerialName("reduce_reps")
    REDUCE_REPS("reduce_reps"),

    @SerialName("reduce_pct")
    REDUCE_PCT("reduce_pct"),

    @SerialName("extend_rest")
    EXTEND_REST("extend_rest"),

    @SerialName("remove_item")
    REMOVE_ITEM("remove_item"),

    @SerialName("remove_block")
    REMOVE_BLOCK("remove_block"),

    @SerialName("substitute")
    SUBSTITUTE("substitute"),

    @SerialName("stop_remaining")
    STOP_REMAINING("stop_remaining"),

    @SerialName("skip_session")
    SKIP_SESSION("skip_session"),

    @SerialName("replace_day")
    REPLACE_DAY("replace_day"),

    @SerialName("add_item")
    ADD_ITEM("add_item"),

    @SerialName("change_load")
    CHANGE_LOAD("change_load"),

    @SerialName("change_variant")
    CHANGE_VARIANT("change_variant"),
}

/** `day_role`: Uloga dana u mikrociklusu (PRD F15.1). Nije v1 `DayRole` (upper/noge sablona). */
@Serializable
enum class TrainingDayRole(
    override val code: String,
) : Coded {
    @SerialName("performance")
    PERFORMANCE("performance"),

    @SerialName("strength_control")
    STRENGTH_CONTROL("strength_control"),

    @SerialName("volume_hypertrophy")
    VOLUME_HYPERTROPHY("volume_hypertrophy"),

    @SerialName("volume_endurance")
    VOLUME_ENDURANCE("volume_endurance"),

    @SerialName("density_technique")
    DENSITY_TECHNIQUE("density_technique"),

    @SerialName("rest")
    REST("rest"),

    @SerialName("test")
    TEST("test"),
}

/** `item_role`: Uloga stavke plana. */
@Serializable
enum class ItemRole(
    override val code: String,
) : Coded {
    @SerialName("main")
    MAIN("main"),

    @SerialName("maintenance")
    MAINTENANCE("maintenance"),

    @SerialName("accessory")
    ACCESSORY("accessory"),

    @SerialName("optional")
    OPTIONAL("optional"),

    @SerialName("rehab")
    REHAB("rehab"),

    @SerialName("test")
    TEST("test"),
}

/** `readiness_status`: Status spremnosti (PRD F16.2). */
@Serializable
enum class ReadinessStatus(
    override val code: String,
) : Coded {
    @SerialName("green")
    GREEN("green"),

    @SerialName("yellow")
    YELLOW("yellow"),

    @SerialName("red")
    RED("red"),

    @SerialName("missing")
    MISSING("missing"),
}

/** `skip_reason`: Razlog preskakanja (PRD F5.2). */
@Serializable
enum class SkipReason(
    override val code: String,
) : Coded {
    @SerialName("time")
    TIME("time"),

    @SerialName("equipment")
    EQUIPMENT("equipment"),

    @SerialName("fatigue")
    FATIGUE("fatigue"),

    @SerialName("pain")
    PAIN("pain"),

    @SerialName("safety")
    SAFETY("safety"),

    @SerialName("other")
    OTHER("other"),
}

/** `session_end_reason`: Razlog kraja sesije. */
@Serializable
enum class SessionEndReason(
    override val code: String,
) : Coded {
    @SerialName("normal")
    NORMAL("normal"),

    @SerialName("safety_stop")
    SAFETY_STOP("safety_stop"),

    @SerialName("user_stop")
    USER_STOP("user_stop"),

    @SerialName("time_limit")
    TIME_LIMIT("time_limit"),
}

/** `test_battery_kind`: Vrsta baterije testova. */
@Serializable
enum class TestBatteryKind(
    override val code: String,
) : Coded {
    @SerialName("initial")
    INITIAL("initial"),

    @SerialName("retest")
    RETEST("retest"),

    @SerialName("partial_retest")
    PARTIAL_RETEST("partial_retest"),

    @SerialName("calibration")
    CALIBRATION("calibration"),
}

/** `test_battery_status`: Stanje baterije testova. */
@Serializable
enum class TestBatteryStatus(
    override val code: String,
) : Coded {
    @SerialName("planned")
    PLANNED("planned"),

    @SerialName("in_progress")
    IN_PROGRESS("in_progress"),

    @SerialName("locked")
    LOCKED("locked"),

    @SerialName("cancelled")
    CANCELLED("cancelled"),
}

/** `test_result_status`: Ishod jednog testa (PRD F18.2: rezultat moze ostati `deferred`). */
@Serializable
enum class TestResultStatus(
    override val code: String,
) : Coded {
    @SerialName("observed")
    OBSERVED("observed"),

    @SerialName("deferred")
    DEFERRED("deferred"),

    @SerialName("not_tested")
    NOT_TESTED("not_tested"),

    @SerialName("aborted")
    ABORTED("aborted"),
}

/** `test_comparability`: Uporedivost testa sa prethodnim (PRD F19.1). */
@Serializable
enum class TestComparability(
    override val code: String,
) : Coded {
    @SerialName("comparable")
    COMPARABLE("comparable"),

    @SerialName("not_comparable")
    NOT_COMPARABLE("not_comparable"),

    @SerialName("new_reference")
    NEW_REFERENCE("new_reference"),

    @SerialName("unknown")
    UNKNOWN("unknown"),
}

/** `retest_readiness`: Odluka o spremnosti za retest (PRD F18.2). */
@Serializable
enum class RetestReadiness(
    override val code: String,
) : Coded {
    @SerialName("standard")
    STANDARD("standard"),

    @SerialName("submaximal")
    SUBMAXIMAL("submaximal"),

    @SerialName("partial")
    PARTIAL("partial"),

    @SerialName("defer")
    DEFER("defer"),

    @SerialName("bridge")
    BRIDGE("bridge"),
}

/** `tm_reason`: Razlog revizije training max-a (PRD F19). */
@Serializable
enum class TmReason(
    override val code: String,
) : Coded {
    @SerialName("initial_test")
    INITIAL_TEST("initial_test"),

    @SerialName("derived")
    DERIVED("derived"),

    @SerialName("rir_adjusted")
    RIR_ADJUSTED("rir_adjusted"),

    @SerialName("carried_over")
    CARRIED_OVER("carried_over"),

    @SerialName("retest")
    RETEST("retest"),

    @SerialName("trend_down")
    TREND_DOWN("trend_down"),

    @SerialName("trend_up")
    TREND_UP("trend_up"),

    @SerialName("injury_conservative")
    INJURY_CONSERVATIVE("injury_conservative"),

    @SerialName("protocol_change")
    PROTOCOL_CHANGE("protocol_change"),

    @SerialName("manual")
    MANUAL("manual"),
}

/** `recovery_phase_type`: Vrsta prelazne faze (PRD F18.1). */
@Serializable
enum class RecoveryPhaseType(
    override val code: String,
) : Coded {
    @SerialName("planned_deload")
    PLANNED_DELOAD("planned_deload"),

    @SerialName("reactive_deload")
    REACTIVE_DELOAD("reactive_deload"),

    @SerialName("injury_deload")
    INJURY_DELOAD("injury_deload"),

    @SerialName("taper")
    TAPER("taper"),

    @SerialName("bridge")
    BRIDGE("bridge"),

    @SerialName("pause")
    PAUSE("pause"),
}

/** `recovery_status`: Stanje prelazne faze. */
@Serializable
enum class RecoveryStatus(
    override val code: String,
) : Coded {
    @SerialName("proposed")
    PROPOSED("proposed"),

    @SerialName("scheduled")
    SCHEDULED("scheduled"),

    @SerialName("active")
    ACTIVE("active"),

    @SerialName("completed")
    COMPLETED("completed"),

    @SerialName("cancelled")
    CANCELLED("cancelled"),

    @SerialName("merged")
    MERGED("merged"),

    @SerialName("rejected")
    REJECTED("rejected"),
}

/** `injury_status`: Stanje rezima povrede (PRD F17). */
@Serializable
enum class InjuryStatus(
    override val code: String,
) : Coded {
    @SerialName("active")
    ACTIVE("active"),

    @SerialName("paused")
    PAUSED("paused"),

    @SerialName("assessment_required")
    ASSESSMENT_REQUIRED("assessment_required"),

    @SerialName("resolved")
    RESOLVED("resolved"),
}

/** `injury_activation_source`: Odakle je rezim povrede ukljucen. */
@Serializable
enum class InjuryActivationSource(
    override val code: String,
) : Coded {
    @SerialName("wizard")
    WIZARD("wizard"),

    @SerialName("report_problem")
    REPORT_PROBLEM("report_problem"),

    @SerialName("safety_event")
    SAFETY_EVENT("safety_event"),

    @SerialName("carried_over")
    CARRIED_OVER("carried_over"),
}

/** `phase_trigger`: Sta je pokrenulo promenu L/P faze. */
@Serializable
enum class PhaseTrigger(
    override val code: String,
) : Coded {
    @SerialName("activation")
    ACTIVATION("activation"),

    @SerialName("pain_rule")
    PAIN_RULE("pain_rule"),

    @SerialName("immediate_regression")
    IMMEDIATE_REGRESSION("immediate_regression"),

    @SerialName("user_request")
    USER_REQUEST("user_request"),
}

/** `body_region`: Regija tela za bol i povredu. */
@Serializable
enum class BodyRegion(
    override val code: String,
) : Coded {
    @SerialName("elbow")
    ELBOW("elbow"),

    @SerialName("shoulder")
    SHOULDER("shoulder"),

    @SerialName("wrist")
    WRIST("wrist"),

    @SerialName("knee")
    KNEE("knee"),

    @SerialName("lower_back")
    LOWER_BACK("lower_back"),

    @SerialName("other")
    OTHER("other"),
}

/** `rom_status`: Obim pokreta. */
@Serializable
enum class RomStatus(
    override val code: String,
) : Coded {
    @SerialName("full")
    FULL("full"),

    @SerialName("limited")
    LIMITED("limited"),
}

/** `function_loss`: Gubitak funkcije. */
@Serializable
enum class FunctionLoss(
    override val code: String,
) : Coded {
    @SerialName("none")
    NONE("none"),

    @SerialName("mild")
    MILD("mild"),

    @SerialName("significant")
    SIGNIFICANT("significant"),
}

/** `safety_symptom`: Simptomi hard stop-a (PRD F17); nikad nemaju override (AT11). */
@Serializable
enum class SafetySymptom(
    override val code: String,
) : Coded {
    @SerialName("sharp_pain")
    SHARP_PAIN("sharp_pain"),

    @SerialName("tingling")
    TINGLING("tingling"),

    @SerialName("numbness")
    NUMBNESS("numbness"),

    @SerialName("new_swelling")
    NEW_SWELLING("new_swelling"),

    @SerialName("sudden_weakness")
    SUDDEN_WEAKNESS("sudden_weakness"),

    @SerialName("progressive_pain")
    PROGRESSIVE_PAIN("progressive_pain"),

    @SerialName("night_pain")
    NIGHT_PAIN("night_pain"),

    @SerialName("chest_pain")
    CHEST_PAIN("chest_pain"),

    @SerialName("fainting")
    FAINTING("fainting"),

    @SerialName("severe_dyspnea")
    SEVERE_DYSPNEA("severe_dyspnea"),

    @SerialName("palpitations")
    PALPITATIONS("palpitations"),

    @SerialName("acute_illness")
    ACUTE_ILLNESS("acute_illness"),
}

/** `safety_action`: Akcija posle sigurnosnog signala. */
@Serializable
enum class SafetyAction(
    override val code: String,
) : Coded {
    @SerialName("stop_affected")
    STOP_AFFECTED("stop_affected"),

    @SerialName("stop_session")
    STOP_SESSION("stop_session"),

    @SerialName("seek_assessment")
    SEEK_ASSESSMENT("seek_assessment"),

    @SerialName("urgent_care")
    URGENT_CARE("urgent_care"),
}

/** `spec_priority`: Prioritet specijalizacije (PRD F20.1). */
@Serializable
enum class SpecPriority(
    override val code: String,
) : Coded {
    @SerialName("maintain")
    MAINTAIN("maintain"),

    @SerialName("develop")
    DEVELOP("develop"),

    @SerialName("high")
    HIGH("high"),
}

/** `muscle_group`: Misicna grupa (prosiriva zajedno sa katalogom engine-a). */
@Serializable
enum class MuscleGroup(
    override val code: String,
) : Coded {
    @SerialName("chest_upper")
    CHEST_UPPER("chest_upper"),

    @SerialName("chest")
    CHEST("chest"),

    @SerialName("delt_front")
    DELT_FRONT("delt_front"),

    @SerialName("delt_side")
    DELT_SIDE("delt_side"),

    @SerialName("delt_rear")
    DELT_REAR("delt_rear"),

    @SerialName("triceps")
    TRICEPS("triceps"),

    @SerialName("biceps")
    BICEPS("biceps"),

    @SerialName("forearm")
    FOREARM("forearm"),

    @SerialName("lats")
    LATS("lats"),

    @SerialName("upper_back")
    UPPER_BACK("upper_back"),

    @SerialName("core")
    CORE("core"),

    @SerialName("quads")
    QUADS("quads"),

    @SerialName("hamstrings")
    HAMSTRINGS("hamstrings"),

    @SerialName("glutes")
    GLUTES("glutes"),

    @SerialName("calves")
    CALVES("calves"),
}

/** `accessory_state`: Stanje progresije dodatne vezbe (PRD F20.3). */
@Serializable
enum class AccessoryState(
    override val code: String,
) : Coded {
    @SerialName("calibrating")
    CALIBRATING("calibrating"),

    @SerialName("progressing")
    PROGRESSING("progressing"),

    @SerialName("holding")
    HOLDING("holding"),

    @SerialName("reduced")
    REDUCED("reduced"),

    @SerialName("paused")
    PAUSED("paused"),
}

/** `equipment_kind`: Oprema korisnika. */
@Serializable
enum class EquipmentKind(
    override val code: String,
) : Coded {
    @SerialName("pullup_bar")
    PULLUP_BAR("pullup_bar"),

    @SerialName("dip_bars")
    DIP_BARS("dip_bars"),

    @SerialName("low_bar")
    LOW_BAR("low_bar"),

    @SerialName("dumbbell")
    DUMBBELL("dumbbell"),

    @SerialName("band")
    BAND("band"),

    @SerialName("support")
    SUPPORT("support"),
}

/** `restriction_kind`: Vrsta korisnickog ili bezbednosnog ogranicenja. */
@Serializable
enum class RestrictionKind(
    override val code: String,
) : Coded {
    @SerialName("forbid_exercise")
    FORBID_EXERCISE("forbid_exercise"),

    @SerialName("forbid_family")
    FORBID_FAMILY("forbid_family"),

    @SerialName("forbid_pattern")
    FORBID_PATTERN("forbid_pattern"),

    @SerialName("forbid_hang")
    FORBID_HANG("forbid_hang"),

    @SerialName("limit_reps_per_set")
    LIMIT_REPS_PER_SET("limit_reps_per_set"),

    @SerialName("limit_total_per_session")
    LIMIT_TOTAL_PER_SESSION("limit_total_per_session"),
}

/** `data_source`: Izvor zapisa (D78). */
@Serializable
enum class DataSource(
    override val code: String,
) : Coded {
    @SerialName("manual")
    MANUAL("manual"),

    @SerialName("health_connect")
    HEALTH_CONNECT("health_connect"),
}

/** `tolerated_source`: Izvor tolerisane doze. */
@Serializable
enum class ToleratedSource(
    override val code: String,
) : Coded {
    @SerialName("wizard")
    WIZARD("wizard"),

    @SerialName("user")
    USER("user"),

    @SerialName("session")
    SESSION("session"),
}

/** `thyroid_status`: Stanje stitne zlezde (profil). */
@Serializable
enum class ThyroidStatus(
    override val code: String,
) : Coded {
    @SerialName("stable")
    STABLE("stable"),

    @SerialName("unregulated")
    UNREGULATED("unregulated"),

    @SerialName("unknown")
    UNKNOWN("unknown"),
}

/** `wizard_step`: Korak wizarda po D103 (`tolerated` i `backup` dodati, `confirm` se ne koristi). */
@Serializable
enum class WizardStep(
    override val code: String,
) : Coded {
    @SerialName("goals")
    GOALS("goals"),

    @SerialName("priorities")
    PRIORITIES("priorities"),

    @SerialName("state")
    STATE("state"),

    @SerialName("tolerated")
    TOLERATED("tolerated"),

    @SerialName("equipment")
    EQUIPMENT("equipment"),

    @SerialName("muscles")
    MUSCLES("muscles"),

    @SerialName("schedule")
    SCHEDULE("schedule"),

    @SerialName("horizon")
    HORIZON("horizon"),

    @SerialName("proposal")
    PROPOSAL("proposal"),

    @SerialName("backup")
    BACKUP("backup"),
}

/** `rehab_kind`: Rehab ili prehab. */
@Serializable
enum class RehabKind(
    override val code: String,
) : Coded {
    @SerialName("rehab")
    REHAB("rehab"),

    @SerialName("prehab")
    PREHAB("prehab"),
}

/** `audit_entity`: Entitet u audit logu. */
@Serializable
enum class AuditEntity(
    override val code: String,
) : Coded {
    @SerialName("app")
    APP("app"),

    @SerialName("profile")
    PROFILE("profile"),

    @SerialName("macrocycle")
    MACROCYCLE("macrocycle"),

    @SerialName("macrocycle_revision")
    MACROCYCLE_REVISION("macrocycle_revision"),

    @SerialName("cycle")
    CYCLE("cycle"),

    @SerialName("plan_version")
    PLAN_VERSION("plan_version"),

    @SerialName("session")
    SESSION("session"),

    @SerialName("test_battery")
    TEST_BATTERY("test_battery"),

    @SerialName("training_max_revision")
    TRAINING_MAX_REVISION("training_max_revision"),

    @SerialName("injury_state")
    INJURY_STATE("injury_state"),

    @SerialName("phase_decision")
    PHASE_DECISION("phase_decision"),

    @SerialName("recovery_phase")
    RECOVERY_PHASE("recovery_phase"),

    @SerialName("specialization_target")
    SPECIALIZATION_TARGET("specialization_target"),

    @SerialName("accessory_progress")
    ACCESSORY_PROGRESS("accessory_progress"),

    @SerialName("safety_event")
    SAFETY_EVENT("safety_event"),
}

/** `command_status`: Ishod komande (idempotentnost, TECH 5.3). */
@Serializable
enum class CommandStatus(
    override val code: String,
) : Coded {
    @SerialName("applied")
    APPLIED("applied"),

    @SerialName("rejected_stale")
    REJECTED_STALE("rejected_stale"),

    @SerialName("rejected_guard")
    REJECTED_GUARD("rejected_guard"),
}

// Enum-i iz DB 2.1 bez para u TS types.ts (TS ih ima kao string tipove u elbow/pain-rule.ts).

/** `phase_kind`: Vrsta faze: lakat (L) ili propadanje (P). */
@Serializable
enum class PhaseKind(
    override val code: String,
) : Coded {
    @SerialName("L")
    L("L"),

    @SerialName("P")
    P("P"),
}

/** `phase_decision_kind`: Odluka o fazi (Sistem 13.4); v2 dodaje `pocetna` (aktivacija) i `rucno` (rucno poostrenje). */
@Serializable
enum class PhaseDecisionKind(
    override val code: String,
) : Coded {
    @SerialName("napred")
    NAPRED("napred"),

    @SerialName("ponovi")
    PONOVI("ponovi"),

    @SerialName("nazad")
    NAZAD("nazad"),

    @SerialName("pocetna")
    POCETNA("pocetna"),

    @SerialName("rucno")
    RUCNO("rucno"),
}

/** `pain_moment`: Trenutak unosa bola; v2 dodaje `pre_treninga` i `posle` (F16.1, F17). */
@Serializable
enum class PainMoment(
    override val code: String,
) : Coded {
    @SerialName("pre_treninga")
    PRE_TRENINGA("pre_treninga"),

    @SerialName("tokom")
    TOKOM("tokom"),

    @SerialName("posle")
    POSLE("posle"),

    @SerialName("sutradan")
    SUTRADAN("sutradan"),
}

/** `side`: Strana tela (v1 `arm`); `obe` u v2. */
@Serializable
enum class Side(
    override val code: String,
) : Coded {
    @SerialName("levi")
    LEVI("levi"),

    @SerialName("desni")
    DESNI("desni"),

    @SerialName("obe")
    OBE("obe"),
}

/** `pain_location`: Mesto bola (v1 `elbow_side`); `opste` za regije koje nisu lakat. */
@Serializable
enum class PainLocation(
    override val code: String,
) : Coded {
    @SerialName("spolja")
    SPOLJA("spolja"),

    @SerialName("unutra")
    UNUTRA("unutra"),

    @SerialName("opste")
    OPSTE("opste"),
}
