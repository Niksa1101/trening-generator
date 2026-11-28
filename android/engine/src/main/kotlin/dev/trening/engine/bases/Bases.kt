package dev.trening.engine.bases

import dev.trening.engine.formula.ceilSafe
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestInput
import kotlinx.serialization.Serializable

// Efektivni maxevi: testirani, izvedeni, RIR korigovani, preneti (Sistem 2.4, 3, 13.3; PRD F2.4-F2.6).
// Port `bases.ts` (legacy 1.1.0). v2 podela observed/estimated/training-max je posao T028, ne ovog fajla.

/** Opcije za [resolveMaxes]. */
data class ResolveOptions(
    val template: TemplateId,
    val elbowMode: Boolean = false,
    /** Stari efektivni maxevi: u lakat rezimu, ako vuca nije mogla da se testira, koristi se ceil(0.8 x stari) (Sistem 13.3). */
    val previous: Map<TestCode, Int>? = null,
    val allowMissingDipsMax: Boolean = false,
)

/** Baza ispod minimuma bez gume: trazi ponovni test sa gumom. */
@Serializable
data class BandRequirement(
    val code: TestCode,
    val value: Int,
    val min: Int,
)

/** Rezultat [resolveMaxes]. Izvedene baze se prepoznaju po [EffectiveMax.isDerived], nikad se ne predstavljaju kao izmerene. */
@Serializable
data class ResolvedMaxes(
    val values: MaxTable,
    /** Plan "bez apsolutnog zgiba" (AZ < 5, prazno, ili lakat rezim). */
    val bezAZ: Boolean,
    /** Beast bez BUR: burpi u EMOM-u je fiksno [BUR_FALLBACK_REPS]. */
    val burFallback: Boolean,
    /** Plan bez P koristi zamene od S (PRD F2.6). */
    val noDipsMax: Boolean,
    /** Uneti testovi koji se ne koriste (lakat varijanta test nedelje). */
    val ignored: List<TestCode>,
    /** Obavezne baze bez vrednosti. */
    val missing: List<TestCode>,
    /** Baze ispod minimuma bez gume: traze ponovni test sa gumom. */
    val bandRetest: List<BandRequirement>,
)

/** Pravilo izvedene baze (PRD F2.5): `code = ceil(factor x from)`. */
data class Derivation(
    val code: TestCode,
    val from: TestCode,
    val factor: Double,
)

/** PRD F2.5: izvedeni maxevi (Ns se ne koristi). Redosled je bitan: N i Zs iz Z, Ps iz P. */
val DERIVATIONS: List<Derivation> =
    listOf(
        Derivation(TestCode.N, TestCode.Z, 0.8),
        Derivation(TestCode.Zs, TestCode.Z, 1.1),
        Derivation(TestCode.Ps, TestCode.P, 1.2),
    )

/** PRD F2.5: Beast EMOM sa burpijem bez BUR testa. */
const val BUR_FALLBACK_REPS: Int = 5

/** AZ ispod ovoga = plan bez apsolutnog zgiba (PRD F2.5). */
const val AZ_MIN: Int = 5

/** Sistem 2.4 / PRD F2.4: ispod minimuma se trazi ponovni test sa gumom. */
val MINIMUMS: Map<TestCode, Int> =
    mapOf(
        TestCode.Z to 5,
        TestCode.Zs to 5,
        TestCode.N to 5,
        TestCode.P to 5,
        TestCode.S to 15,
        TestCode.A to 10,
    )

/** Sistem 13.3: test do tehnickog otkaza sa 2 u rezervi, upisuje se rezultat + 2. */
const val RIR_BONUS: Int = 2

/** Lakat rezim: baze koje se testiraju sa 2 u rezervi (PRD F2.6; P samo ako se testira u P4, Sistem 13.6). */
val RIR_CODES: List<TestCode> = listOf(TestCode.Z, TestCode.N, TestCode.A, TestCode.P)

/** Lakat rezim: ne testira se (PRD F2.6). */
val ELBOW_NOT_TESTED: List<TestCode> =
    listOf(TestCode.AZ, TestCode.Zs, TestCode.Ns, TestCode.Ps, TestCode.BEEP_Z, TestCode.BEEP_P)

/** Sistem 13.3: ako ni test sa rezervom ne ide, stari max x 0.8. */
const val ELBOW_FALLBACK_FACTOR: Double = 0.8

private val ELBOW_FALLBACK_CODES: List<TestCode> = listOf(TestCode.Z, TestCode.N, TestCode.A)

private val REQUIRED: List<TestCode> = listOf(TestCode.Z, TestCode.A, TestCode.P, TestCode.S, TestCode.B)

private const val MAX_RESULT = 500

/**
 * Baza je izracunata iz druge baze (Sistem 2.4, npr. N = ceil 0,8 x Z), nije unet test: PRD F2.5. UI je mora
 * oznaciti kao izvedenu. `RIR_KORIGOVANO` (unet test + korekcija lakat rezima) nije izvedena, a ni izmerena
 * ([isMeasured]); `PRENET` je ranije izmerena vrednost.
 */
val EffectiveMax.isDerived: Boolean
    get() = source == MaxSource.IZVEDENO

/** Baza je izmerena: unet test u ovoj bateriji (`TESTIRANO`) ili izmerena ranije i prenesena (`PRENET`). */
val EffectiveMax.isMeasured: Boolean
    get() = source == MaxSource.TESTIRANO || source == MaxSource.PRENET

/** Redosled testova (Sistem 2.2): normalna i lakat varijanta (PRD F2.6). */
fun testedCodes(
    elbowMode: Boolean = false,
    includeBurpi: Boolean = false,
): List<TestCode> {
    val normal =
        listOf(
            TestCode.AZ,
            TestCode.P,
            TestCode.A,
            TestCode.Z,
            TestCode.Ps,
            TestCode.Zs,
            TestCode.B,
            TestCode.Ns,
            TestCode.S,
            TestCode.N,
            TestCode.BEEP_P,
            TestCode.BEEP_Z,
            TestCode.BEEP_S,
        )
    val list = if (elbowMode) normal.filter { it != TestCode.P && it !in ELBOW_NOT_TESTED } else normal
    return if (includeBurpi) list + TestCode.BUR else list
}

private fun assertValue(
    code: TestCode,
    v: Int,
) {
    require(v in 0..MAX_RESULT) { "Rezultat ${code.code} mora biti ceo broj 0–$MAX_RESULT, dobijeno $v" }
}

/** JS truthiness stringa: prazna guma = nema gume. */
private fun TestInput.bandOrNull(): String? = band?.takeIf { it.isNotEmpty() }

/** Baze ispod minimuma (Sistem 2.4) za koje nije upisana guma. */
fun bandRetestRequired(
    tests: List<TestInput>,
    elbowMode: Boolean = false,
): List<BandRequirement> {
    val out = mutableListOf<BandRequirement>()
    for (t in tests) {
        val min = MINIMUMS[t.code]
        val raw = t.value
        if (min == null || raw == null || t.bandOrNull() != null) continue
        if (elbowMode && t.code in ELBOW_NOT_TESTED) continue
        val value = if (elbowMode && t.carried != true && t.code in RIR_CODES) raw + RIR_BONUS else raw
        if (value < min) out += BandRequirement(t.code, value, min)
    }
    return out
}

/** Izvedena baza: ceil(factor x from), guma se nasledjuje. */
fun deriveMax(
    code: TestCode,
    from: EffectiveMax,
    factor: Double,
): EffectiveMax =
    EffectiveMax(
        code = code,
        value = ceilSafe(factor * from.value),
        source = MaxSource.IZVEDENO,
        raw = null,
        band = from.band,
        derivedFrom = from.code,
        factor = factor,
    )

/** Efektivni maxevi za racunanje (PRD F2.4-F2.6). Dupli test ili vrednost van 0-500 baca `IllegalArgumentException`. */
fun resolveMaxes(
    tests: List<TestInput>,
    opts: ResolveOptions,
): ResolvedMaxes {
    val elbow = opts.elbowMode
    val values = linkedMapOf<TestCode, EffectiveMax>()
    val ignored = mutableListOf<TestCode>()
    val seen = mutableSetOf<TestCode>()

    for (t in tests) {
        require(seen.add(t.code)) { "Dupli test: ${t.code.code}" }
        val v = t.value ?: continue
        assertValue(t.code, v)
        if (elbow && t.code in ELBOW_NOT_TESTED) {
            ignored += t.code
            continue
        }
        val band = t.bandOrNull()
        values[t.code] =
            when {
                t.carried == true -> EffectiveMax(t.code, v, MaxSource.PRENET, raw = v, band = band)
                elbow && t.code in RIR_CODES ->
                    EffectiveMax(t.code, v + RIR_BONUS, MaxSource.RIR_KORIGOVANO, raw = v, band = band)
                else -> EffectiveMax(t.code, v, MaxSource.TESTIRANO, raw = v, band = band)
            }
    }

    // Lakat: vuca koja nije mogla da se testira -> ceil(0.8 x stari max) (Sistem 13.3).
    val previous = opts.previous
    if (elbow && previous != null) {
        for (code in ELBOW_FALLBACK_CODES) {
            val old = previous[code]
            if (old == null || code in values) continue
            assertValue(code, old)
            values[code] =
                EffectiveMax(
                    code = code,
                    value = ceilSafe(ELBOW_FALLBACK_FACTOR * old),
                    source = MaxSource.IZVEDENO,
                    raw = null,
                    band = null,
                    derivedFrom = code,
                    factor = ELBOW_FALLBACK_FACTOR,
                )
        }
    }

    // Izvedeni (PRD F2.5), redom: N i Zs iz Z, Ps iz P. Testirana baza se nikad ne prepisuje.
    for (d in DERIVATIONS) {
        val from = values[d.from]
        if (d.code in values || from == null) continue
        values[d.code] = deriveMax(d.code, from, d.factor)
    }

    val az = values[TestCode.AZ]
    val bezAZ = elbow || az == null || az.value < AZ_MIN
    val burFallback = opts.template == TemplateId.BEAST && TestCode.BUR !in values
    val noDipsMax =
        TestCode.P !in values && (elbow || (opts.allowMissingDipsMax && (values[TestCode.S]?.value ?: 0) > 0))
    val missing = REQUIRED.filter { it !in values && !(it == TestCode.P && noDipsMax) }
    val bandRetest = bandRetestRequired(tests, elbow)

    return ResolvedMaxes(values, bezAZ, burFallback, noDipsMax, ignored, missing, bandRetest)
}

/** Pomocna za testove i sabloni: tabela maxeva iz prostih brojeva (sve `testirano`). */
fun maxTable(
    input: Map<TestCode, Int>,
    bands: Map<TestCode, String> = emptyMap(),
): MaxTable =
    input.entries.associate { (code, value) ->
        code to EffectiveMax(code, value, MaxSource.TESTIRANO, raw = value, band = bands[code])
    }
