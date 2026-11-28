package dev.trening.data.repo

import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.mapper.toRestriction
import dev.trening.engine.bases.ELBOW_NOT_TESTED
import dev.trening.engine.bases.RIR_CODES
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.templates.TEST_DEFS
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

val TestBatteryKind.isRetest: Boolean
    get() = this == TestBatteryKind.RETEST || this == TestBatteryKind.PARTIAL_RETEST

@Serializable
private data class RetestProtocol(
    val code: TestCode,
    val protocol: TestProtocol,
)

/** Potvrđeni protokoli moraju preživeti ponovno otvaranje TestDan bez ponovnog računanja odluke. */
internal fun encodeRetestProtocols(protocols: Map<TestCode, TestProtocol>): String =
    EngineStorageJson.encodeToString(protocols.map { (code, protocol) -> RetestProtocol(code, protocol) })

fun TestBatteryEntity.retestProtocols(): Map<TestCode, TestProtocol> =
    if (kind.isRetest) {
        runCatching {
            EngineStorageJson.decodeFromString<List<RetestProtocol>>(requiredCodesJson).associate {
                it.code to
                    it.protocol
            }
        }.getOrDefault(emptyMap())
    } else {
        emptyMap()
    }

/** Starija početna baterija bez čitljive liste kodova vraća null. */
fun TestBatteryEntity.requiredTestCodes(): Set<TestCode>? =
    if (kind.isRetest) retestProtocols().keys else decodeInitialTestCodes(requiredCodesJson)

private fun decodeInitialTestCodes(json: String): Set<TestCode>? {
    val array = runCatching { EngineStorageJson.parseToJsonElement(json) }.getOrNull() as? JsonArray ?: return null
    return array
        .mapNotNull { item ->
            val value =
                when (item) {
                    is JsonPrimitive -> item
                    is JsonObject -> (item["testCode"] ?: item["code"]) as? JsonPrimitive
                    else -> null
                }
            TestCode.entries.firstOrNull { it.code == value?.contentOrNull }
        }.toSet()
        .takeIf { it.isNotEmpty() }
}

/** Test otvoren ranije i dalje mora poštovati današnje zdravstvene i L/P zabrane. */
internal suspend fun blockedRetestProtocols(
    db: TreningDatabase,
    date: LocalDate,
    protocols: Map<TestCode, TestProtocol>,
): Set<TestCode> {
    if (protocols.isEmpty()) return emptySet()
    val profile = db.profileDao().trainingProfile()
    val injuries = db.todayDao().activeInjuries()
    if (profile?.medicalTrainingRestriction == true || profile?.thyroidStatus == ThyroidStatus.UNREGULATED ||
        db.injuryDao().unresolvedSafetyEventCount() != 0 ||
        injuries.any { it.status == InjuryStatus.ASSESSMENT_REQUIRED }
    ) {
        return protocols.keys
    }
    val elbow = injuries.firstOrNull { it.region == BodyRegion.ELBOW }
    val constraints =
        SafetyConstraints(
            elbowPhase = elbow?.currentLPhase,
            dipsPhase = elbow?.currentPPhase,
            restrictions = db.profileDao().activeUserRestrictions(date).map { it.toRestriction() },
        )
    return protocols
        .filter { (code, protocol) ->
            constraints.blocksOpenEndedTest(code) ||
                (elbow != null && (code in ELBOW_NOT_TESTED || (code in RIR_CODES && protocol == TestProtocol.MAX)))
        }.keys
}

internal fun SafetyConstraints.blocksOpenEndedTest(code: TestCode): Boolean {
    val def = getExercise(TEST_DEFS.getValue(code).exercise)
    return forbids(def.code) ||
        restrictions.any { limit ->
            limit.kind in DOSE_LIMITS &&
                (limit.exercise == null || limit.exercise == def.code) &&
                (limit.family == null || limit.family == def.family) &&
                (limit.pattern == null || limit.pattern == def.pattern)
        }
}

private val DOSE_LIMITS = setOf(RestrictionKind.LIMIT_REPS_PER_SET, RestrictionKind.LIMIT_TOTAL_PER_SESSION)
