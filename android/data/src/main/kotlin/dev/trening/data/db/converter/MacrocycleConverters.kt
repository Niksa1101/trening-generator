package dev.trening.data.db.converter

import androidx.room.TypeConverter
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason

/** Kodeci enum-a oblasti T031 (DB 3.2-3.4); `MacrocycleConstraints` iz njih čita dozvoljene kodove. */
object MacrocycleCodecs {
    val macrocycleStatus = enumCodec<MacrocycleStatus> { it.code }
    val cycleStatus = enumCodec<CycleStatus> { it.code }
    val templateId = enumCodec<TemplateId> { it.code }
    val testProtocol = enumCodec<TestProtocol> { it.code }
    val testBatteryKind = enumCodec<TestBatteryKind> { it.code }
    val testBatteryStatus = enumCodec<TestBatteryStatus> { it.code }
    val testResultStatus = enumCodec<TestResultStatus> { it.code }
    val testComparability = enumCodec<TestComparability> { it.code }
    val tmReason = enumCodec<TmReason> { it.code }
}

/**
 * Konverteri enum-a oblasti T031 (D100). Enum-i koje dele oblasti su u `CommonConverters` (`Goal`, `ChangeSource`, `ReasonCode`, `TestCode`)
 * ili u `InjuryConverters` (`DecisionStatus`, `RetestReadiness`, T033); svaki tip se konvertuje u tačno jednom holderu.
 * Enum se piše kao `code`, nepoznat kod pri čitanju baca `UnknownEnumCodeException` (DB 1.5).
 */
class MacrocycleConverters {
    @TypeConverter
    fun macrocycleStatusToText(value: MacrocycleStatus?): String? =
        MacrocycleCodecs.macrocycleStatus.encodeNullable(value)

    @TypeConverter
    fun textToMacrocycleStatus(value: String?): MacrocycleStatus? =
        MacrocycleCodecs.macrocycleStatus.decodeNullable(value)

    @TypeConverter
    fun cycleStatusToText(value: CycleStatus?): String? = MacrocycleCodecs.cycleStatus.encodeNullable(value)

    @TypeConverter
    fun textToCycleStatus(value: String?): CycleStatus? = MacrocycleCodecs.cycleStatus.decodeNullable(value)

    @TypeConverter
    fun templateIdToText(value: TemplateId?): String? = MacrocycleCodecs.templateId.encodeNullable(value)

    @TypeConverter
    fun textToTemplateId(value: String?): TemplateId? = MacrocycleCodecs.templateId.decodeNullable(value)

    @TypeConverter
    fun testProtocolToText(value: TestProtocol?): String? = MacrocycleCodecs.testProtocol.encodeNullable(value)

    @TypeConverter
    fun textToTestProtocol(value: String?): TestProtocol? = MacrocycleCodecs.testProtocol.decodeNullable(value)

    @TypeConverter
    fun testBatteryKindToText(value: TestBatteryKind?): String? = MacrocycleCodecs.testBatteryKind.encodeNullable(value)

    @TypeConverter
    fun textToTestBatteryKind(value: String?): TestBatteryKind? = MacrocycleCodecs.testBatteryKind.decodeNullable(value)

    @TypeConverter
    fun testBatteryStatusToText(value: TestBatteryStatus?): String? =
        MacrocycleCodecs.testBatteryStatus.encodeNullable(value)

    @TypeConverter
    fun textToTestBatteryStatus(value: String?): TestBatteryStatus? =
        MacrocycleCodecs.testBatteryStatus.decodeNullable(value)

    @TypeConverter
    fun testResultStatusToText(value: TestResultStatus?): String? =
        MacrocycleCodecs.testResultStatus.encodeNullable(value)

    @TypeConverter
    fun textToTestResultStatus(value: String?): TestResultStatus? =
        MacrocycleCodecs.testResultStatus.decodeNullable(value)

    @TypeConverter
    fun testComparabilityToText(value: TestComparability?): String? =
        MacrocycleCodecs.testComparability.encodeNullable(value)

    @TypeConverter
    fun textToTestComparability(value: String?): TestComparability? =
        MacrocycleCodecs.testComparability.decodeNullable(value)

    @TypeConverter
    fun tmReasonToText(value: TmReason?): String? = MacrocycleCodecs.tmReason.encodeNullable(value)

    @TypeConverter
    fun textToTmReason(value: String?): TmReason? = MacrocycleCodecs.tmReason.decodeNullable(value)
}
