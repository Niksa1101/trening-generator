package dev.trening.data.db.converter

/** Nepoznat kod enum-a u bazi ili u backupu: bacamo izuzetak, nikad ne pogađamo vrednost (DB 1.5). */
class UnknownEnumCodeException(
    val enumName: String,
    val code: String,
) : IllegalArgumentException("Nepoznat kod '$code' za enum $enumName")

/**
 * Pomoćnik za enum konvertere: enum se piše kao `code`, a nepoznat kod pri čitanju baca
 * [UnknownEnumCodeException]. Enum-i žive u `:engine` (D100) i ne znaju za ovu klasu, pa je `code` lambda.
 *
 * ```
 * private val stepCodec = enumCodec<WizardStep> { it.code }
 *
 * class ProfileConverters {
 *     @TypeConverter fun wizardStepToText(v: WizardStep?): String? = stepCodec.encodeNullable(v)
 *     @TypeConverter fun textToWizardStep(v: String?): WizardStep? = stepCodec.decodeNullable(v)
 * }
 * ```
 */
class EnumCodec<E : Enum<E>>(
    private val enumName: String,
    entries: Iterable<E>,
    private val codeOf: (E) -> String,
) {
    private val byCode: Map<String, E> =
        buildMap {
            for (entry in entries) {
                val code = codeOf(entry)
                require(put(code, entry) == null) { "Dupliran kod '$code' u enum-u $enumName" }
            }
        }

    fun encode(value: E): String = codeOf(value)

    fun decode(code: String): E = byCode[code] ?: throw UnknownEnumCodeException(enumName, code)

    fun encodeNullable(value: E?): String? = value?.let(codeOf)

    fun decodeNullable(code: String?): E? = code?.let(::decode)

    /** Svi kodovi u redosledu deklaracije; koriste ih `chk_*` triggeri (`ConstraintSql.notIn`). */
    val codes: List<String> get() = byCode.keys.toList()
}

inline fun <reified E : Enum<E>> enumCodec(noinline codeOf: (E) -> String): EnumCodec<E> =
    EnumCodec(E::class.java.simpleName, enumValues<E>().asIterable(), codeOf)
