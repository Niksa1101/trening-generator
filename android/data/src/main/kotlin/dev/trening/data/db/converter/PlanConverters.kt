package dev.trening.data.db.converter

import androidx.room.TypeConverter
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.AdjustmentScope
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ItemRole
import dev.trening.engine.model.PlanLayer
import dev.trening.engine.model.PlanVersionKind
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.RehabKind
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.SessionEndReason
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.SkipReason
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.WeekKind

// T032: konverteri za DB 3.5-3.6 (plan, sesija); enum-i iz `:engine` (D100). Enum-i koje dele oblasti
// (`ChangeSource`, `DataSource`, `ReasonCode`, `TestCode`) su u `CommonConverters`, a `DecisionStatus`, `ElbowPhase`
// i `DipsPhase` u `InjuryConverters` (T033); ovde su samo tipovi koje koriste tabele plana i sesije.

/** Kodeci enum-a oblasti T032; `PlanConstraints` iz njih čita dozvoljene kodove. */
object PlanCodecs {
    val planVersionKind = enumCodec<PlanVersionKind> { it.code }
    val planLayer = enumCodec<PlanLayer> { it.code }
    val adjustmentScope = enumCodec<AdjustmentScope> { it.code }
    val adjustmentAction = enumCodec<AdjustmentAction> { it.code }
    val weekKind = enumCodec<WeekKind> { it.code }
    val dayType = enumCodec<DayType> { it.code }
    val trainingDayRole = enumCodec<TrainingDayRole> { it.code }
    val blockKind = enumCodec<BlockKind> { it.code }
    val restKind = enumCodec<RestKind> { it.code }
    val itemRole = enumCodec<ItemRole> { it.code }
    val sessionStatus = enumCodec<SessionStatus> { it.code }
    val readinessStatus = enumCodec<ReadinessStatus> { it.code }
    val skipReason = enumCodec<SkipReason> { it.code }
    val sessionEndReason = enumCodec<SessionEndReason> { it.code }
    val rehabKind = enumCodec<RehabKind> { it.code }
}

class PlanConverters {
    @TypeConverter
    fun planVersionKindToText(value: PlanVersionKind?): String? = PlanCodecs.planVersionKind.encodeNullable(value)

    @TypeConverter
    fun textToPlanVersionKind(value: String?): PlanVersionKind? = PlanCodecs.planVersionKind.decodeNullable(value)

    @TypeConverter
    fun planLayerToText(value: PlanLayer?): String? = PlanCodecs.planLayer.encodeNullable(value)

    @TypeConverter
    fun textToPlanLayer(value: String?): PlanLayer? = PlanCodecs.planLayer.decodeNullable(value)

    @TypeConverter
    fun adjustmentScopeToText(value: AdjustmentScope?): String? = PlanCodecs.adjustmentScope.encodeNullable(value)

    @TypeConverter
    fun textToAdjustmentScope(value: String?): AdjustmentScope? = PlanCodecs.adjustmentScope.decodeNullable(value)

    @TypeConverter
    fun adjustmentActionToText(value: AdjustmentAction?): String? = PlanCodecs.adjustmentAction.encodeNullable(value)

    @TypeConverter
    fun textToAdjustmentAction(value: String?): AdjustmentAction? = PlanCodecs.adjustmentAction.decodeNullable(value)

    @TypeConverter
    fun weekKindToText(value: WeekKind?): String? = PlanCodecs.weekKind.encodeNullable(value)

    @TypeConverter
    fun textToWeekKind(value: String?): WeekKind? = PlanCodecs.weekKind.decodeNullable(value)

    @TypeConverter
    fun dayTypeToText(value: DayType?): String? = PlanCodecs.dayType.encodeNullable(value)

    @TypeConverter
    fun textToDayType(value: String?): DayType? = PlanCodecs.dayType.decodeNullable(value)

    @TypeConverter
    fun trainingDayRoleToText(value: TrainingDayRole?): String? = PlanCodecs.trainingDayRole.encodeNullable(value)

    @TypeConverter
    fun textToTrainingDayRole(value: String?): TrainingDayRole? = PlanCodecs.trainingDayRole.decodeNullable(value)

    @TypeConverter
    fun blockKindToText(value: BlockKind?): String? = PlanCodecs.blockKind.encodeNullable(value)

    @TypeConverter
    fun textToBlockKind(value: String?): BlockKind? = PlanCodecs.blockKind.decodeNullable(value)

    @TypeConverter
    fun restKindToText(value: RestKind?): String? = PlanCodecs.restKind.encodeNullable(value)

    @TypeConverter
    fun textToRestKind(value: String?): RestKind? = PlanCodecs.restKind.decodeNullable(value)

    @TypeConverter
    fun itemRoleToText(value: ItemRole?): String? = PlanCodecs.itemRole.encodeNullable(value)

    @TypeConverter
    fun textToItemRole(value: String?): ItemRole? = PlanCodecs.itemRole.decodeNullable(value)

    @TypeConverter
    fun sessionStatusToText(value: SessionStatus?): String? = PlanCodecs.sessionStatus.encodeNullable(value)

    @TypeConverter
    fun textToSessionStatus(value: String?): SessionStatus? = PlanCodecs.sessionStatus.decodeNullable(value)

    @TypeConverter
    fun readinessStatusToText(value: ReadinessStatus?): String? = PlanCodecs.readinessStatus.encodeNullable(value)

    @TypeConverter
    fun textToReadinessStatus(value: String?): ReadinessStatus? = PlanCodecs.readinessStatus.decodeNullable(value)

    @TypeConverter
    fun skipReasonToText(value: SkipReason?): String? = PlanCodecs.skipReason.encodeNullable(value)

    @TypeConverter
    fun textToSkipReason(value: String?): SkipReason? = PlanCodecs.skipReason.decodeNullable(value)

    @TypeConverter
    fun sessionEndReasonToText(value: SessionEndReason?): String? = PlanCodecs.sessionEndReason.encodeNullable(value)

    @TypeConverter
    fun textToSessionEndReason(value: String?): SessionEndReason? = PlanCodecs.sessionEndReason.decodeNullable(value)

    @TypeConverter
    fun rehabKindToText(value: RehabKind?): String? = PlanCodecs.rehabKind.encodeNullable(value)

    @TypeConverter
    fun textToRehabKind(value: String?): RehabKind? = PlanCodecs.rehabKind.decodeNullable(value)
}
