package dev.trening.engine.trainingmax

import dev.trening.engine.V2Samples.config
import dev.trening.engine.V2Samples.on
import dev.trening.engine.bases.BandRequirement
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.rules.RuleConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.time.LocalDate

class ResolveTestsTest {
    private val earlier: LocalDate = on.minusDays(70)

    @Test
    fun `nastavak razlikuje rezultat retesta od umanjene prenete baze`() {
        val result =
            resolveTests(
                input(
                    previous = listOf(rec(TestCode.Z, 35), rec(TestCode.P, 90)),
                    current = listOf(rec(TestCode.Z, 40), rec(TestCode.P, status = TestResultStatus.DEFERRED)),
                ).copy(
                    retestContinuation =
                        RetestContinuation(
                            mapOf(
                                TestCode.Z to ConfirmedTrainingMax(50),
                                TestCode.P to ConfirmedTrainingMax(31, "laka"),
                                TestCode.A to ConfirmedTrainingMax(1),
                            ),
                        ),
                ),
                config,
                on,
            )
        val bases = result.trainingMaxes.associateBy { it.baseCode }
        val observed = requireNotNull(bases[TestCode.Z])
        val carried = requireNotNull(bases[TestCode.P])
        assertEquals(TmReason.RETEST, observed.reason)
        assertEquals(40, observed.trainingMax)
        assertEquals(TmReason.CARRIED_OVER, carried.reason)
        assertEquals(24, carried.trainingMax)
        assertEquals("laka", carried.bandLabel)
        assertNull(carried.observed)
        assertTrue(TestCode.A in result.missing)
    }

    private fun rec(
        code: TestCode,
        reps: Int? = null,
        protocol: TestProtocol = TestProtocol.MAX,
        rir: Int? = null,
        level: Int? = null,
        status: TestResultStatus = TestResultStatus.OBSERVED,
        date: LocalDate = on,
        key: String? = null,
        band: String? = null,
    ) = TestRecord(code, protocol, status, date, reps, rir, level, key, band)

    private fun input(
        goal: Goal = Goal.MAX,
        next: Goal? = null,
        elbow: Boolean = false,
        dips: DipsPhase? = null,
        previous: List<TestRecord> = emptyList(),
        current: List<TestRecord> = emptyList(),
        forbidden: List<TestCode> = emptyList(),
        conditions: Map<TestCode, String> = emptyMap(),
    ) = TestResolutionInput(
        goal = goal,
        nextGoal = next,
        elbowMode = elbow,
        elbowPhase = if (elbow) ElbowPhase.L1 else null,
        dipsPhase = dips,
        previous = previous,
        current = current,
        forbiddenTests = forbidden,
        intendedConditions = conditions,
    )

    private fun TestResolution.test(code: TestCode) = tests.first { it.testCode == code }

    private fun TestResolution.tm(code: TestCode) = trainingMaxes.first { it.baseCode == code }

    @Test
    fun `AT07 10 zgibova sa RIR 2 daje observed 10, estimated 12, TM 10 bez PR`() {
        val out =
            resolveTests(
                input(elbow = true, current = listOf(rec(TestCode.Z, 10, TestProtocol.SUBMAKS_RIR, rir = 2))),
                config,
                on,
            )
        val z = out.tm(TestCode.Z)
        assertEquals(10, z.observed)
        assertEquals(12, z.estimated)
        assertEquals(10, z.trainingMax)
        assertFalse(z.pr)
        assertEquals(TmReason.INJURY_CONSERVATIVE, z.reason)
        assertEquals(ReasonCode.TM_INITIAL, z.reasonCode)
        assertEquals(TestResultStatus.OBSERVED, out.test(TestCode.Z).status)
    }

    @Test
    fun `AT08 zabrana propadanja odlaze P test i ne blokira ostale`() {
        val out = resolveTests(input(elbow = true, dips = DipsPhase.P1), config, on)
        val p = out.test(TestCode.P)
        assertEquals(TestResultStatus.DEFERRED, p.status)
        assertEquals(ReasonCode.TM_DEFERRED, p.reason)
        assertFalse(p.blocking)
        assertTrue(TestCode.P !in out.missing)
        assertEquals(listOf(TestCode.A, TestCode.Z, TestCode.B, TestCode.S), out.missing)
        assertTrue(out.noDipsMax)
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.Ps).status)
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.AZ).status)
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.Zs).status)
        assertTrue(out.modifications.any { it.reason == ReasonCode.TM_DEFERRED && it.args["test"] == "P" })
    }

    @Test
    fun `lakat bez faze propadanja tretira P kao P0, P4 dozvoljava test`() {
        assertEquals(TestResultStatus.DEFERRED, resolveTests(input(elbow = true), config, on).test(TestCode.P).status)
        val p4 = resolveTests(input(elbow = true, dips = DipsPhase.P4), config, on)
        assertNull(p4.test(TestCode.P).status)
        assertEquals(TestProtocol.SUBMAKS_RIR, p4.test(TestCode.P).protocol)
        assertTrue(TestCode.P in p4.missing)
        assertFalse(p4.noDipsMax)
    }

    @Test
    fun `propadanje zabranjeno bez lakat rezima odlaze P Ps i beep P`() {
        val out = resolveTests(input(goal = Goal.IZDRZLJIVOST, dips = DipsPhase.P2), config, on)
        for (code in listOf(TestCode.P, TestCode.Ps, TestCode.BEEP_P)) {
            assertEquals(TestResultStatus.DEFERRED, out.test(code).status, code.code)
        }
        assertNull(out.test(TestCode.BEEP_Z).status)
        assertNull(out.test(TestCode.Z).status)
    }

    @Test
    fun `lakat varijanta vuca submaksimalno sa ciljem 2 RIR a zabranjeni se ne testiraju`() {
        val out = resolveTests(input(elbow = true), config, on)
        for (code in listOf(TestCode.Z, TestCode.N, TestCode.A)) {
            val t = out.test(code)
            assertEquals(TestProtocol.SUBMAKS_RIR, t.protocol, code.code)
            assertEquals(SUBMAX_TARGET_RIR, t.targetRir)
        }
        assertEquals(TestProtocol.MAX, out.test(TestCode.S).protocol)
        assertEquals(TestProtocol.MAX_60S, out.test(TestCode.B).protocol)
        for (code in listOf(TestCode.AZ, TestCode.Zs, TestCode.Ps)) {
            assertEquals(ReasonCode.INJURY_FORBIDDEN_FAMILY, out.test(code).reason)
        }
        assertTrue(
            out.modifications.any {
                it.reason == ReasonCode.RETEST_SUBMAX &&
                    it.action == AdjustmentAction.CHANGE_VARIANT
            },
        )
        assertEquals(listOf(1, 2, 3, 4, 5, 6, 7), out.modifications.map { it.seq }.take(7))
        assertTrue(out.bezAZ)
    }

    @Test
    fun `beep Z i P su zabranjeni u laktu, beep S nije`() {
        val out = resolveTests(input(goal = Goal.IZDRZLJIVOST, elbow = true), config, on)
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.BEEP_Z).status)
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.BEEP_P).status)
        assertNull(out.test(TestCode.BEEP_S).status)
        assertEquals(TestProtocol.BEEP, out.test(TestCode.BEEP_S).protocol)
    }

    @Test
    fun `korisnicka zabrana testa i ignorisan uneti rezultat`() {
        val out =
            resolveTests(
                input(forbidden = listOf(TestCode.S), current = listOf(rec(TestCode.S, 20))),
                config,
                on,
            )
        assertEquals(TestResultStatus.NOT_TESTED, out.test(TestCode.S).status)
        assertEquals(listOf(TestCode.S), out.ignored)
        assertTrue(out.trainingMaxes.none { it.baseCode == TestCode.S })
        assertTrue(out.test(TestCode.S).blocking)
        assertTrue(TestCode.S in out.missing)
        assertFalse(out.canBuildPlan)
    }

    @Test
    fun `rezultat testa koji se ne trazi se ignorise`() {
        val out =
            resolveTests(
                input(current = listOf(rec(TestCode.BEEP_Z, level = 12, protocol = TestProtocol.BEEP))),
                config,
                on,
            )
        assertEquals(listOf(TestCode.BEEP_Z), out.ignored)
    }

    @Test
    fun `izvedene baze su oznacene i nikad izmerene`() {
        val out =
            resolveTests(
                input(current = listOf(rec(TestCode.Z, 20), rec(TestCode.P, 30))),
                config,
                on,
            )
        val n = out.tm(TestCode.N)
        assertEquals(16, n.trainingMax)
        assertEquals(TmReason.DERIVED, n.reason)
        assertEquals(ReasonCode.TM_DERIVED, n.reasonCode)
        assertEquals(TestCode.Z, n.derivedFrom)
        assertEquals(8000, n.factorBp)
        assertNull(n.observed)
        assertEquals(22, out.tm(TestCode.Zs).trainingMax)
        assertEquals(36, out.tm(TestCode.Ps).trainingMax)
        assertEquals(TestCode.Z, out.test(TestCode.N).derivedFrom)
        assertFalse(out.test(TestCode.N).blocking)
    }

    @Test
    fun `izmeren N se ne prepisuje izvedenim`() {
        val out = resolveTests(input(current = listOf(rec(TestCode.Z, 20), rec(TestCode.N, 18))), config, on)
        assertNull(out.tm(TestCode.N).derivedFrom)
        assertEquals(18, out.tm(TestCode.N).trainingMax)
    }

    @Test
    fun `beep nivo ostaje nivo bez RIR-a`() {
        val out =
            resolveTests(
                input(
                    goal = Goal.IZDRZLJIVOST,
                    current = listOf(rec(TestCode.BEEP_S, level = 14, protocol = TestProtocol.BEEP, rir = 3)),
                ),
                config,
                on,
            )
        val b = out.tm(TestCode.BEEP_S)
        assertTrue(b.isLevel)
        assertEquals(14, b.observed)
        assertNull(b.estimated)
        assertEquals(14, b.trainingMax)
    }

    @Test
    fun `reuse validnog prethodnog retesta, test se ne trazi ponovo`() {
        val out =
            resolveTests(
                input(
                    previous =
                        listOf(
                            rec(TestCode.Z, 20, date = earlier, key = "k1"),
                            rec(TestCode.S, 30, date = earlier),
                        ),
                    conditions = mapOf(TestCode.Z to "k1"),
                ),
                config,
                on,
            )
        val z = out.test(TestCode.Z)
        assertEquals(TestResultStatus.OBSERVED, z.status)
        assertEquals(earlier, z.reusedFrom)
        assertTrue(TestCode.Z !in out.missing)
        assertTrue(TestCode.S !in out.missing)
        assertEquals(TmReason.CARRIED_OVER, out.tm(TestCode.Z).reason)
        assertEquals(20, out.tm(TestCode.Z).trainingMax)
        assertTrue(out.test(TestCode.A).blocking)
    }

    @Test
    fun `nekompatibilan prethodni rezultat se ponovo trazi`() {
        val prev =
            listOf(
                rec(TestCode.Z, 20, date = earlier, key = "k1"),
                rec(TestCode.S, 10, date = earlier),
                rec(TestCode.B, 12, TestProtocol.MAX, date = earlier),
                rec(TestCode.A, 15, date = earlier, status = TestResultStatus.OBSERVED),
            )
        val out = resolveTests(input(previous = prev, conditions = mapOf(TestCode.Z to "k2")), config, on)
        assertNull(out.test(TestCode.Z).status)
        assertNull(out.test(TestCode.S).status)
        assertNull(out.test(TestCode.B).status)
        assertEquals(TestResultStatus.OBSERVED, out.test(TestCode.A).status)
    }

    @Test
    fun `prethodni max u laktu je drugi protokol, traze se submax test uz rezervu 0,8`() {
        val out = resolveTests(input(elbow = true, previous = listOf(rec(TestCode.Z, 20, date = earlier))), config, on)
        val z = out.test(TestCode.Z)
        assertNull(z.status)
        assertFalse(z.blocking)
        assertEquals(16, out.tm(TestCode.Z).trainingMax)
        assertEquals(TmReason.DERIVED, out.tm(TestCode.Z).reason)
        assertEquals(TestCode.Z, out.tm(TestCode.Z).derivedFrom)
        assertEquals(18, out.tm(TestCode.Zs).trainingMax)
    }

    @Test
    fun `najnoviji prethodni rezultat se koristi`() {
        val out =
            resolveTests(
                input(
                    previous =
                        listOf(
                            rec(TestCode.Z, 10, date = earlier.minusDays(70)),
                            rec(TestCode.Z, 22, date = earlier),
                        ),
                ),
                config,
                on,
            )
        assertEquals(22, out.tm(TestCode.Z).trainingMax)
        assertEquals(TestComparability.COMPARABLE, out.tm(TestCode.Z).comparability)
    }

    @Test
    fun `bez povrede pouzdan max postavlja TM, konzervativni faktor je opcion`() {
        val plain = resolveTests(input(current = listOf(rec(TestCode.Z, 20))), config, on)
        assertEquals(20, plain.tm(TestCode.Z).trainingMax)
        assertEquals(ReasonCode.TM_INITIAL, plain.tm(TestCode.Z).reasonCode)
        assertEquals(TmReason.INITIAL_TEST, plain.tm(TestCode.Z).reason)
        assertNull(plain.tm(TestCode.Z).conservativeFactorBp)

        val conservative = config.copy(trainingMax = config.trainingMax.copy(conservativeFactor = 0.9))
        val out = resolveTests(input(current = listOf(rec(TestCode.Z, 19, rir = 1))), conservative, on)
        val z = out.tm(TestCode.Z)
        assertEquals(17, z.trainingMax)
        assertEquals(20, z.estimated)
        assertEquals(9000, z.conservativeFactorBp)
        assertEquals(ReasonCode.TM_CONSERVATIVE_FACTOR, z.reasonCode)
        assertTrue(z.trainingMax <= requireNotNull(z.observed))
    }

    @Test
    fun `u laktu faktor se ne primenjuje, TM je observed`() {
        val conservative = config.copy(trainingMax = config.trainingMax.copy(conservativeFactor = 0.9))
        val out = resolveTests(input(elbow = true, current = listOf(rec(TestCode.S, 20))), conservative, on)
        assertEquals(20, out.tm(TestCode.S).trainingMax)
        assertNull(out.tm(TestCode.S).conservativeFactorBp)
    }

    @Test
    fun `Izgled kalibracija bez RIR i sa RIR, TM je observed`() {
        val out =
            resolveTests(
                input(
                    goal = Goal.IZGLED,
                    current = listOf(rec(TestCode.Z, 12, TestProtocol.KALIBRACIJA, rir = 3)),
                ),
                config,
                on,
            )
        assertEquals(listOf(TestCode.P, TestCode.A, TestCode.Z, TestCode.B, TestCode.S), out.tests.map { it.testCode })
        assertEquals(TestProtocol.KALIBRACIJA, out.test(TestCode.S).protocol)
        val z = out.tm(TestCode.Z)
        assertEquals(12, z.trainingMax)
        assertEquals(15, z.estimated)
        assertEquals(TmReason.RIR_ADJUSTED, z.reason)
    }

    @Test
    fun `burpi samo kad je sledeci planirani cilj Izdrzljivost`() {
        assertTrue(
            resolveTests(input(goal = Goal.MAX, next = Goal.IZDRZLJIVOST), config, on).tests.any {
                it.testCode ==
                    TestCode.BUR
            },
        )
        assertTrue(resolveTests(input(goal = Goal.IZDRZLJIVOST), config, on).tests.any { it.testCode == TestCode.BUR })
        assertTrue(
            resolveTests(input(goal = Goal.IZDRZLJIVOST, next = Goal.MAX), config, on).tests.none {
                it.testCode ==
                    TestCode.BUR
            },
        )
        assertTrue(resolveTests(input(goal = Goal.MAX), config, on).tests.none { it.testCode == TestCode.BUR })
        val bur = resolveTests(input(next = Goal.IZDRZLJIVOST), config, on).test(TestCode.BUR)
        assertEquals(TestProtocol.MAX_60S, bur.protocol)
        assertFalse(bur.blocking)
    }

    @Test
    fun `aktivni i sledeci cilj daju uniju testova, beep samo za Izdrzljivost`() {
        val max = resolveTests(input(goal = Goal.MAX), config, on)
        assertTrue(max.tests.none { it.protocol == TestProtocol.BEEP })
        assertTrue(max.tests.none { it.testCode == TestCode.Ns })
        val both = resolveTests(input(goal = Goal.MAX, next = Goal.IZDRZLJIVOST), config, on)
        assertEquals(3, both.tests.count { it.protocol == TestProtocol.BEEP })
        val izgledThenMax = resolveTests(input(goal = Goal.IZGLED, next = Goal.MAX), config, on)
        assertEquals(TestProtocol.MAX, izgledThenMax.test(TestCode.Z).protocol)
        assertTrue(izgledThenMax.tests.any { it.testCode == TestCode.AZ })
    }

    @Test
    fun `guma ispod minimuma trazi ponovni test sa gumom`() {
        val out =
            resolveTests(
                input(current = listOf(rec(TestCode.Z, 3), rec(TestCode.S, 12, band = "crvena"), rec(TestCode.A, 8))),
                config,
                on,
            )
        assertEquals(listOf(BandRequirement(TestCode.A, 8, 10), BandRequirement(TestCode.Z, 3, 5)), out.bandRetest)
        assertEquals("crvena", out.tm(TestCode.S).bandLabel)
    }

    @Test
    fun `prethodni rezultat ispod minimuma bez gume se ne koristi ponovo`() {
        val out = resolveTests(input(previous = listOf(rec(TestCode.Z, 3, date = earlier))), config, on)
        assertNull(out.test(TestCode.Z).status)
    }

    @Test
    fun `AZ ispod 5 ili bez AZ znaci bez apsolutnog zgiba`() {
        assertTrue(resolveTests(input(), config, on).bezAZ)
        assertTrue(resolveTests(input(current = listOf(rec(TestCode.AZ, 4))), config, on).bezAZ)
        assertFalse(resolveTests(input(current = listOf(rec(TestCode.AZ, 5))), config, on).bezAZ)
    }

    @Test
    fun `uporedivost, isti uslovi, drugi uslovi, nepoznati i novi protokol`() {
        fun cmp(
            prev: TestRecord,
            cur: TestRecord,
        ) = resolveTests(input(previous = listOf(prev), current = listOf(cur)), config, on).tm(TestCode.Z).comparability
        val p = rec(TestCode.Z, 10, date = earlier, key = "a")
        assertEquals(TestComparability.COMPARABLE, cmp(p, rec(TestCode.Z, 12, key = "a")))
        assertEquals(TestComparability.NOT_COMPARABLE, cmp(p, rec(TestCode.Z, 12, key = "b")))
        assertEquals(TestComparability.UNKNOWN, cmp(p, rec(TestCode.Z, 12)))
        assertEquals(TestComparability.NEW_REFERENCE, cmp(p, rec(TestCode.Z, 12, TestProtocol.SUBMAKS_RIR, key = "a")))
        assertEquals(
            TestComparability.NEW_REFERENCE,
            resolveTests(input(current = listOf(rec(TestCode.Z, 12))), config, on).tm(TestCode.Z).comparability,
        )
    }

    @Test
    fun `odlozen i prekinut zapis tekuce baterije`() {
        val out =
            resolveTests(
                input(
                    current =
                        listOf(
                            rec(TestCode.A, status = TestResultStatus.DEFERRED),
                            rec(TestCode.S, status = TestResultStatus.ABORTED),
                        ),
                ),
                config,
                on,
            )
        assertEquals(TestResultStatus.DEFERRED, out.test(TestCode.A).status)
        assertEquals(ReasonCode.TM_DEFERRED, out.test(TestCode.A).reason)
        assertNull(out.test(TestCode.S).status)
        assertEquals(listOf(TestCode.P, TestCode.A, TestCode.Z, TestCode.B, TestCode.S), out.missing)
    }

    @Test
    fun `odlozeni A blokira samo bez kompatibilnog rezultata ili dozvoljene rezerve`() {
        val a = rec(TestCode.A, status = TestResultStatus.DEFERRED)
        val others = listOf(rec(TestCode.P, 20), rec(TestCode.Z, 20), rec(TestCode.B, 20), rec(TestCode.S, 20))
        val previous = rec(TestCode.A, 20, date = earlier, key = "neutralni")
        val requirements = input(current = others + a, conditions = mapOf(TestCode.A to "neutralni"))
        val empty = resolveTests(requirements, config, on)
        assertEquals(TestResultStatus.DEFERRED, empty.test(TestCode.A).status)
        assertTrue(empty.test(TestCode.A).blocking)
        assertEquals(listOf(TestCode.A), empty.missing)
        assertFalse(empty.canBuildPlan)

        val carried = resolveTests(requirements.copy(previous = listOf(previous)), config, on)
        assertEquals(TestResultStatus.DEFERRED, carried.test(TestCode.A).status)
        assertEquals(earlier, carried.test(TestCode.A).reusedFrom)
        assertFalse(carried.test(TestCode.A).blocking)
        assertTrue(carried.canBuildPlan)

        val incompatible = requirements.copy(previous = listOf(previous.copy(conditionsKey = "drugi")))
        assertEquals(listOf(TestCode.A), resolveTests(incompatible, config, on).missing)
        assertEquals(listOf(TestCode.A), resolveTests(incompatible.copy(elbowMode = true), config, on).missing)

        val fallback = resolveTests(requirements.copy(elbowMode = true, previous = listOf(previous)), config, on)
        assertEquals(TestResultStatus.DEFERRED, fallback.test(TestCode.A).status)
        assertEquals(16, fallback.tm(TestCode.A).trainingMax)
        assertEquals(TmReason.DERIVED, fallback.tm(TestCode.A).reason)
        assertTrue(fallback.canBuildPlan)
    }

    @Test
    fun `zamena za odlozeni P trazi upotrebljivu bazu S`() {
        val others = listOf(rec(TestCode.A, 20), rec(TestCode.Z, 20), rec(TestCode.B, 20))
        val withPhase = input(elbow = true, dips = DipsPhase.P1, current = others)
        val zero = resolveTests(withPhase.copy(current = others + rec(TestCode.S, 0)), config, on)
        assertTrue(zero.noDipsMax)
        assertEquals(listOf(TestCode.S), zero.missing)
        assertFalse(zero.canBuildPlan)

        val complete = withPhase.copy(current = others + rec(TestCode.S, 20))
        val covered = resolveTests(complete, config, on)
        assertEquals(TestResultStatus.DEFERRED, covered.test(TestCode.P).status)
        assertTrue(covered.noDipsMax)
        assertTrue(covered.canBuildPlan)

        val forbidden =
            resolveTests(complete.copy(dipsPhase = DipsPhase.P4, forbiddenTests = listOf(TestCode.P)), config, on)
        assertEquals(TestResultStatus.NOT_TESTED, forbidden.test(TestCode.P).status)
        assertTrue(forbidden.noDipsMax)
        assertTrue(forbidden.canBuildPlan)
    }

    @Test
    fun `plan moze da se gradi kad nista ne blokira`() {
        val all = listOf(TestCode.Z, TestCode.A, TestCode.P, TestCode.S, TestCode.B).map { rec(it, 20) }
        val out = resolveTests(input(current = all), config, on)
        assertTrue(out.canBuildPlan)
        assertFalse(resolveTests(input(), config, on).canBuildPlan)
    }

    @Test
    fun `deterministicno, isti ulaz isti izlaz i pecat`() {
        val i = input(elbow = true, current = listOf(rec(TestCode.Z, 10, TestProtocol.SUBMAKS_RIR, rir = 2)))
        val a = resolveTests(i, config, on)
        assertEquals(a, resolveTests(i, config, on))
        assertEquals(on, a.stamp.evaluationDate)
        assertNotNull(a.stamp.inputsHash)
        assertTrue(a.stamp.inputsHash != resolveTests(i.copy(goal = Goal.IZGLED), config, on).stamp.inputsHash)
    }

    @Test
    fun `neispravni ulazi bacaju EngineException`() {
        fun bad(
            vararg records: TestRecord,
            cfg: RuleConfig = config,
        ) = assertThrows<EngineException> { resolveTests(input(current = records.toList()), cfg, on) }
        bad(rec(TestCode.Z, 501))
        bad(rec(TestCode.Z, 10, rir = 6))
        bad(rec(TestCode.BEEP_Z, level = 101, protocol = TestProtocol.BEEP))
        bad(rec(TestCode.Z, level = 5))
        bad(rec(TestCode.BEEP_Z, 5, TestProtocol.BEEP))
        bad(rec(TestCode.Z, 5, status = TestResultStatus.DEFERRED))
        bad(rec(TestCode.Z, 5), rec(TestCode.Z, 6))
        bad(cfg = config.copy(trainingMax = config.trainingMax.copy(conservativeFactor = 1.5)))
        bad(cfg = config.copy(trainingMax = config.trainingMax.copy(conservativeFactor = Double.NaN)))
    }
}
