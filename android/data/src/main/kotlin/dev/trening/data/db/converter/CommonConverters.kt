package dev.trening.data.db.converter

import androidx.room.TypeConverter
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.ChangeSource
import dev.trening.engine.model.DataSource
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import java.time.Instant
import java.time.LocalDate

/**
 * Kodeci enum-a koje koristi više oblasti (DB 2): jedan kodek po tipu, da `chk_*` provere i konverteri ne mogu
 * da se raziđu. Tip koji koriste tabele iz više tiketa konvertuje se samo ovde, ne u holderu oblasti (Room
 * odbija dva konvertera za isti tip). Samo se dodaje na kraj.
 */
object CommonCodecs {
    val goal = enumCodec<Goal> { it.code }
    val changeSource = enumCodec<ChangeSource> { it.code }
    val dataSource = enumCodec<DataSource> { it.code }
    val bodyRegion = enumCodec<BodyRegion> { it.code }

    /** Otvoren katalog (DB 2.3): u bazi je TEXT, a app odbija kod koji nije u [ReasonCode]. */
    val reasonCode = enumCodec<ReasonCode> { it.code }

    /** `test_code`: baza TM-a, test posmatranja, izvedena baza (T031, T032). */
    val testCode = enumCodec<TestCode> { it.code }
}

/**
 * Zajednički konverteri (DB 1.3): trenutak je epoch ms UTC, lokalni dan je `YYYY-MM-DD`.
 * Dan se nikad ne preračunava između zona; `LocalDate.toString()` je uvek ISO format.
 * Enum-i koje dele oblasti (`CommonCodecs`) su na kraju.
 */
class CommonConverters {
    @TypeConverter
    fun instantToEpochMs(value: Instant?): Long? = value?.toEpochMilli()

    @TypeConverter
    fun epochMsToInstant(value: Long?): Instant? = value?.let(Instant::ofEpochMilli)

    @TypeConverter
    fun localDateToText(value: LocalDate?): String? = value?.toString()

    @TypeConverter
    fun textToLocalDate(value: String?): LocalDate? = value?.let(LocalDate::parse)

    @TypeConverter
    fun goalToText(value: Goal?): String? = CommonCodecs.goal.encodeNullable(value)

    @TypeConverter
    fun textToGoal(value: String?): Goal? = CommonCodecs.goal.decodeNullable(value)

    @TypeConverter
    fun changeSourceToText(value: ChangeSource?): String? = CommonCodecs.changeSource.encodeNullable(value)

    @TypeConverter
    fun textToChangeSource(value: String?): ChangeSource? = CommonCodecs.changeSource.decodeNullable(value)

    @TypeConverter
    fun dataSourceToText(value: DataSource?): String? = CommonCodecs.dataSource.encodeNullable(value)

    @TypeConverter
    fun textToDataSource(value: String?): DataSource? = CommonCodecs.dataSource.decodeNullable(value)

    @TypeConverter
    fun bodyRegionToText(value: BodyRegion?): String? = CommonCodecs.bodyRegion.encodeNullable(value)

    @TypeConverter
    fun textToBodyRegion(value: String?): BodyRegion? = CommonCodecs.bodyRegion.decodeNullable(value)

    @TypeConverter
    fun reasonCodeToText(value: ReasonCode?): String? = CommonCodecs.reasonCode.encodeNullable(value)

    @TypeConverter
    fun textToReasonCode(value: String?): ReasonCode? = CommonCodecs.reasonCode.decodeNullable(value)

    @TypeConverter
    fun testCodeToText(value: TestCode?): String? = CommonCodecs.testCode.encodeNullable(value)

    @TypeConverter
    fun textToTestCode(value: String?): TestCode? = CommonCodecs.testCode.decodeNullable(value)
}
