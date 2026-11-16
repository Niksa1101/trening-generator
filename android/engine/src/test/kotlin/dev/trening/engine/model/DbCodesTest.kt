package dev.trening.engine.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.TestFactory
import kotlin.reflect.KClass

/**
 * Enum-i iz DB 2 imaju tacno kodove iz DB.md, istim redom (D100). Liste su prepisane iz DB 2.2 / 2.1 tabela;
 * jedino odstupanje je `wizard_step` po D103 (`tolerated` i `backup` umesto `confirm`).
 */
class DbCodesTest {
    private class Case(
        val db: String,
        val type: KClass<*>,
        val entries: List<Coded>,
        val expected: String,
    )

    private inline fun <reified E> case(
        db: String,
        expected: String,
    ): Case where E : Enum<E>, E : Coded = Case(db, E::class, enumValues<E>().toList(), expected)

    private val cases =
        listOf(
            // DB 2.2
            case<MacrocycleStatus>("macrocycle_status", "draft, active, review, completed, archived"),
            case<CycleStatus>(
                "cycle_status",
                "proposed, testing, calibrating, training, deload, taper, retesting, bridge, paused, " +
                    "assessment_required, completed, aborted, discarded",
            ),
            case<SessionStatus>(
                "session_status",
                "planned, ready, adjusted, in_progress, completed, partial, skipped",
            ),
            case<DecisionStatus>("decision_status", "proposed, confirmed, rejected, expired, obsolete"),
            case<ChangeSource>("change_source", "engine, user, safety, system, restore"),
            case<PlanVersionKind>("plan_version_kind", "baseline, revision"),
            case<PlanLayer>("plan_layer", "plan, session"),
            case<AdjustmentScope>("adjustment_scope", "set, item, block, session, week, cycle, macrocycle"),
            case<AdjustmentAction>(
                "adjustment_action",
                "reduce_sets, reduce_reps, reduce_pct, extend_rest, remove_item, remove_block, substitute, " +
                    "stop_remaining, skip_session, replace_day, add_item, change_load, change_variant",
            ),
            case<TrainingDayRole>(
                "day_role",
                "performance, strength_control, volume_hypertrophy, volume_endurance, density_technique, rest, test",
            ),
            case<ItemRole>("item_role", "main, maintenance, accessory, optional, rehab, test"),
            case<ReadinessStatus>("readiness_status", "green, yellow, red, missing"),
            case<SkipReason>("skip_reason", "time, equipment, fatigue, pain, safety, other"),
            case<SessionEndReason>("session_end_reason", "normal, safety_stop, user_stop, time_limit"),
            case<TestBatteryKind>("test_battery_kind", "initial, retest, partial_retest, calibration"),
            case<TestBatteryStatus>("test_battery_status", "planned, in_progress, locked, cancelled"),
            case<TestResultStatus>("test_result_status", "observed, deferred, not_tested, aborted"),
            case<TestComparability>("test_comparability", "comparable, not_comparable, new_reference, unknown"),
            case<RetestReadiness>("retest_readiness", "standard, submaximal, partial, defer, bridge"),
            case<TmReason>(
                "tm_reason",
                "initial_test, derived, rir_adjusted, carried_over, retest, trend_down, trend_up, " +
                    "injury_conservative, protocol_change, manual",
            ),
            case<RecoveryPhaseType>(
                "recovery_phase_type",
                "planned_deload, reactive_deload, injury_deload, taper, bridge, pause",
            ),
            case<RecoveryStatus>(
                "recovery_status",
                "proposed, scheduled, active, completed, cancelled, merged, rejected",
            ),
            case<InjuryStatus>("injury_status", "active, paused, assessment_required, resolved"),
            case<InjuryActivationSource>(
                "injury_activation_source",
                "wizard, report_problem, safety_event, carried_over",
            ),
            case<PhaseTrigger>("phase_trigger", "activation, pain_rule, immediate_regression, user_request"),
            case<BodyRegion>("body_region", "elbow, shoulder, wrist, knee, lower_back, other"),
            case<RomStatus>("rom_status", "full, limited"),
            case<FunctionLoss>("function_loss", "none, mild, significant"),
            case<SafetySymptom>(
                "safety_symptom",
                "sharp_pain, tingling, numbness, new_swelling, sudden_weakness, progressive_pain, night_pain, " +
                    "chest_pain, fainting, severe_dyspnea, palpitations, acute_illness",
            ),
            case<SafetyAction>("safety_action", "stop_affected, stop_session, seek_assessment, urgent_care"),
            case<SpecPriority>("spec_priority", "maintain, develop, high"),
            case<MuscleGroup>(
                "muscle_group",
                "chest_upper, chest, delt_front, delt_side, delt_rear, triceps, biceps, forearm, lats, upper_back, " +
                    "core, quads, hamstrings, glutes, calves",
            ),
            case<AccessoryState>("accessory_state", "calibrating, progressing, holding, reduced, paused"),
            case<EquipmentKind>("equipment_kind", "pullup_bar, dip_bars, low_bar, dumbbell, band, support"),
            case<RestrictionKind>(
                "restriction_kind",
                "forbid_exercise, forbid_family, forbid_pattern, forbid_hang, limit_reps_per_set, " +
                    "limit_total_per_session",
            ),
            case<DataSource>("data_source", "manual, health_connect"),
            case<ToleratedSource>("tolerated_source", "wizard, user, session"),
            case<ThyroidStatus>("thyroid_status", "stable, unregulated, unknown"),
            // D103: DB ima `... horizon, proposal, confirm`.
            case<WizardStep>(
                "wizard_step",
                "goals, priorities, state, tolerated, equipment, muscles, schedule, horizon, proposal, backup",
            ),
            case<RehabKind>("rehab_kind", "rehab, prehab"),
            case<AuditEntity>(
                "audit_entity",
                "app, profile, macrocycle, macrocycle_revision, cycle, plan_version, session, test_battery, " +
                    "training_max_revision, injury_state, phase_decision, recovery_phase, specialization_target, " +
                    "accessory_progress, safety_event",
            ),
            case<CommandStatus>("command_status", "applied, rejected_stale, rejected_guard"),
            // DB 2.1 (prosireni v1)
            case<WeekKind>(
                "week_kind",
                "test, trening, lakat_deload, deload, retest, taper, reaktivni_deload, bridge, pauza, kalibracija",
            ),
            case<TestProtocol>("test_method", "max, max_60s, beep, submaks_rir, kalibracija"),
            case<PhaseKind>("phase_kind", "L, P"),
            case<PhaseDecisionKind>("phase_decision_kind", "napred, ponovi, nazad, pocetna, rucno"),
            case<PainMoment>("pain_moment", "pre_treninga, tokom, posle, sutradan"),
            case<Side>("side", "levi, desni, obe"),
            case<PainLocation>("pain_location", "spolja, unutra, opste"),
        )

    @TestFactory
    fun `enum ima tacno kodove iz DB-a`(): List<DynamicTest> =
        cases.map { c ->
            DynamicTest.dynamicTest(c.db) {
                val codes = c.entries.map { it.code }
                assertEquals(c.expected.split(", "), codes, c.db)
                // @SerialName je code, JSON citanje/pisanje je po kodu.
                @Suppress("UNCHECKED_CAST")
                val serializer = serializer(c.type.javaObjectType) as KSerializer<Any>
                val descriptor = serializer.descriptor
                assertEquals(codes, (0 until descriptor.elementsCount).map(descriptor::getElementName), c.db)
                for (e in c.entries) {
                    val json = EngineJson.encodeToString(serializer, e)
                    assertEquals("\"${e.code}\"", json)
                    assertEquals(e, EngineJson.decodeFromString(serializer, json))
                }
            }
        }

    @TestFactory
    fun `fromCode nalazi svaki kod i odbija nepoznat`(): List<DynamicTest> =
        listOf(
            DynamicTest.dynamicTest("CycleStatus") {
                assertEquals(CycleStatus.ASSESSMENT_REQUIRED, fromCode<CycleStatus>("assessment_required"))
                assertNull(fromCode<CycleStatus>("confirm"))
            },
            DynamicTest.dynamicTest("WizardStep bez confirm (D103)") {
                assertNull(fromCode<WizardStep>("confirm"))
                assertEquals(WizardStep.BACKUP, fromCode<WizardStep>("backup"))
            },
        )
}
