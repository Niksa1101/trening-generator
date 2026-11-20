package dev.trening.data.db.mapper

import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.Goal
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrides
import dev.trening.engine.schedule.validateSchedule
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.JsonObject
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId

/** Odgovori na pitanja o ciljevima, 0-4 po cilju (F13.2). */
data class GoalAnswers(
    val max: Int,
    val izdrzljivost: Int,
    val izgled: Int,
)

/** Prioriteti ciljeva u procentima; zbir je 100 (DB 3.1). */
data class GoalPriorities(
    val maxPct: Int,
    val izdrzljivostPct: Int,
    val izgledPct: Int,
)

/**
 * Profil iz `training_profile` u tipovima engine-a (raspored, korisnički pragovi). Bez `version` i vremena:
 * njih drži entitet (optimistic concurrency, DB 1.9).
 */
data class TrainingProfile(
    val schedule: Schedule,
    val sessionMinutesTarget: Int?,
    val defaultHorizonWeeks: Int,
    val goalAnswers: GoalAnswers,
    val priorities: GoalPriorities,
    val priorityTiebreakGoal: Goal?,
    val hashimoto: Boolean,
    val thyroidStatus: ThyroidStatus?,
    val medicalTrainingRestriction: Boolean,
    val rehabEnabled: Boolean,
    val rehabText: String,
    val prehabEnabled: Boolean,
    val prehabText: String,
    val ruleOverrides: RuleOverrides,
    val timezone: ZoneId,
)

/** `schedule_json` (v1 `Schedule`, DB 3.1): `{"pon":"upper",...}`, ključevi uvek `pon…ned`. */
object ScheduleJson {
    private val serializer = MapSerializer(ScheduleDay.serializer(), ScheduleSlot.serializer())

    fun encode(schedule: Schedule): String {
        val ordered =
            ScheduleDay.entries.associateWith {
                requireNotNull(schedule[it]) { "Raspored nema dan ${it.code}" }
            }
        return EngineStorageJson.encodeToString(serializer, ordered)
    }

    /** Čita raspored; svih sedam dana mora postojati (broj upper/noge dana proverava `validateSchedule`). */
    fun decode(json: String): Schedule {
        val schedule = EngineStorageJson.decodeFromString(serializer, json)
        val missing = ScheduleDay.entries.filter { it !in schedule }
        require(missing.isEmpty()) { "Raspored nema dane: ${missing.joinToString { it.code }}" }
        return schedule
    }
}

/** `rule_overrides_json` (`{ prag: broj }`) u korisničke pragove; granice daje [config] (DB 3.1). */
fun String.toRuleOverrides(config: RuleConfig = RuleConfigs.current): RuleOverrides {
    val element = EngineStorageJson.parseToJsonElement(this)
    require(element is JsonObject) { "rule_overrides_json mora biti JSON objekat" }
    return RuleOverrides.fromJson(element, config)
}

/** Kanonski (sortirani ključevi) `rule_overrides_json`. */
fun RuleOverrides.toJsonString(): String = toJson().toString()

/** Red profila u tipove engine-a; [config] su granice pragova (podrazumevano trenutna konfiguracija). */
fun TrainingProfileEntity.toProfile(config: RuleConfig = RuleConfigs.current): TrainingProfile =
    TrainingProfile(
        schedule = ScheduleJson.decode(scheduleJson),
        sessionMinutesTarget = sessionMinutesTarget,
        defaultHorizonWeeks = defaultHorizonWeeks,
        goalAnswers = GoalAnswers(goalAnswerMax, goalAnswerIzdrzljivost, goalAnswerIzgled),
        priorities = GoalPriorities(priorityMaxPct, priorityIzdrzljivostPct, priorityIzgledPct),
        priorityTiebreakGoal = priorityTiebreakGoal,
        hashimoto = hashimoto,
        thyroidStatus = thyroidStatus,
        medicalTrainingRestriction = medicalTrainingRestriction,
        rehabEnabled = rehabEnabled,
        rehabText = rehabText,
        prehabEnabled = prehabEnabled,
        prehabText = prehabText,
        ruleOverrides = ruleOverridesJson.toRuleOverrides(config),
        timezone = zoneOf(timezone),
    )

/**
 * Profil u red za upis. Raspored prolazi `validateSchedule` (2-4 upper, 1-2 noge; u lakat režimu bez
 * uzastopnih upper dana, [elbowMode]); baca `EngineException("invalid_schedule")`.
 */
fun TrainingProfile.toEntity(
    createdAt: Instant,
    updatedAt: Instant,
    version: Int = 1,
    elbowMode: Boolean = false,
): TrainingProfileEntity {
    validateSchedule(schedule, elbowMode)
    return TrainingProfileEntity(
        scheduleJson = ScheduleJson.encode(schedule),
        sessionMinutesTarget = sessionMinutesTarget,
        defaultHorizonWeeks = defaultHorizonWeeks,
        goalAnswerMax = goalAnswers.max,
        goalAnswerIzdrzljivost = goalAnswers.izdrzljivost,
        goalAnswerIzgled = goalAnswers.izgled,
        priorityMaxPct = priorities.maxPct,
        priorityIzdrzljivostPct = priorities.izdrzljivostPct,
        priorityIzgledPct = priorities.izgledPct,
        priorityTiebreakGoal = priorityTiebreakGoal,
        hashimoto = hashimoto,
        thyroidStatus = thyroidStatus,
        medicalTrainingRestriction = medicalTrainingRestriction,
        rehabEnabled = rehabEnabled,
        rehabText = rehabText,
        prehabEnabled = prehabEnabled,
        prehabText = prehabText,
        ruleOverridesJson = ruleOverrides.toJsonString(),
        timezone = timezone.id,
        createdAt = createdAt,
        updatedAt = updatedAt,
        version = version,
    )
}

private fun zoneOf(id: String): ZoneId =
    try {
        ZoneId.of(id)
    } catch (e: DateTimeException) {
        throw IllegalArgumentException("Nepoznata vremenska zona u profilu: $id", e)
    }
