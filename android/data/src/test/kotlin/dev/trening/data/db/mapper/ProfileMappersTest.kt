package dev.trening.data.db.mapper

import dev.trening.data.db.entity.DEFAULT_SCHEDULE_JSON
import dev.trening.data.db.entity.ToleratedReferenceEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.entity.UserRestrictionEntity
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Goal
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.rules.RuleOverrideKey
import dev.trening.engine.rules.RuleOverrides
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ProfileMappersTest {
    private val now = Instant.parse("2026-11-17T08:00:00Z")
    private val day = LocalDate.of(2026, 11, 17)
    private val config = RuleConfigs.current

    @Test
    fun `podrazumevani raspored iz SQL-a je isti kao Kotlin raspored`() {
        val schedule = ScheduleJson.decode(DEFAULT_SCHEDULE_JSON)
        assertEquals(DEFAULT_SCHEDULE_JSON, ScheduleJson.encode(schedule))
        assertEquals(
            listOf("upper", "noge", "odmor", "upper", "noge", "upper", "odmor"),
            ScheduleDay.entries.map { schedule.getValue(it).code },
        )
    }

    @Test
    fun `raspored se uvek piše pon do ned bez obzira na redosled mape`() {
        val shuffled = ScheduleDay.entries.reversed().associateWith { ScheduleSlot.ODMOR }
        assertEquals(
            """{"pon":"odmor","uto":"odmor","sre":"odmor","cet":"odmor","pet":"odmor","sub":"odmor","ned":"odmor"}""",
            ScheduleJson.encode(shuffled),
        )
    }

    @Test
    fun `raspored bez dana ili sa nepoznatom vrednošću se odbija`() {
        assertThrows(IllegalArgumentException::class.java) { ScheduleJson.decode("""{"pon":"upper"}""") }
        assertThrows(IllegalArgumentException::class.java) {
            ScheduleJson.decode(DEFAULT_SCHEDULE_JSON.replace("odmor", "trcanje"))
        }
        assertThrows(IllegalArgumentException::class.java) {
            ScheduleJson.encode(
                mapOf(ScheduleDay.PON to ScheduleSlot.UPPER),
            )
        }
    }

    @Test
    fun `profil prolazi round-trip entitet, engine tipovi, entitet`() {
        val overrides =
            RuleOverrides.of(
                mapOf(
                    RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW.code to 7.0,
                    RuleOverrideKey.TRAINING_MAX_CONSERVATIVE_FACTOR.code to 0.9,
                ),
                config,
            )
        val entity =
            TrainingProfileEntity(
                scheduleJson =
                    """{"pon":"upper","uto":"noge","sre":"odmor","cet":"upper","pet":"odmor","sub":"upper","ned":"noge"}""",
                sessionMinutesTarget = 75,
                defaultHorizonWeeks = 52,
                goalAnswerMax = 4,
                goalAnswerIzdrzljivost = 2,
                goalAnswerIzgled = 0,
                priorityMaxPct = 50,
                priorityIzdrzljivostPct = 30,
                priorityIzgledPct = 20,
                priorityTiebreakGoal = Goal.IZGLED,
                hashimoto = true,
                thyroidStatus = ThyroidStatus.UNREGULATED,
                medicalTrainingRestriction = true,
                rehabEnabled = false,
                rehabText = "Rehab lakta",
                prehabEnabled = true,
                prehabText = "Prehab ramena i kuka",
                ruleOverridesJson = overrides.toJsonString(),
                timezone = "Europe/Vienna",
                createdAt = now,
                updatedAt = now.plusSeconds(60),
                version = 3,
            )
        val profile = entity.toProfile(config)
        assertEquals(overrides, profile.ruleOverrides)
        assertEquals(ZoneId.of("Europe/Vienna"), profile.timezone)
        assertEquals(ScheduleSlot.ODMOR, profile.schedule.getValue(ScheduleDay.PET))
        assertEquals(GoalPriorities(50, 30, 20), profile.priorities)
        assertEquals(GoalAnswers(4, 2, 0), profile.goalAnswers)
        assertEquals(Goal.IZGLED, profile.priorityTiebreakGoal)
        assertEquals(entity, profile.toEntity(entity.createdAt, entity.updatedAt, entity.version))
    }

    @Test
    fun `profil sa podrazumevanim vrednostima ima prazne pragove`() {
        val profile = TrainingProfileEntity(createdAt = now, updatedAt = now).toProfile(config)
        assertTrue(profile.ruleOverrides.isEmpty())
        assertEquals(ZoneId.of("Europe/Belgrade"), profile.timezone)
        assertNull(profile.thyroidStatus)
    }

    @Test
    fun `nevažeći raspored se ne upisuje`() {
        val profile = TrainingProfileEntity(createdAt = now, updatedAt = now).toProfile(config)
        val oneUpper =
            profile.schedule + (ScheduleDay.CET to ScheduleSlot.ODMOR) + (ScheduleDay.SUB to ScheduleSlot.ODMOR)
        val error =
            assertThrows(EngineException::class.java) { profile.copy(schedule = oneUpper).toEntity(now, now) }
        assertEquals("invalid_schedule", error.code)
        // Lakat režim: dva upper dana zaredom (sub, ned) se odbijaju, van njega prolaze.
        val backToBack = profile.schedule + (ScheduleDay.NED to ScheduleSlot.UPPER)
        profile.copy(schedule = backToBack).toEntity(now, now)
        assertThrows(
            EngineException::class.java,
        ) { profile.copy(schedule = backToBack).toEntity(now, now, elbowMode = true) }
    }

    @Test
    fun `nepoznata zona ili prag se odbijaju pri čitanju`() {
        assertThrows(IllegalArgumentException::class.java) {
            TrainingProfileEntity(timezone = "Mars/Olympus", createdAt = now, updatedAt = now).toProfile(config)
        }
        assertThrows(EngineException::class.java) { """{"nepoznat_prag":1}""".toRuleOverrides(config) }
        assertThrows(EngineException::class.java) {
            """{"${RuleOverrideKey.READINESS_SLEEP_HOURS_YELLOW_BELOW.code}":99}""".toRuleOverrides(config)
        }
        assertThrows(IllegalArgumentException::class.java) { "[]".toRuleOverrides(config) }
    }

    @Test
    fun `korisnički pragovi prolaze round-trip i ostaju sortirani`() {
        val raw =
            mapOf(
                RuleOverrideKey.TREND_PERFORMANCE_DROP.code to 0.12,
                RuleOverrideKey.READINESS_FATIGUE_YELLOW_AT_LEAST.code to 3.0,
            )
        val overrides = RuleOverrides.of(raw, config)
        val json = overrides.toJsonString()
        assertEquals(json, json.toRuleOverrides(config).toJsonString())
        assertEquals(overrides, json.toRuleOverrides(config))
        assertEquals(raw.keys.sorted(), overrides.toJson().keys.toList())
        assertEquals("{}", RuleOverrides.of(emptyMap(), config).toJsonString())
    }

    @Test
    fun `sva ograničenja prolaze round-trip kroz entitet`() {
        val restrictions =
            listOf(
                Restriction(RestrictionKind.FORBID_EXERCISE, exercise = ExerciseCode.ZGIB),
                Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.ZGIB),
                Restriction(RestrictionKind.FORBID_PATTERN, pattern = Pattern.POTISAK),
                Restriction(RestrictionKind.FORBID_HANG),
                Restriction(RestrictionKind.LIMIT_REPS_PER_SET, exercise = ExerciseCode.ZGIB, limit = 8),
                Restriction(RestrictionKind.LIMIT_TOTAL_PER_SESSION, exercise = ExerciseCode.ZGIB, limit = 40),
            )
        for (restriction in restrictions) {
            val entity =
                restriction.toEntity(
                    activeFrom = day,
                    createdAt = now,
                    region = BodyRegion.ELBOW,
                    note = "bol",
                )
            assertEquals(restriction, entity.toRestriction(), restriction.kind.code)
            assertEquals(day, entity.activeFrom)
            assertEquals(BodyRegion.ELBOW, entity.region)
        }
        val hang = Restriction(RestrictionKind.FORBID_HANG).toEntity(day, now)
        assertNull(hang.targetCode)
        assertNull(hang.limitValue)
        val limit = restrictions[4].toEntity(day, now)
        assertEquals("zgib", limit.targetCode)
        assertEquals(8, limit.limitValue)
    }

    @Test
    fun `ograničenje sa nepotpunim ili nepoznatim ciljem se odbija`() {
        assertThrows(
            IllegalArgumentException::class.java,
        ) { Restriction(RestrictionKind.FORBID_EXERCISE).toEntity(day, now) }
        assertThrows(IllegalArgumentException::class.java) {
            Restriction(RestrictionKind.LIMIT_REPS_PER_SET, exercise = ExerciseCode.ZGIB).toEntity(day, now)
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserRestrictionEntity(
                kind = RestrictionKind.FORBID_EXERCISE,
                targetCode = "nepoznata",
                activeFrom = day,
                createdAt = now,
            ).toRestriction()
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserRestrictionEntity(
                kind = RestrictionKind.FORBID_FAMILY,
                activeFrom = day,
                createdAt = now,
            ).toRestriction()
        }
        assertThrows(IllegalArgumentException::class.java) {
            UserRestrictionEntity(
                kind = RestrictionKind.LIMIT_TOTAL_PER_SESSION,
                targetCode = "zgib",
                activeFrom = day,
                createdAt = now,
            ).toRestriction()
        }
    }

    @Test
    fun `tolerisane reference prolaze round-trip`() {
        for (volume in listOf(
            ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 8),
            ToleratedVolume(ExerciseCode.ZGIB, totalPerSession = 40),
            ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 8, totalPerSession = 40),
        )) {
            val entity =
                volume.toEntity(
                    source = ToleratedSource.WIZARD,
                    observedOn = day,
                    createdAt = now,
                    variantCode = "guma",
                    contextNote = "crvena guma",
                )
            assertEquals(volume, entity.toToleratedVolume())
            assertEquals("guma", entity.variantCode)
            assertEquals(1, entity.currentMarker)
            assertNull(entity.supersededAt)
            assertEquals(day, entity.observedOn)
        }
        assertEquals(
            "std",
            ToleratedVolume(ExerciseCode.ZGIB, repsPerSet = 1).toEntity(ToleratedSource.USER, day, now).variantCode,
        )
        assertThrows(IllegalArgumentException::class.java) {
            ToleratedReferenceEntity(
                exerciseCode = "nepoznata",
                source = ToleratedSource.USER,
                observedOn = day,
                createdAt = now,
            ).toToleratedVolume()
        }
    }

    @Test
    fun `rule_config red je content-addressed i vraća istu konfiguraciju`() {
        val empty = ruleConfigEntity(RuleOverrides.of(emptyMap(), config), now)
        assertEquals(RuleConfigs.hash(config), empty.configHash)
        assertEquals(RuleConfigs.canonicalJson(config), empty.effectiveJson)
        assertEquals("{}", empty.overridesJson)
        assertEquals(config, empty.toEffectiveConfig())

        val overrides = RuleOverrides.of(mapOf(RuleOverrideKey.READINESS_ENERGY_YELLOW_AT_MOST.code to 3.0), config)
        val tuned = ruleConfigEntity(overrides, now.plusSeconds(1))
        assertNotEquals(empty.configHash, tuned.configHash)
        assertEquals(RuleConfigs.hash(tuned.toEffectiveConfig()), tuned.configHash)
        assertEquals(overrides, tuned.toOverrides())
        assertEquals(config.id, tuned.ruleConfigVersion)
        assertEquals(64, tuned.configHash.length)
        // Isti ulaz, isti hash (vreme upisa ne ulazi u njega).
        assertEquals(tuned.configHash, ruleConfigEntity(overrides, now.plusSeconds(999)).configHash)
    }
}
