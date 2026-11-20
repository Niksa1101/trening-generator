package dev.trening.engine.bases

import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestCode.A
import dev.trening.engine.model.TestCode.AZ
import dev.trening.engine.model.TestCode.B
import dev.trening.engine.model.TestCode.BEEP_P
import dev.trening.engine.model.TestCode.BEEP_S
import dev.trening.engine.model.TestCode.BEEP_Z
import dev.trening.engine.model.TestCode.BUR
import dev.trening.engine.model.TestCode.N
import dev.trening.engine.model.TestCode.Ns
import dev.trening.engine.model.TestCode.P
import dev.trening.engine.model.TestCode.Ps
import dev.trening.engine.model.TestCode.S
import dev.trening.engine.model.TestCode.Z
import dev.trening.engine.model.TestCode.Zs
import dev.trening.engine.model.TestInput
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/** Port `bases.test.ts` (TS 1.1.0). */
class BasesTest {
    private fun t(
        vararg values: Pair<TestCode, Int?>,
        bands: Map<TestCode, String> = emptyMap(),
    ): List<TestInput> = values.map { (code, v) -> TestInput(code, v, bands[code]) }

    private fun resolve(
        tests: List<TestInput>,
        template: TemplateId,
        elbow: Boolean = false,
        previous: Map<TestCode, Int>? = null,
    ) = resolveMaxes(tests, ResolveOptions(template, elbow, previous))

    // --- izvedeni maxevi (PRD F2.5) ---

    @Test
    fun `Beast bez N izvodi N, a testirani Zs i Ps ostaju`() {
        val r =
            resolve(
                t(AZ to 7, Z to 43, Zs to 46, A to 60, P to 60, Ps to 75, S to 83, B to 30, BUR to 22),
                TemplateId.BEAST,
            )
        val n = checkNotNull(r.values[N])
        assertEquals(35, n.value)
        assertEquals(MaxSource.IZVEDENO, n.source)
        assertNull(n.raw)
        assertEquals(Z, n.derivedFrom)
        assertEquals(0.8, n.factor)
        assertTrue(n.isDerived)
        val zs = checkNotNull(r.values[Zs])
        assertEquals(46, zs.value)
        assertEquals(MaxSource.TESTIRANO, zs.source)
        assertFalse(zs.isDerived)
        assertEquals(75, r.values[Ps]?.value)
        assertFalse(r.bezAZ)
        assertFalse(r.burFallback)
        assertFalse(r.noDipsMax)
        assertEquals(emptyList<TestCode>(), r.missing)
        assertEquals(emptyList<BandRequirement>(), r.bandRetest)
        assertEquals(emptyList<TestCode>(), r.ignored)
    }

    @Test
    fun `Zs je ceil 1,1 x Z, Ps je ceil 1,2 x P, Ns se ne izvodi`() {
        val r = resolve(t(Z to 45, A to 50, P to 60, S to 86, B to 20, N to 35), TemplateId.LETNJI)
        val zs = checkNotNull(r.values[Zs])
        assertEquals(50, zs.value)
        assertEquals(MaxSource.IZVEDENO, zs.source)
        assertEquals(Z, zs.derivedFrom)
        assertEquals(1.1, zs.factor)
        val ps = checkNotNull(r.values[Ps])
        assertEquals(72, ps.value)
        assertEquals(P, ps.derivedFrom)
        assertEquals(1.2, ps.factor)
        assertEquals(MaxSource.TESTIRANO, r.values[N]?.source)
        assertNull(r.values[Ns])
    }

    @Test
    fun `Zs float 1,1 x 50 je 55, ne 56`() {
        val r = resolve(t(Z to 50, A to 50, P to 50, S to 50, B to 20), TemplateId.LETNJI)
        assertEquals(55, r.values[Zs]?.value)
    }

    @Test
    fun `N je ceil 0,8 x Z`() {
        assertEquals(13, resolve(t(Z to 16), TemplateId.ZIMSKI).values[N]?.value)
        assertEquals(35, resolve(t(Z to 43), TemplateId.ZIMSKI).values[N]?.value)
    }

    @Test
    fun `testirana baza se ne prepisuje izvedenom`() {
        val r = resolve(t(Z to 20, N to 3, Zs to 4, P to 10, Ps to 5), TemplateId.LETNJI)
        assertEquals(listOf(3, 4, 5), listOf(r.values[N]?.value, r.values[Zs]?.value, r.values[Ps]?.value))
        assertTrue(listOf(N, Zs, Ps).none { r.values[it]?.isDerived == true })
    }

    // --- AZ i BUR ---

    @Test
    fun `AZ manje od 5 ili prazno daje plan bez AZ, 5 je granica`() {
        val rest = arrayOf(Z to 16, A to 38, P to 40, S to 58, B to 30)
        assertTrue(resolve(t(AZ to 3, *rest), TemplateId.ZIMSKI).bezAZ)
        assertTrue(resolve(t(AZ to 4, *rest), TemplateId.ZIMSKI).bezAZ)
        assertFalse(resolve(t(AZ to 5, *rest), TemplateId.ZIMSKI).bezAZ)
        assertTrue(resolve(t(AZ to null, *rest), TemplateId.ZIMSKI).bezAZ)
        assertTrue(resolve(t(*rest), TemplateId.ZIMSKI).bezAZ)
    }

    @Test
    fun `Beast bez BUR koristi fallback, drugi sabloni ne`() {
        val tests = t(AZ to null, Z to 43, A to 60, P to 60, S to 83, B to 30)
        val beast = resolve(tests, TemplateId.BEAST)
        assertTrue(beast.bezAZ)
        assertTrue(beast.burFallback)
        assertFalse(resolve(tests, TemplateId.LETNJI).burFallback)
        assertFalse(resolve(tests + TestInput(BUR, 22), TemplateId.BEAST).burFallback)
        assertEquals(5, BUR_FALLBACK_REPS)
    }

    @Test
    fun `nedostajuce obavezne baze`() {
        val r = resolve(t(Z to 10, S to 20), TemplateId.LETNJI)
        assertEquals(listOf(A, P, B), r.missing)
    }

    @Test
    fun `prenet iz retesta se ne menja ni u lakat rezimu`() {
        val r = resolve(listOf(TestInput(Z, 20, carried = true)), TemplateId.ZIMSKI, elbow = true)
        val z = checkNotNull(r.values[Z])
        assertEquals(20, z.value)
        assertEquals(MaxSource.PRENET, z.source)
        assertEquals(20, z.raw)
    }

    @Test
    fun `guma se pamti i nasledjuje na izvedene baze`() {
        val r = resolve(t(Z to 4, A to 12, P to 8, S to 20, B to 10, bands = mapOf(Z to "crvena")), TemplateId.ZIMSKI)
        assertEquals(listOf("crvena", "crvena", "crvena", null), listOf(Z, N, Zs, Ps).map { r.values[it]?.band })
        assertEquals(emptyList<BandRequirement>(), r.bandRetest)
    }

    @Test
    fun `prazna guma se tretira kao da nema gume`() {
        val r = resolve(t(Z to 4, A to 12, P to 8, S to 20, B to 10, bands = mapOf(Z to "")), TemplateId.ZIMSKI)
        assertNull(r.values[Z]?.band)
        assertEquals(listOf(BandRequirement(Z, 4, 5)), r.bandRetest)
    }

    @Test
    fun `greske su dupli test i neispravna vrednost`() {
        assertThrows(IllegalArgumentException::class.java) {
            resolve(t(Z to 1, Z to null), TemplateId.LETNJI)
        }
        assertThrows(IllegalArgumentException::class.java) { resolve(t(Z to 501), TemplateId.LETNJI) }
        assertThrows(IllegalArgumentException::class.java) { resolve(t(Z to -1), TemplateId.LETNJI) }
        assertEquals(500, resolve(t(Z to 500), TemplateId.LETNJI).values[Z]?.value)
        assertEquals(0, resolve(t(Z to 0), TemplateId.LETNJI).values[Z]?.value)
    }

    @Test
    fun `deriveMax i maxTable`() {
        val z = checkNotNull(maxTable(mapOf(Z to 21), mapOf(Z to "plava"))[Z])
        assertEquals(21, z.value)
        assertEquals(MaxSource.TESTIRANO, z.source)
        assertEquals(21, z.raw)
        assertEquals("plava", z.band)
        val zs = deriveMax(Zs, z, 1.1)
        assertEquals(24, zs.value)
        assertEquals("plava", zs.band)
        assertTrue(zs.isDerived)
    }

    // --- minimumi i guma (Sistem 2.4, PRD F2.4) ---

    @ParameterizedTest(name = "{0} = {1} -> guma: {2}")
    @CsvSource(
        "Z,4,true",
        "Z,5,false",
        "Zs,4,true",
        "Zs,5,false",
        "N,4,true",
        "N,5,false",
        "P,4,true",
        "P,5,false",
        "S,14,true",
        "S,15,false",
        "A,9,true",
        "A,10,false",
        "AZ,0,false",
        "B,1,false",
    )
    fun `minimumi`(
        code: String,
        value: Int,
        required: Boolean,
    ) {
        val c =
            checkNotNull(
                dev.trening.engine.model
                    .fromCode<TestCode>(code),
            )
        assertEquals(required, bandRetestRequired(listOf(TestInput(c, value))).isNotEmpty())
    }

    @Test
    fun `upisana guma ispunjava zahtev, netestirano se preskace`() {
        assertEquals(emptyList<BandRequirement>(), bandRetestRequired(listOf(TestInput(Z, 3, "crvena"))))
        assertEquals(emptyList<BandRequirement>(), bandRetestRequired(listOf(TestInput(Z, null))))
        assertEquals(listOf(BandRequirement(S, 10, 15)), bandRetestRequired(listOf(TestInput(S, 10))))
    }

    @Test
    fun `resolveMaxes vraca zahteve za gumu`() {
        val r = resolve(t(Z to 3, A to 8, P to 40, S to 58, B to 30), TemplateId.ZIMSKI)
        assertEquals(listOf(Z, A), r.bandRetest.map { it.code })
    }

    @Test
    fun `lakat poredi rezultat plus 2, a netestirani kodovi se ignorisu`() {
        assertEquals(emptyList<BandRequirement>(), bandRetestRequired(listOf(TestInput(Z, 3)), elbowMode = true))
        assertEquals(listOf(BandRequirement(Z, 4, 5)), bandRetestRequired(listOf(TestInput(Z, 2)), elbowMode = true))
        assertEquals(emptyList<BandRequirement>(), bandRetestRequired(listOf(TestInput(Zs, 2)), elbowMode = true))
        // S nije u RIR_CODES: poredi se sirov rezultat
        assertEquals(listOf(BandRequirement(S, 14, 15)), bandRetestRequired(listOf(TestInput(S, 14)), elbowMode = true))
        // preneti rezultat je vec efektivan: bez +2
        assertEquals(
            listOf(BandRequirement(Z, 2, 5)),
            bandRetestRequired(listOf(TestInput(Z, 2, carried = true)), elbowMode = true),
        )
    }

    // --- lakat varijanta test nedelje (PRD F2.6, Sistem 13.3) ---

    @Test
    fun `lakat Z N A dobijaju plus 2, AZ Zs Ns Ps i beep Z P se ignorisu`() {
        val r =
            resolve(
                t(
                    AZ to 6,
                    Z to 10,
                    Zs to 12,
                    N to 8,
                    Ns to 9,
                    A to 20,
                    Ps to 30,
                    S to 40,
                    B to 25,
                    BEEP_Z to 8,
                    BEEP_S to 12,
                    BEEP_P to 7,
                ),
                TemplateId.LETNJI,
                elbow = true,
            )
        val z = checkNotNull(r.values[Z])
        assertEquals(listOf(12, 10, MaxSource.RIR_KORIGOVANO), listOf(z.value, z.raw, z.source))
        assertEquals(listOf(10, 8), listOf(r.values[N]?.value, r.values[N]?.raw))
        assertEquals(22, r.values[A]?.value)
        assertEquals(MaxSource.TESTIRANO, r.values[S]?.source)
        assertEquals(12, r.values[BEEP_S]?.value)
        assertEquals(listOf(AZ, Zs, Ns, Ps, BEEP_Z, BEEP_P), r.ignored)
        // Zs se izvodi iz korigovanog Z
        assertEquals(14, r.values[Zs]?.value)
        assertEquals(MaxSource.IZVEDENO, r.values[Zs]?.source)
        assertNull(r.values[AZ])
        assertTrue(r.bezAZ)
    }

    @Test
    fun `RIR korigovano nije ni izmereno ni izvedeno, prenet je izmeren`() {
        val r = resolve(t(Z to 10, A to 20, P to 18, S to 40, B to 25), TemplateId.LETNJI, elbow = true)
        val p = checkNotNull(r.values[P])
        assertEquals(MaxSource.RIR_KORIGOVANO, p.source)
        assertFalse(p.isDerived)
        assertFalse(p.isMeasured)
        assertTrue(checkNotNull(r.values[S]).isMeasured)
        assertFalse(checkNotNull(r.values[S]).isDerived)
        val derived = checkNotNull(r.values[Ps])
        assertTrue(derived.isDerived)
        assertFalse(derived.isMeasured)
        val carried = EffectiveMax(code = Z, value = 12, source = MaxSource.PRENET, raw = 12)
        assertTrue(carried.isMeasured)
        assertFalse(carried.isDerived)
    }

    @Test
    fun `lakat bez P daje P0 sa zamenama od S`() {
        val r = resolve(t(Z to 10, A to 20, S to 40, B to 25), TemplateId.LETNJI, elbow = true)
        assertTrue(r.noDipsMax)
        assertEquals(emptyList<TestCode>(), r.missing)
        assertNull(r.values[Ps])
    }

    @Test
    fun `lakat P testiran u P4 je plus 2, Ps izveden`() {
        val r = resolve(t(Z to 10, A to 20, P to 18, S to 40, B to 25), TemplateId.LETNJI, elbow = true)
        val p = checkNotNull(r.values[P])
        assertEquals(20, p.value)
        assertEquals(MaxSource.RIR_KORIGOVANO, p.source)
        assertEquals(24, r.values[Ps]?.value)
        assertFalse(r.noDipsMax)
    }

    @Test
    fun `lakat vuca koja ne moze da se testira je ceil 0,8 x stari max`() {
        val r =
            resolve(
                t(Z to null, A to 20, S to 40, B to 25),
                TemplateId.ZIMSKI,
                elbow = true,
                previous = mapOf(Z to 21, N to 17, A to 99),
            )
        val z = checkNotNull(r.values[Z])
        assertEquals(17, z.value)
        assertEquals(MaxSource.IZVEDENO, z.source)
        assertEquals(Z, z.derivedFrom)
        assertEquals(0.8, z.factor)
        val n = checkNotNull(r.values[N])
        assertEquals(14, n.value)
        assertEquals(N, n.derivedFrom)
        // A je testiran, stari max se ne koristi
        assertEquals(22, r.values[A]?.value)
    }

    @Test
    fun `previous se ignorise van lakat rezima, a van opsega baca`() {
        val r = resolve(t(Z to null, A to 20), TemplateId.ZIMSKI, previous = mapOf(Z to 21))
        assertNull(r.values[Z])
        assertThrows(IllegalArgumentException::class.java) {
            resolve(t(A to 20), TemplateId.ZIMSKI, elbow = true, previous = mapOf(Z to 501))
        }
    }

    @Test
    fun `lista testova normalna, lakat i sa burpijem`() {
        assertEquals(listOf(AZ, P, A, Z, Ps, Zs, B, Ns, S, N, BEEP_P, BEEP_Z, BEEP_S), testedCodes())
        assertEquals(listOf(A, Z, B, S, N, BEEP_S), testedCodes(elbowMode = true))
        assertEquals(BUR, testedCodes(includeBurpi = true).last())
    }
}
