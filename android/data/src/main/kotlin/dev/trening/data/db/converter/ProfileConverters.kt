package dev.trening.data.db.converter

import androidx.room.TypeConverter
import dev.trening.engine.model.AuditEntity
import dev.trening.engine.model.CommandStatus
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedSource
import dev.trening.engine.model.WizardStep

/** Kodeci enum-a oblasti T030 (DB 3.1 i 3.10); `ProfileConstraints` iz njih čita dozvoljene kodove. */
object ProfileCodecs {
    val thyroidStatus = enumCodec<ThyroidStatus> { it.code }
    val equipmentKind = enumCodec<EquipmentKind> { it.code }
    val restrictionKind = enumCodec<RestrictionKind> { it.code }
    val toleratedSource = enumCodec<ToleratedSource> { it.code }
    val wizardStep = enumCodec<WizardStep> { it.code }
    val auditEntity = enumCodec<AuditEntity> { it.code }
    val commandStatus = enumCodec<CommandStatus> { it.code }
}

/**
 * Konverteri enum-a oblasti T030 (D100). Enum-i koje dele oblasti (`Goal`, `ChangeSource`, `DataSource`,
 * `BodyRegion`, `ReasonCode`) su u `CommonConverters`; svaki tip se konvertuje u tačno jednom holderu.
 */
class ProfileConverters {
    @TypeConverter
    fun thyroidStatusToText(value: ThyroidStatus?): String? = ProfileCodecs.thyroidStatus.encodeNullable(value)

    @TypeConverter
    fun textToThyroidStatus(value: String?): ThyroidStatus? = ProfileCodecs.thyroidStatus.decodeNullable(value)

    @TypeConverter
    fun equipmentKindToText(value: EquipmentKind?): String? = ProfileCodecs.equipmentKind.encodeNullable(value)

    @TypeConverter
    fun textToEquipmentKind(value: String?): EquipmentKind? = ProfileCodecs.equipmentKind.decodeNullable(value)

    @TypeConverter
    fun restrictionKindToText(value: RestrictionKind?): String? = ProfileCodecs.restrictionKind.encodeNullable(value)

    @TypeConverter
    fun textToRestrictionKind(value: String?): RestrictionKind? = ProfileCodecs.restrictionKind.decodeNullable(value)

    @TypeConverter
    fun toleratedSourceToText(value: ToleratedSource?): String? = ProfileCodecs.toleratedSource.encodeNullable(value)

    @TypeConverter
    fun textToToleratedSource(value: String?): ToleratedSource? = ProfileCodecs.toleratedSource.decodeNullable(value)

    @TypeConverter
    fun wizardStepToText(value: WizardStep?): String? = ProfileCodecs.wizardStep.encodeNullable(value)

    @TypeConverter
    fun textToWizardStep(value: String?): WizardStep? = ProfileCodecs.wizardStep.decodeNullable(value)

    @TypeConverter
    fun auditEntityToText(value: AuditEntity?): String? = ProfileCodecs.auditEntity.encodeNullable(value)

    @TypeConverter
    fun textToAuditEntity(value: String?): AuditEntity? = ProfileCodecs.auditEntity.decodeNullable(value)

    @TypeConverter
    fun commandStatusToText(value: CommandStatus?): String? = ProfileCodecs.commandStatus.encodeNullable(value)

    @TypeConverter
    fun textToCommandStatus(value: String?): CommandStatus? = ProfileCodecs.commandStatus.decodeNullable(value)
}
