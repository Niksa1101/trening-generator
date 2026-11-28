package dev.trening.engine.trainingmax

import dev.trening.engine.bases.AZ_MIN
import dev.trening.engine.bases.BandRequirement
import dev.trening.engine.bases.DERIVATIONS
import dev.trening.engine.bases.ELBOW_FALLBACK_FACTOR
import dev.trening.engine.bases.ELBOW_NOT_TESTED
import dev.trening.engine.bases.MINIMUMS
import dev.trening.engine.bases.RIR_CODES
import dev.trening.engine.formula.ceilSafe
import dev.trening.engine.injury.SafetyConstraints
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.Dose
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.templates.TEST_DEFS
import java.time.LocalDate
import kotlin.math.floor
import kotlin.math.roundToInt

// Test & TrainingMax Resolver (PRD F19, F2.4-F2.6, pipeline korak 2). Cista funkcija: datum je ulaz, bez sata i I/O.

/** Cilj RIR-a submaksimalnog testa vuce (PRD F2.6): najmanje 2 u rezervi. */
const val SUBMAX_TARGET_RIR: Int = 2

private const val MAX_REPS = 500
private const val MAX_LEVEL = 100
private const val MAX_RIR = 5
private const val BP = 10_000
private const val RETEST_CARRY_FACTOR = 0.8

/** Redosled testova (Sistem 2.2): Ns se ne koristi (F2.5), beep i burpi se dodaju po cilju. */
private val BASE_ORDER =
    listOf(
        TestCode.AZ,
        TestCode.P,
        TestCode.A,
        TestCode.Z,
        TestCode.Ps,
        TestCode.Zs,
        TestCode.B,
        TestCode.S,
        TestCode.N,
    )

/** Izgled se meri kalibracijom radnih serija, ne maksimumom (F19.1): samo osnovne baze. */
private val CALIBRATION_ORDER = listOf(TestCode.P, TestCode.A, TestCode.Z, TestCode.B, TestCode.S)
private val BEEPS = listOf(TestCode.BEEP_P, TestCode.BEEP_Z, TestCode.BEEP_S)

/** Testovi propadanja: odlazu se dok P faza ne dozvoli propadanje. */
private val DIPS_TESTS = setOf(TestCode.P, TestCode.Ps, TestCode.BEEP_P)

/** Bez ovih baza bezbedan plan ne moze da se pravi (Sistem 3). */
private val BLOCKING = setOf(TestCode.Z, TestCode.A, TestCode.S, TestCode.B, TestCode.P)

/** Mera u minutu (B, BUR), ne u jednoj seriji. */
private val SIXTY_SECONDS = setOf(TestCode.B, TestCode.BUR)

/** Lakat rezim: ako vuca ne moze da se testira, stari max x 0.8 (Sistem 13.3). */
private val ELBOW_FALLBACK_CODES = listOf(TestCode.Z, TestCode.N, TestCode.A)

fun SafetyConstraints.forbiddenTestCodes(): List<TestCode> =
    TEST_DEFS.filterValues { forbids(it.exercise) }.keys.toList()

fun resolveTests(
    input: TestResolutionInput,
    config: RuleConfig,
    on: LocalDate,
): TestResolution {
    validate(input)
    val factor = config.trainingMax.conservativeFactor
    if (factor.isNaN() || factor <= 0.0 || factor > 1.0) {
        throw EngineException("invalid_config", "Konzervativni faktor mora biti u (0, 1]: $factor")
    }
    val dipsDeferred = isDipsDeferred(input)
    val noDipsMax = dipsDeferred || isBanned(TestCode.P, input)
    val tests = mutableListOf<RequiredTest>()
    val proposals = mutableListOf<TrainingMaxProposal>()
    val mods = mutableListOf<Modification>()
    val ignored = mutableListOf<TestCode>()
    val values = mutableMapOf<TestCode, TrainingMaxProposal>()

    fun mod(
        test: TestCode,
        reason: ReasonCode,
        action: AdjustmentAction,
        key: String,
        after: Dose? = null,
    ) {
        mods +=
            Modification(
                seq = mods.size + 1,
                stage = PipelineStage.TRAINING_MAX,
                reason = reason,
                source = RuleRef(config.id, key),
                target = ItemRef(date = on),
                after = after,
                scope = Scope.CYCLE,
                requiresConfirmation = false,
                action = action,
                args = mapOf("test" to test.code),
            )
    }

    fun add(proposal: TrainingMaxProposal) {
        proposals += proposal
        values[proposal.baseCode] = proposal
    }

    for (code in candidates(input)) {
        val protocol = protocolFor(code, input)
        val record = input.current.firstOrNull { it.testCode == code }
        val banned = isBanned(code, input)
        if (banned || (dipsDeferred && code in DIPS_TESTS)) {
            val reason = if (banned) ReasonCode.INJURY_FORBIDDEN_FAMILY else ReasonCode.TM_DEFERRED
            val status = if (banned) TestResultStatus.NOT_TESTED else TestResultStatus.DEFERRED
            if (record?.status == TestResultStatus.OBSERVED) ignored += code
            tests += RequiredTest(code, protocol, status, reason)
            mod(
                code,
                reason,
                AdjustmentAction.REMOVE_ITEM,
                if (banned) "trainingMax.bannedTests" else "trainingMax.deferredTests",
            )
            continue
        }
        val previous = latestObserved(input.previous, code)
        val continuation = input.retestContinuation
        val reusable = previous?.takeIf { continuation == null && isReusable(it, code, protocol, input) }
        val recordedDeferral =
            record?.takeIf {
                it.status == TestResultStatus.DEFERRED ||
                    it.status == TestResultStatus.NOT_TESTED
            }
        when {
            record?.status == TestResultStatus.OBSERVED ->
                add(
                    initialProposal(record, previous, TmReason.INITIAL_TEST, input, factor).let {
                        if (continuation == null) it else it.copy(reason = TmReason.RETEST)
                    },
                )
            continuation != null -> carryTrainingMax(code, protocol, continuation)?.let(::add)
            reusable != null -> add(initialProposal(reusable, reusable, TmReason.CARRIED_OVER, input, factor))
            else -> elbowFallback(code, input, previous)?.let(::add)
        }
        when {
            record?.status == TestResultStatus.OBSERVED -> {
                tests += RequiredTest(code, protocol, TestResultStatus.OBSERVED)
            }
            recordedDeferral != null -> {
                tests +=
                    RequiredTest(
                        code,
                        protocol,
                        recordedDeferral.status,
                        ReasonCode.TM_DEFERRED,
                        reusedFrom = reusable?.date,
                    )
            }
            reusable != null -> {
                tests += RequiredTest(code, protocol, TestResultStatus.OBSERVED, reusedFrom = reusable.date)
            }
            else -> {
                val targetRir = if (protocol == TestProtocol.SUBMAKS_RIR) SUBMAX_TARGET_RIR else null
                tests +=
                    RequiredTest(
                        testCode = code,
                        protocol = protocol,
                        targetRir = targetRir,
                        derivedFrom = DERIVATIONS.firstOrNull { it.code == code }?.from,
                    )
                if (targetRir != null) {
                    mod(
                        code,
                        ReasonCode.RETEST_SUBMAX,
                        AdjustmentAction.CHANGE_VARIANT,
                        "trainingMax.submaxTarget",
                        Dose(rir = targetRir),
                    )
                }
            }
        }
    }
    // Rezultati testova koji se ne traze (npr. beep Z u lakat rezimu) ne koriste se.
    for (r in input.current) {
        if (r.status == TestResultStatus.OBSERVED && tests.none { it.testCode == r.testCode }) ignored += r.testCode
    }

    // Izvedene baze (Sistem 3, F2.5): samo kad baza nema svoju vrednost, iz konzervativnog TM-a izvorne baze.
    for (d in DERIVATIONS) {
        val from = values[d.from]
        if (d.code in values || from == null) continue
        add(
            TrainingMaxProposal(
                baseCode = d.code,
                trainingMax = ceilSafe(d.factor * from.trainingMax),
                reason = TmReason.DERIVED,
                reasonCode = ReasonCode.TM_DERIVED,
                comparability = TestComparability.NEW_REFERENCE,
                derivedFrom = d.from,
                factorBp = (d.factor * BP).roundToInt(),
                bandLabel = from.bandLabel,
            ),
        )
    }

    val az = values[TestCode.AZ]
    val resolvedTests =
        tests.map { test ->
            val code = test.testCode
            val blocking =
                when {
                    code == TestCode.P && noDipsMax -> false
                    code == TestCode.S && noDipsMax -> (values[code]?.trainingMax ?: 0) <= 0
                    else -> code in BLOCKING && code !in values
                }
            test.copy(blocking = blocking)
        }
    return TestResolution(
        tests = resolvedTests,
        trainingMaxes = proposals,
        modifications = mods,
        stamp = EngineStamps.create(TestResolutionInput.serializer(), input, config, on),
        missing = resolvedTests.filter { it.blocking }.map { it.testCode },
        bandRetest = bandRetests(input, resolvedTests),
        bezAZ = input.elbowMode || az == null || (az.observed ?: 0) < AZ_MIN,
        noDipsMax = noDipsMax,
        ignored = ignored.distinct(),
    )
}

private fun validate(input: TestResolutionInput) {
    for (r in input.previous + input.current) {
        val observed = r.status == TestResultStatus.OBSERVED
        val reps = r.observedReps
        val level = r.observedLevel
        val shapeOk =
            if (r.protocol ==
                TestProtocol.BEEP
            ) {
                reps == null && level != null
            } else {
                reps != null && level == null
            }
        if (observed && !shapeOk) {
            throw EngineException("invalid_input", "Rezultat ${r.testCode.code}: beep trazi nivo, ostalo ponavljanja")
        }
        if (!observed && (reps != null || level != null)) {
            throw EngineException("invalid_input", "Rezultat ${r.testCode.code} nije uradjen, a ima vrednost")
        }
        if (reps != null &&
            reps !in 0..MAX_REPS
        ) {
            throw EngineException("invalid_input", "Ponavljanja van 0-$MAX_REPS: $reps")
        }
        if (level != null &&
            level !in 0..MAX_LEVEL
        ) {
            throw EngineException("invalid_input", "Nivo van 0-$MAX_LEVEL: $level")
        }
        val rir = r.reportedRir
        if (rir != null && rir !in 0..MAX_RIR) throw EngineException("invalid_input", "RIR van 0-$MAX_RIR: $rir")
    }
    val dup =
        input.current
            .groupBy { it.testCode }
            .filterValues { it.size > 1 }
            .keys
            .firstOrNull()
    if (dup != null) throw EngineException("invalid_input", "Dupli test: ${dup.code}")
}

/** Propadanje je zabranjeno dok P faza ne stigne do P4 (lakat rezim bez faze = P0). */
private fun isDipsDeferred(input: TestResolutionInput): Boolean =
    (input.elbowMode || input.dipsPhase != null) && (input.dipsPhase ?: DipsPhase.P0) != DipsPhase.P4

private fun isBanned(
    code: TestCode,
    input: TestResolutionInput,
): Boolean = (input.elbowMode && code in ELBOW_NOT_TESTED) || code in input.forbiddenTests

/** Potrebni testovi za aktivni i sledeci planirani cilj (F19.1). Burpi samo kad sledi Izdrzljivost (F3.3). */
private fun candidates(input: TestResolutionInput): List<TestCode> {
    val goals = setOfNotNull(input.goal, input.nextGoal)
    val bases = if (goals == setOf(Goal.IZGLED)) CALIBRATION_ORDER else BASE_ORDER
    val beeps = if (Goal.IZDRZLJIVOST in goals) BEEPS else emptyList()
    val burpee = if ((input.nextGoal ?: input.goal) == Goal.IZDRZLJIVOST) listOf(TestCode.BUR) else emptyList()
    return bases + beeps + burpee
}

/** Protokol testa po rezimu (F2.6, F19.1): beep, submaksimalno u laktu, kalibracija za Izgled, 60 s, maksimum. */
private fun protocolFor(
    code: TestCode,
    input: TestResolutionInput,
): TestProtocol =
    when {
        code in BEEPS -> TestProtocol.BEEP
        input.elbowMode && code in RIR_CODES -> TestProtocol.SUBMAKS_RIR
        setOfNotNull(input.goal, input.nextGoal) == setOf(Goal.IZGLED) -> TestProtocol.KALIBRACIJA
        code in SIXTY_SECONDS -> TestProtocol.MAX_60S
        else -> TestProtocol.MAX
    }

private fun latestObserved(
    records: List<TestRecord>,
    code: TestCode,
): TestRecord? =
    records
        .filter { it.testCode == code && it.status == TestResultStatus.OBSERVED }
        .maxByOrNull { it.date }

private fun carryTrainingMax(
    code: TestCode,
    protocol: TestProtocol,
    continuation: RetestContinuation,
): TrainingMaxProposal? {
    val previous = continuation.previousMaxes[code] ?: return null
    val value = floor(previous.value * RETEST_CARRY_FACTOR).toInt()
    if (value <= 0) return null
    return TrainingMaxProposal(
        baseCode = code,
        trainingMax = value,
        reason = TmReason.CARRIED_OVER,
        reasonCode = ReasonCode.TM_CONSERVATIVE_FACTOR,
        comparability = TestComparability.UNKNOWN,
        isLevel = protocol == TestProtocol.BEEP,
        conservativeFactorBp = (RETEST_CARRY_FACTOR * BP).roundToInt(),
        protocol = protocol,
        bandLabel = previous.bandLabel,
    )
}

/** Prethodni rezultat se ne ponavlja ako je isti protokol i uslovi i nije ispod minimuma bez gume (F19.1, F19.3 PK). */
private fun isReusable(
    record: TestRecord,
    code: TestCode,
    protocol: TestProtocol,
    input: TestResolutionInput,
): Boolean {
    val intended = input.intendedConditions[code]
    val min = MINIMUMS[code]
    val reps = record.observedReps
    val belowMin = min != null && reps != null && reps < min && record.bandLabel.isNullOrEmpty()
    return record.protocol == protocol && (intended == null || intended == record.conditionsKey) && !belowMin
}

private fun comparability(
    record: TestRecord,
    previous: TestRecord?,
): TestComparability =
    when {
        previous == null -> TestComparability.NEW_REFERENCE
        previous === record -> TestComparability.COMPARABLE
        previous.protocol != record.protocol -> TestComparability.NEW_REFERENCE
        previous.conditionsKey == null || record.conditionsKey == null -> TestComparability.UNKNOWN
        previous.conditionsKey == record.conditionsKey -> TestComparability.COMPARABLE
        else -> TestComparability.NOT_COMPARABLE
    }

/**
 * Pocetni training max iz rezultata (F19.2). Beep ostaje nivo. Submaksimalno i kalibracija: TM = observed,
 * estimated = observed + RIR (nikad PR). U lakat rezimu TM = observed; bez povrede pouzdan maksimum postavlja TM,
 * uz opcioni konzervativni faktor (floor, nikad iznad observed).
 */
private fun initialProposal(
    record: TestRecord,
    previous: TestRecord?,
    reason: TmReason,
    input: TestResolutionInput,
    factor: Double,
): TrainingMaxProposal {
    val comparability = comparability(record, previous)
    val level = record.observedLevel
    if (level != null) {
        return TrainingMaxProposal(
            baseCode = record.testCode,
            observed = level,
            trainingMax = level,
            reason = reason,
            reasonCode = ReasonCode.TM_INITIAL,
            comparability = comparability,
            isLevel = true,
            protocol = record.protocol,
            bandLabel = record.bandLabel,
        )
    }
    val observed = record.observedReps ?: 0
    val submax = record.protocol == TestProtocol.SUBMAKS_RIR || record.protocol == TestProtocol.KALIBRACIJA
    val conservative = !input.elbowMode && !submax && factor < 1.0
    val tmReason =
        when {
            reason == TmReason.CARRIED_OVER -> reason
            input.elbowMode -> TmReason.INJURY_CONSERVATIVE
            submax -> TmReason.RIR_ADJUSTED
            else -> reason
        }
    return TrainingMaxProposal(
        baseCode = record.testCode,
        observed = observed,
        estimated = record.reportedRir?.let { observed + it },
        trainingMax = if (conservative) floor(observed * factor).toInt().coerceAtMost(observed) else observed,
        reason = tmReason,
        reasonCode = if (conservative) ReasonCode.TM_CONSERVATIVE_FACTOR else ReasonCode.TM_INITIAL,
        comparability = comparability,
        conservativeFactorBp = if (conservative) (factor * BP).roundToInt() else null,
        protocol = record.protocol,
        bandLabel = record.bandLabel,
    )
}

/** Lakat rezim: vuca bez submaksimalnog rezultata, a postoji stari maksimum: ceil(0.8 x stari) (Sistem 13.3). */
private fun elbowFallback(
    code: TestCode,
    input: TestResolutionInput,
    previous: TestRecord?,
): TrainingMaxProposal? {
    val old = previous?.observedReps
    if (!input.elbowMode || code !in ELBOW_FALLBACK_CODES || old == null) return null
    if (previous.protocol != TestProtocol.MAX) return null
    val intended = input.intendedConditions[code]
    if (intended != null && intended != previous.conditionsKey) return null
    return TrainingMaxProposal(
        baseCode = code,
        trainingMax = ceilSafe(ELBOW_FALLBACK_FACTOR * old),
        reason = TmReason.DERIVED,
        reasonCode = ReasonCode.TM_DERIVED,
        comparability = TestComparability.NEW_REFERENCE,
        derivedFrom = code,
        factorBp = (ELBOW_FALLBACK_FACTOR * BP).roundToInt(),
    )
}

/** Rezultati ispod minimuma bez gume traze ponovni test sa gumom (F2.4). */
private fun bandRetests(
    input: TestResolutionInput,
    tests: List<RequiredTest>,
): List<BandRequirement> =
    tests
        .filter { it.status == TestResultStatus.OBSERVED && it.reusedFrom == null }
        .mapNotNull { t ->
            val r = input.current.firstOrNull { it.testCode == t.testCode }
            val min = MINIMUMS[t.testCode]
            val reps = r?.observedReps
            if (r == null || min == null || reps == null || reps >= min || !r.bandLabel.isNullOrEmpty()) {
                null
            } else {
                BandRequirement(t.testCode, reps, min)
            }
        }
