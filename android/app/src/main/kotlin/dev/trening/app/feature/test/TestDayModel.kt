package dev.trening.app.feature.test

import dev.trening.app.format.Labels
import dev.trening.app.format.ReasonText
import dev.trening.data.db.entity.TestBatteryEntity
import dev.trening.data.db.entity.TestObservationEntity
import dev.trening.data.db.mapper.toTestRecord
import dev.trening.data.repo.isRetest
import dev.trening.data.repo.retestProtocols
import dev.trening.engine.bases.MINIMUMS
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.TestBatteryKind
import dev.trening.engine.model.TestBatteryStatus
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.templates.TEST_DEFS
import dev.trening.engine.templates.TestWeekKind
import dev.trening.engine.templates.TestWeekOptions
import dev.trening.engine.templates.TestWeekTemplate
import dev.trening.engine.trainingmax.RequiredTest
import dev.trening.engine.trainingmax.SUBMAX_TARGET_RIR
import dev.trening.engine.trainingmax.TestRecord
import dev.trening.engine.trainingmax.TestResolution
import dev.trening.engine.trainingmax.TestResolutionInput
import dev.trening.engine.trainingmax.resolveTests
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

// Model ekrana TestDan (T063, PRD F2, F19): iz baterije, zapisa i `resolveTests` nastaje spisak testova dana sa
// stanjem, rezultatom, izvedenim vrednostima i upozorenjem o gumi. Cisto: bez baze, Android-a i sata.

/** Stanje jednog testa u bateriji. */
internal enum class TestCardState { TODO, DONE, DEFERRED, REUSED }

/** Upisan rezultat; [estimated] je procena (`reps + RIR`), nikad rekord (F19.2). */
internal data class TestResultView(
    val reps: Int?,
    val level: Int?,
    val rir: Int?,
    val estimated: Int?,
    val bandLabel: String?,
)

internal data class TestCard(
    val code: TestCode,
    val title: String,
    val instructions: String,
    val protocol: TestProtocol,
    val exercise: ExerciseCode,
    val paused: Boolean,
    val state: TestCardState,
    val result: TestResultView?,
    /** Minimum ispod kojeg se trazi guma (F2.4); `null` kad test nema minimum. */
    val minimum: Int?,
    /** Prijavljeni RIR je deo unosa (submaksimalni test, kalibracija). */
    val needsRir: Boolean,
    val targetRir: Int?,
    /** Rezultat je ispod minimuma bez oznake gume: traze se ponovni test sa gumom. */
    val bandRetest: Boolean,
    /** Razlog odlaganja ili izostavljanja (tekst), ili poruka o preuzetom rezultatu. */
    val note: String?,
) {
    val isBeep: Boolean get() = protocol == TestProtocol.BEEP
}

/** Izvedena baza (F2.5): prikazuje se kao izvedena, nikad kao izmerena. */
internal data class DerivedValue(
    val code: TestCode,
    val value: Int,
    val from: TestCode,
    /** Izvedeno iz prethodnog rezultata iste baze (lakat, Sistem 13.3), ne iz druge baze. */
    val fromPrevious: Boolean,
)

internal data class TestDayModel(
    val date: LocalDate,
    val batteryId: Long,
    val kind: TestBatteryKind,
    val status: TestBatteryStatus,
    val elbowMode: Boolean,
    /** Dan bez testova (odmor): prikazuje sve testove nedelje radi provere i ispravke. */
    val reviewDay: Boolean,
    /** 1-7 u normalnoj varijanti; `null` u lakat varijanti (dani prate raspored). */
    val dayNumber: Int?,
    val cards: List<TestCard>,
    /** Odlozeni testovi (F18.2), samo oznaceni. */
    val deferred: List<TestCard>,
    /** Testovi koji se ne rade zbog povrede (F2.6). */
    val notTested: List<TestCode>,
    val derived: List<DerivedValue>,
    val bodyMassG: Int?,
    val entered: Int,
    val required: Int,
    val batteryVersion: Int,
    val missingTests: List<TestCode>,
    val entriesClosed: Boolean = false,
    val testsToDefer: List<TestCode> = emptyList(),
) {
    /** Zakljucana (ili otkazana) baterija: rezultati se ne menjaju (DB 3.4). */
    val locked: Boolean get() = status != TestBatteryStatus.PLANNED && status != TestBatteryStatus.IN_PROGRESS

    val canLockInitialResults: Boolean
        get() = !locked && (kind == TestBatteryKind.INITIAL || kind == TestBatteryKind.CALIBRATION)

    val canLockResults: Boolean
        get() = canLockInitialResults || (!locked && kind.isRetest)
}

internal data class TestDayInput(
    val date: LocalDate,
    val battery: TestBatteryEntity,
    /** Kodovi iz `required_codes_json`; `null` = nepoznato, ne filtrira. */
    val requiredCodes: Set<TestCode>?,
    val goal: Goal,
    val nextGoal: Goal?,
    val elbowMode: Boolean,
    val elbowPhase: ElbowPhase?,
    val dipsPhase: DipsPhase?,
    val schedule: Schedule?,
    val observations: List<TestObservationEntity>,
    val previous: List<TestRecord>,
    val bodyMassG: Int?,
    val config: RuleConfig,
    val zone: ZoneId,
    val review: Boolean = false,
    val forbiddenTests: List<TestCode> = emptyList(),
    val evaluatedOn: LocalDate = date,
)

private const val WEEK_DAYS = 7

/** Pravi model dana; `EngineException` (npr. raspored bez upper dana u lakat varijanti) ide pozivaocu. */
internal fun buildTestDay(input: TestDayInput): TestDayModel {
    val battery = input.battery
    if (battery.kind.isRetest && battery.retestProtocols().isNotEmpty()) return buildConfirmedRetest(input)
    val current = input.observations.map { it.toTestRecord(recordDate(it, battery, input.zone)) }
    val resolution =
        resolveTests(
            TestResolutionInput(
                goal = input.goal,
                nextGoal = input.nextGoal,
                elbowMode = input.elbowMode,
                elbowPhase = input.elbowPhase,
                dipsPhase = input.dipsPhase,
                previous = input.previous,
                current = current,
                forbiddenTests = input.forbiddenTests,
            ),
            input.config,
            input.date,
        )
    val week =
        TestWeekTemplate.days(
            TestWeekOptions(
                kind = if (battery.kind.isRetest) TestWeekKind.RETEST else TestWeekKind.TEST,
                goal = input.goal,
                nextGoal = input.nextGoal,
                elbowMode = input.elbowMode,
                schedule = input.schedule,
            ),
        )
    val dayIndex = ChronoUnit.DAYS.between(battery.startDate, input.date).toInt()
    val spec =
        if (input.elbowMode) {
            week.firstOrNull { it.day == input.date.dayOfWeek.value }
        } else {
            week.getOrNull(dayIndex)
        }
    val weekCodes = week.flatMap { it.tests }.distinct()
    val dayCodes = spec?.tests.orEmpty()
    val reviewDay = input.review || dayCodes.isEmpty()
    val byCode = resolution.tests.associateBy { it.testCode }
    val observed = input.observations.associateBy { it.testCode }
    val bandRetest = resolution.bandRetest.map { it.code }.toSet()

    fun cardsOf(codes: List<TestCode>): List<TestCard> =
        codes.mapNotNull { code ->
            val required = byCode[code] ?: return@mapNotNull null
            if (input.requiredCodes != null && code !in input.requiredCodes && required.reusedFrom == null) {
                return@mapNotNull null
            }
            card(code, required, observed[code], code in bandRetest)
        }

    val cards = cardsOf(if (reviewDay) weekCodes else dayCodes)
    val all = cardsOf(weekCodes)
    val actionable = all.filter { it.state == TestCardState.TODO || it.state == TestCardState.DONE }
    return TestDayModel(
        date = input.date,
        batteryId = battery.id,
        kind = battery.kind,
        status = battery.status,
        elbowMode = input.elbowMode,
        reviewDay = reviewDay,
        dayNumber = if (input.elbowMode) null else spec?.day,
        cards = cards.filter { it.state != TestCardState.DEFERRED },
        deferred =
            resolution.tests
                .filter {
                    it.status == TestResultStatus.DEFERRED
                }.map { card(it.testCode, it, null, false) },
        notTested = resolution.tests.filter { it.status == TestResultStatus.NOT_TESTED }.map { it.testCode },
        derived = derivedValues(resolution, observed.keys),
        bodyMassG = input.bodyMassG,
        entered = actionable.count { it.state == TestCardState.DONE },
        required = actionable.size,
        batteryVersion = battery.version,
        missingTests = resolution.missing,
    )
}

private fun buildConfirmedRetest(input: TestDayInput): TestDayModel {
    val battery = input.battery
    val approved = battery.retestProtocols()
    val observed = input.observations.associateBy { it.testCode }
    val deferred = input.observations.filter { it.resultStatus == TestResultStatus.DEFERRED }
    val missed = approved.keys.filter { observed[it]?.resultStatus != TestResultStatus.OBSERVED }
    val nextGoal =
        if (TestCode.BUR in approved || deferred.any { it.testCode == TestCode.BUR }) Goal.IZDRZLJIVOST else null
    val week =
        TestWeekTemplate.days(
            TestWeekOptions(
                kind = TestWeekKind.RETEST,
                goal = input.goal,
                nextGoal = nextGoal,
                elbowMode = input.elbowMode,
                schedule = input.schedule,
            ),
        )
    val dayIndex =
        if (input.elbowMode) {
            input.date.dayOfWeek.value - 1
        } else {
            ChronoUnit.DAYS.between(battery.startDate, input.date).toInt()
        }
    val spec = week.getOrNull(dayIndex)
    val currentCodes = spec?.tests.orEmpty()
    val review = input.review || currentCodes.none { it in approved }
    val entriesClosed =
        input.review || input.evaluatedOn != input.date || input.date !in battery.startDate..battery.endDate
    val codes = if (review) currentCodes + observed.keys else currentCodes
    val cards =
        codes.distinct().mapNotNull { code ->
            val protocol = approved[code] ?: return@mapNotNull null
            val record = observed[code]?.takeIf { it.resultStatus == TestResultStatus.OBSERVED }
            val belowMin = record?.observedReps?.let { reps -> MINIMUMS[code]?.let { reps < it } } == true
            card(
                code,
                RequiredTest(code, protocol, record?.resultStatus),
                record,
                bandRetest = belowMin && record?.bandLabel == null,
            )
        }
    val canOmit = input.evaluatedOn >= battery.endDate
    return TestDayModel(
        date = input.date,
        batteryId = battery.id,
        kind = battery.kind,
        status = battery.status,
        elbowMode = input.elbowMode,
        reviewDay = review,
        dayNumber = if (input.elbowMode) null else spec?.day,
        cards = cards,
        deferred =
            deferred.map {
                card(
                    it.testCode,
                    RequiredTest(it.testCode, it.method, it.resultStatus, it.deferredReasonCode),
                    null,
                    false,
                )
            },
        notTested = emptyList(),
        derived = emptyList(),
        bodyMassG = input.bodyMassG,
        entered = approved.size - missed.size,
        required = approved.size,
        batteryVersion = battery.version,
        missingTests = if (canOmit) emptyList() else missed,
        entriesClosed = entriesClosed,
        testsToDefer = if (canOmit && battery.status != TestBatteryStatus.LOCKED) missed else emptyList(),
    )
}

private fun recordDate(
    observation: TestObservationEntity,
    battery: TestBatteryEntity,
    zone: ZoneId,
): LocalDate = observation.observedAt?.atZone(zone)?.toLocalDate() ?: battery.startDate

private fun card(
    code: TestCode,
    required: RequiredTest,
    observation: TestObservationEntity?,
    bandRetest: Boolean,
): TestCard {
    val def = TEST_DEFS[code]
    val protocol = required.protocol
    val needsRir = protocol == TestProtocol.SUBMAKS_RIR || protocol == TestProtocol.KALIBRACIJA
    val done = observation?.resultStatus == TestResultStatus.OBSERVED
    val state =
        when {
            done -> TestCardState.DONE
            required.status == TestResultStatus.DEFERRED || required.status == TestResultStatus.NOT_TESTED ->
                TestCardState.DEFERRED
            required.status == TestResultStatus.OBSERVED && required.reusedFrom != null -> TestCardState.REUSED
            else -> TestCardState.TODO
        }
    val targetRir = if (needsRir) required.targetRir ?: SUBMAX_TARGET_RIR else null
    val paused = def?.paused == true
    val exercise = def?.exercise ?: ExerciseCode.ZGIB
    return TestCard(
        code = code,
        title = Labels.test(code),
        instructions = TestTexts.instructions(code, protocol, targetRir),
        protocol = protocol,
        exercise = exercise,
        paused = paused,
        state = state,
        result =
            observation?.takeIf { done }?.let {
                TestResultView(it.observedReps, it.observedLevel, it.reportedRir, it.estimatedMax, it.bandLabel)
            },
        minimum = MINIMUMS[code].takeIf { protocol != TestProtocol.BEEP },
        needsRir = needsRir,
        targetRir = targetRir,
        bandRetest = bandRetest && done,
        note = required.reason?.let { reasonNote(it, code) },
    )
}

private fun reasonNote(
    reason: ReasonCode,
    code: TestCode,
): String = ReasonText.of(reason, mapOf("test" to code.code))

/** Izvedene baze bez sopstvenog zapisa (F2.5); lakat zamena iz starog maksa je takodje izvedena. */
private fun derivedValues(
    resolution: TestResolution,
    observedCodes: Set<TestCode>,
): List<DerivedValue> =
    resolution.trainingMaxes
        .filter { it.reason == TmReason.DERIVED && it.derivedFrom != null && it.baseCode !in observedCodes }
        .mapNotNull { proposal ->
            proposal.derivedFrom?.let {
                DerivedValue(proposal.baseCode, proposal.trainingMax, it, fromPrevious = it == proposal.baseCode)
            }
        }
