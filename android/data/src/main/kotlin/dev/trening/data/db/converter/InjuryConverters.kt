package dev.trening.data.db.converter

import androidx.room.TypeConverter
import dev.trening.engine.model.AccessoryState
import dev.trening.engine.model.DecisionStatus
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.InjuryActivationSource
import dev.trening.engine.model.InjuryStatus
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.PainMoment
import dev.trening.engine.model.PhaseDecisionKind
import dev.trening.engine.model.PhaseKind
import dev.trening.engine.model.PhaseTrigger
import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.RecoveryStatus
import dev.trening.engine.model.RetestReadiness
import dev.trening.engine.model.RomStatus
import dev.trening.engine.model.SafetyAction
import dev.trening.engine.model.SafetySymptom
import dev.trening.engine.model.Side
import dev.trening.engine.model.SpecPriority

/**
 * Kodeci enum-a oblasti povrede (DB 3.7-3.9); `codes` koriste `chk_*` triggeri (InjuryConstraints). `BodyRegion`,
 * `ChangeSource` i `ReasonCode` dele oblasti pa su u `CommonCodecs`/`CommonConverters`; ovde samo upućuju na njih.
 * `DecisionStatus` i `RetestReadiness` koriste i tabele iz T031: konvertuju se samo u jednom holderu (v. D155).
 */
object InjuryCodecs {
    val bodyRegion = CommonCodecs.bodyRegion
    val injuryStatus = enumCodec<InjuryStatus> { it.code }
    val activationSource = enumCodec<InjuryActivationSource> { it.code }
    val elbowPhase = enumCodec<ElbowPhase> { it.code }
    val dipsPhase = enumCodec<DipsPhase> { it.code }
    val phaseKind = enumCodec<PhaseKind> { it.code }
    val phaseDecisionKind = enumCodec<PhaseDecisionKind> { it.code }
    val phaseTrigger = enumCodec<PhaseTrigger> { it.code }
    val decisionStatus = enumCodec<DecisionStatus> { it.code }
    val changeSource = CommonCodecs.changeSource
    val painMoment = enumCodec<PainMoment> { it.code }
    val side = enumCodec<Side> { it.code }
    val painLocation = enumCodec<PainLocation> { it.code }
    val romStatus = enumCodec<RomStatus> { it.code }
    val functionLoss = enumCodec<FunctionLoss> { it.code }
    val safetyAction = enumCodec<SafetyAction> { it.code }
    val safetySymptom = enumCodec<SafetySymptom> { it.code }
    val recoveryPhaseType = enumCodec<RecoveryPhaseType> { it.code }
    val recoveryStatus = enumCodec<RecoveryStatus> { it.code }
    val retestReadiness = enumCodec<RetestReadiness> { it.code }
    val specPriority = enumCodec<SpecPriority> { it.code }
    val muscleGroup = enumCodec<MuscleGroup> { it.code }
    val accessoryState = enumCodec<AccessoryState> { it.code }
    val reasonCode = CommonCodecs.reasonCode
}

// T033: konverteri za DB 3.7-3.9 (povreda, prelazne faze, specijalizacija); enum-i iz `:engine` (D100).
// Nepoznat kod pri čitanju baca UnknownEnumCodeException (EnumCodec).
class InjuryConverters {
    @TypeConverter
    fun injuryStatusToText(value: InjuryStatus?): String? = InjuryCodecs.injuryStatus.encodeNullable(value)

    @TypeConverter
    fun textToInjuryStatus(value: String?): InjuryStatus? = InjuryCodecs.injuryStatus.decodeNullable(value)

    @TypeConverter
    fun activationSourceToText(value: InjuryActivationSource?): String? =
        InjuryCodecs.activationSource.encodeNullable(value)

    @TypeConverter
    fun textToActivationSource(value: String?): InjuryActivationSource? =
        InjuryCodecs.activationSource.decodeNullable(value)

    @TypeConverter
    fun elbowPhaseToText(value: ElbowPhase?): String? = InjuryCodecs.elbowPhase.encodeNullable(value)

    @TypeConverter
    fun textToElbowPhase(value: String?): ElbowPhase? = InjuryCodecs.elbowPhase.decodeNullable(value)

    @TypeConverter
    fun dipsPhaseToText(value: DipsPhase?): String? = InjuryCodecs.dipsPhase.encodeNullable(value)

    @TypeConverter
    fun textToDipsPhase(value: String?): DipsPhase? = InjuryCodecs.dipsPhase.decodeNullable(value)

    @TypeConverter
    fun phaseKindToText(value: PhaseKind?): String? = InjuryCodecs.phaseKind.encodeNullable(value)

    @TypeConverter
    fun textToPhaseKind(value: String?): PhaseKind? = InjuryCodecs.phaseKind.decodeNullable(value)

    @TypeConverter
    fun phaseDecisionKindToText(value: PhaseDecisionKind?): String? =
        InjuryCodecs.phaseDecisionKind.encodeNullable(value)

    @TypeConverter
    fun textToPhaseDecisionKind(value: String?): PhaseDecisionKind? =
        InjuryCodecs.phaseDecisionKind.decodeNullable(value)

    @TypeConverter
    fun phaseTriggerToText(value: PhaseTrigger?): String? = InjuryCodecs.phaseTrigger.encodeNullable(value)

    @TypeConverter
    fun textToPhaseTrigger(value: String?): PhaseTrigger? = InjuryCodecs.phaseTrigger.decodeNullable(value)

    @TypeConverter
    fun decisionStatusToText(value: DecisionStatus?): String? = InjuryCodecs.decisionStatus.encodeNullable(value)

    @TypeConverter
    fun textToDecisionStatus(value: String?): DecisionStatus? = InjuryCodecs.decisionStatus.decodeNullable(value)

    @TypeConverter
    fun painMomentToText(value: PainMoment?): String? = InjuryCodecs.painMoment.encodeNullable(value)

    @TypeConverter
    fun textToPainMoment(value: String?): PainMoment? = InjuryCodecs.painMoment.decodeNullable(value)

    @TypeConverter
    fun sideToText(value: Side?): String? = InjuryCodecs.side.encodeNullable(value)

    @TypeConverter
    fun textToSide(value: String?): Side? = InjuryCodecs.side.decodeNullable(value)

    @TypeConverter
    fun painLocationToText(value: PainLocation?): String? = InjuryCodecs.painLocation.encodeNullable(value)

    @TypeConverter
    fun textToPainLocation(value: String?): PainLocation? = InjuryCodecs.painLocation.decodeNullable(value)

    @TypeConverter
    fun romStatusToText(value: RomStatus?): String? = InjuryCodecs.romStatus.encodeNullable(value)

    @TypeConverter
    fun textToRomStatus(value: String?): RomStatus? = InjuryCodecs.romStatus.decodeNullable(value)

    @TypeConverter
    fun functionLossToText(value: FunctionLoss?): String? = InjuryCodecs.functionLoss.encodeNullable(value)

    @TypeConverter
    fun textToFunctionLoss(value: String?): FunctionLoss? = InjuryCodecs.functionLoss.decodeNullable(value)

    @TypeConverter
    fun safetyActionToText(value: SafetyAction?): String? = InjuryCodecs.safetyAction.encodeNullable(value)

    @TypeConverter
    fun textToSafetyAction(value: String?): SafetyAction? = InjuryCodecs.safetyAction.decodeNullable(value)

    @TypeConverter
    fun recoveryPhaseTypeToText(value: RecoveryPhaseType?): String? =
        InjuryCodecs.recoveryPhaseType.encodeNullable(value)

    @TypeConverter
    fun textToRecoveryPhaseType(value: String?): RecoveryPhaseType? =
        InjuryCodecs.recoveryPhaseType.decodeNullable(value)

    @TypeConverter
    fun recoveryStatusToText(value: RecoveryStatus?): String? = InjuryCodecs.recoveryStatus.encodeNullable(value)

    @TypeConverter
    fun textToRecoveryStatus(value: String?): RecoveryStatus? = InjuryCodecs.recoveryStatus.decodeNullable(value)

    @TypeConverter
    fun retestReadinessToText(value: RetestReadiness?): String? = InjuryCodecs.retestReadiness.encodeNullable(value)

    @TypeConverter
    fun textToRetestReadiness(value: String?): RetestReadiness? = InjuryCodecs.retestReadiness.decodeNullable(value)

    @TypeConverter
    fun specPriorityToText(value: SpecPriority?): String? = InjuryCodecs.specPriority.encodeNullable(value)

    @TypeConverter
    fun textToSpecPriority(value: String?): SpecPriority? = InjuryCodecs.specPriority.decodeNullable(value)

    @TypeConverter
    fun muscleGroupToText(value: MuscleGroup?): String? = InjuryCodecs.muscleGroup.encodeNullable(value)

    @TypeConverter
    fun textToMuscleGroup(value: String?): MuscleGroup? = InjuryCodecs.muscleGroup.decodeNullable(value)

    @TypeConverter
    fun accessoryStateToText(value: AccessoryState?): String? = InjuryCodecs.accessoryState.encodeNullable(value)

    @TypeConverter
    fun textToAccessoryState(value: String?): AccessoryState? = InjuryCodecs.accessoryState.decodeNullable(value)
}
