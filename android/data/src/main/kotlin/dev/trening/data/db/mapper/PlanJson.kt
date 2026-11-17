package dev.trening.data.db.mapper

import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.Dose
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonObject

// T032: JSON kolone plana (DB 1.5). Pisanje ide preko strogog `EngineJson`, čitanje preko blagog
// `EngineStorageJson` (D121): novije polje u modelu ili stariji sadržaj ne sme da sruši otvaranje sačuvanog plana.

/**
 * Doza u bazi (`plan_adjustment.before_json` / `after_json`, DB 3.6): kao [Dose], ali procenat je u basis points
 * (`pctBp`). `rir` je dodatak DB sažetku jer ga [Dose] nosi.
 */
@Serializable
data class DoseJson(
    val sets: Int? = null,
    val reps: Int? = null,
    val repsScheme: List<Int>? = null,
    val durationSec: Int? = null,
    val pctBp: Int? = null,
    val restSec: Int? = null,
    val rir: Int? = null,
    val loadG: Int? = null,
    val exercise: ExerciseCode? = null,
    val supportHeightCm: Int? = null,
)

fun Dose.toJson(): DoseJson =
    DoseJson(
        sets = sets,
        reps = reps,
        repsScheme = repsScheme,
        durationSec = durationSec,
        pctBp = pct?.let(Basis::toBp),
        restSec = restSec,
        rir = rir,
        loadG = loadG,
        exercise = exercise,
        supportHeightCm = supportHeightCm,
    )

fun DoseJson.toDose(): Dose =
    Dose(
        sets = sets,
        reps = reps,
        repsScheme = repsScheme,
        durationSec = durationSec,
        pct = pctBp?.let(Basis::toPct),
        restSec = restSec,
        rir = rir,
        loadG = loadG,
        exercise = exercise,
        supportHeightCm = supportHeightCm,
    )

/**
 * Jedan red `provenance_json` (DB 3.5: `[{reasonCode, source, before, after}]`) sa svim poljima [Modification]
 * da se izmena vrati bez gubitka (osim procenta, koji je u basis points).
 */
@Serializable
data class ProvenanceEntry(
    val seq: Int,
    val stage: PipelineStage,
    val reasonCode: ReasonCode,
    val source: RuleRef,
    val target: ItemRef,
    val before: DoseJson? = null,
    val after: DoseJson? = null,
    val scope: Scope,
    val requiresConfirmation: Boolean,
    val action: AdjustmentAction,
    val changeSource: ChangeSource = ChangeSource.ENGINE,
    val args: Map<String, String> = emptyMap(),
)

fun Modification.toProvenanceEntry(): ProvenanceEntry =
    ProvenanceEntry(
        seq = seq,
        stage = stage,
        reasonCode = reason,
        source = source,
        target = target,
        before = before?.toJson(),
        after = after?.toJson(),
        scope = scope,
        requiresConfirmation = requiresConfirmation,
        action = action,
        changeSource = changeSource,
        args = args,
    )

fun ProvenanceEntry.toModification(): Modification =
    Modification(
        seq = seq,
        stage = stage,
        reason = reasonCode,
        source = source,
        target = target,
        before = before?.toDose(),
        after = after?.toDose(),
        scope = scope,
        requiresConfirmation = requiresConfirmation,
        action = action,
        changeSource = changeSource,
        args = args,
    )

/** Kodek svih JSON kolona plana; jedno mesto za pisanje (strogo) i čitanje (blago, D121). */
object PlanJson {
    private val provenanceSerializer = ListSerializer(ProvenanceEntry.serializer())
    private val intsSerializer = ListSerializer(Int.serializer())
    private val omittedSerializer = ListSerializer(OmittedDay.serializer())
    private val reasonsSerializer = ListSerializer(ReasonCode.serializer())

    fun encodeProvenance(modifications: List<Modification>): String =
        EngineJson.encodeToString(provenanceSerializer, modifications.map(Modification::toProvenanceEntry))

    fun decodeProvenance(json: String): List<Modification> =
        EngineStorageJson.decodeFromString(provenanceSerializer, json).map(ProvenanceEntry::toModification)

    fun encodeDose(dose: Dose?): String? = dose?.let { EngineJson.encodeToString(DoseJson.serializer(), it.toJson()) }

    fun decodeDose(json: String?): Dose? =
        json?.let { EngineStorageJson.decodeFromString(DoseJson.serializer(), it).toDose() }

    fun encodeMeta(meta: BlockMeta): String = EngineJson.encodeToString(JsonObject.serializer(), meta)

    fun decodeMeta(json: String): BlockMeta = EngineStorageJson.decodeFromString(JsonObject.serializer(), json)

    fun encodeInts(values: List<Int>): String = EngineJson.encodeToString(intsSerializer, values)

    fun decodeInts(json: String): List<Int> = EngineStorageJson.decodeFromString(intsSerializer, json)

    fun encodeOmitted(days: List<OmittedDay>): String = EngineJson.encodeToString(omittedSerializer, days)

    fun decodeOmitted(json: String): List<OmittedDay> = EngineStorageJson.decodeFromString(omittedSerializer, json)

    fun encodeReasons(reasons: List<ReasonCode>): String = EngineJson.encodeToString(reasonsSerializer, reasons)

    fun decodeReasons(json: String): List<ReasonCode> = EngineStorageJson.decodeFromString(reasonsSerializer, json)
}
