package dev.trening.engine.periodization

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.templates.TemplateMetas
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Macrocycle Builder (PRD F13.2-F14.2, TECH 4.4, D151-engine): simulira trajanja i daje okvirne cikluse sa
 * datumima. Samo prvi ciklus nije `provisional`; nema buducih maxeva. Ciklusi staju u horizont (ili ciljni
 * datum) bez skracivanja oporavka; sto ne stane vraca se kao `HorizonWarning`.
 */
fun buildMacrocycle(
    input: MacrocycleInput,
    config: RuleConfig,
    on: LocalDate,
): MacrocyclePlan {
    val priorities = Priorities.validate(input.priorities)
    if (input.horizonWeeks < 1) {
        throw EngineException("invalid_horizon", "Horizont mora biti >= 1 nedelja: ${input.horizonWeeks}")
    }
    val transition = input.transitionWeeks ?: config.deload.transitionWeeksDefault
    if (transition !in MIN_TRANSITION_WEEKS..MAX_TRANSITION_WEEKS) {
        throw EngineException("invalid_transition_weeks", "Prelaz je 1-2 nedelje: $transition")
    }
    val elbowAfter = if (input.elbowMode) config.elbow.deloadAfterDevelopmentWeeks else 0
    val (available, limitedByTarget) = availableWeeks(input)

    val selection = chooseCycles(priorities, input.mostImportant, transition, elbowAfter, available, input.firstGoal)
    val cycles = placeCycles(selection.fitting, input.startDate)
    val weeks = timeline(selection.fitting, input.startDate, elbowAfter)
    val warning =
        if (!selection.firstFits || selection.fitting.size < selection.required.size) {
            val requiredWeeks = totalWeeks(selection.required)
            HorizonWarning(
                requiredWeeks = requiredWeeks,
                horizonWeeks = available,
                suggestion =
                    if (selection.firstFits) ReasonCode.MACROCYCLE_FEWER_CYCLES else ReasonCode.MACROCYCLE_EXTEND,
                extensionWeeks = requiredWeeks - available,
                fittingCycles = selection.fitting.size,
                limitedByTargetDate = limitedByTarget,
            )
        } else {
            null
        }
    return MacrocyclePlan(
        cycles = cycles,
        totalWeeks = weeks.size,
        horizonWarning = warning,
        reasons =
            listOfNotNull(
                ReasonCode.INITIAL_PLAN,
                ReasonCode.NEXT_CYCLE_RECOMMENDATION,
                warning?.suggestion,
            ),
        stamp = EngineStamps.create(MacrocycleInput.serializer(), input, config, on),
        priorities = priorities,
        weeks = weeks,
    )
}

private const val MIN_TRANSITION_WEEKS = 1
private const val MAX_TRANSITION_WEEKS = 2
private const val DAYS_PER_WEEK = 7L

/** Oblik jednog ciklusa pre dodele datuma. */
private data class CycleShape(
    val goal: Goal,
    val templateVersion: String,
    val developmentWeeks: Int,
    val transitionWeeks: Int,
    val elbowDeloadWeeks: Int,
) {
    val weeks: Int get() = CycleDurations.cycleWeeks(developmentWeeks, transitionWeeks, elbowDeloadWeeks)
}

/** `fitting` staje u raspolozive nedelje (uvek bar prvi ciklus), `required` je minimum da svaki cilj dobije ciklus. */
private data class Selection(
    val fitting: List<CycleShape>,
    val required: List<CycleShape>,
    /** Prvi ciklus staje u raspolozive nedelje. */
    val firstFits: Boolean,
)

private fun totalWeeks(shapes: List<CycleShape>): Int = CycleDurations.totalWeeks(shapes.map { it.weeks })

/** Raspolozive nedelje: horizont, ili manje ako ciljni datum pada ranije. */
private fun availableWeeks(input: MacrocycleInput): Pair<Int, Boolean> {
    val target = input.targetDate ?: return input.horizonWeeks to false
    val days = ChronoUnit.DAYS.between(input.startDate, target) + 1
    val untilTarget = Math.floorDiv(days, DAYS_PER_WEEK).toInt().coerceAtLeast(0)
    return if (untilTarget < input.horizonWeeks) untilTarget to true else input.horizonWeeks to false
}

/**
 * Redosled ciljeva po deficitu (PRD F14.3): `priority x (ukupno planirano + sledeci blok) - planirano cilja`
 * (u procentima, celi brojevi); sledeci blok je isti za sve ciljeve (najduzi sablon), pa duzi sablon nije favorizovan. Redosled ne zavisi od horizonta, pa je `fitting` prefiks.
 */
private fun chooseCycles(
    priorities: Map<Goal, Int>,
    mostImportant: Goal?,
    transition: Int,
    elbowAfter: Int,
    available: Int,
    firstGoal: Goal?,
): Selection {
    val eligible = Goal.entries.filter { priorities.getValue(it) > 0 }
    val planned = Goal.entries.associateWith { 0 }.toMutableMap()
    val nextBlockWeeks = TemplateMetas.all.maxOf { it.developmentWeeks }
    val shapes = mutableListOf<CycleShape>()
    var requiredCount = 0
    var fittingCount = 0
    while (requiredCount == 0 || totalWeeks(shapes) <= available) {
        val total = planned.values.sum()
        val goal =
            firstGoal?.takeIf { shapes.isEmpty() && it in eligible } ?: eligible
                .sortedWith(
                    compareByDescending<Goal> {
                        priorities.getValue(it) * (total + nextBlockWeeks) -
                            Priorities.TOTAL * planned.getValue(it)
                    }.thenByDescending { priorities.getValue(it) }
                        .thenBy { if (it == mostImportant) 0 else 1 }
                        .thenBy { it.ordinal },
                ).first()
        val meta = TemplateMetas.forGoal(goal)
        planned[goal] = planned.getValue(goal) + meta.developmentWeeks
        shapes +=
            CycleShape(
                goal = goal,
                templateVersion = meta.templateVersion,
                developmentWeeks = meta.developmentWeeks,
                transitionWeeks = transition,
                elbowDeloadWeeks = CycleDurations.elbowDeloadWeeks(meta.developmentWeeks, elbowAfter),
            )
        if (requiredCount == 0 && eligible.all { g -> shapes.any { it.goal == g } }) requiredCount = shapes.size
        if (totalWeeks(shapes) <= available) fittingCount = shapes.size
    }
    return Selection(
        fitting = shapes.take(maxOf(fittingCount, 1)),
        required = shapes.take(requiredCount),
        firstFits = fittingCount > 0,
    )
}

/** Datumi ciklusa: ciklus pocinje nedeljom retesta prethodnog (ili pocetnim testom) i zavrsava retest nedeljom. */
private fun placeCycles(
    shapes: List<CycleShape>,
    start: LocalDate,
): List<PlannedCycle> {
    var firstWeek = 0
    return shapes.mapIndexed { i, shape ->
        val lastWeek = firstWeek + shape.weeks
        val cycle =
            PlannedCycle(
                ordinal = i + 1,
                goal = shape.goal,
                templateVersion = shape.templateVersion,
                startDate = start.plusWeeks(firstWeek.toLong()),
                endDate = start.plusWeeks(lastWeek.toLong()).plusDays(DAYS_PER_WEEK - 1),
                developmentWeeks = shape.developmentWeeks,
                transitionWeeks = shape.transitionWeeks,
                elbowDeloadWeeks = shape.elbowDeloadWeeks,
                provisional = i > 0,
            )
        firstWeek = lastWeek
        cycle
    }
}

/** Nedelje redom: test, pa po ciklusu razvoj (+ lakat deload), prelaz (deload, taper) i retest. */
private fun timeline(
    shapes: List<CycleShape>,
    start: LocalDate,
    elbowAfter: Int,
): List<PlannedWeek> {
    val weeks = mutableListOf<PlannedWeek>()

    fun add(
        kind: WeekKind,
        ordinal: Int,
    ) {
        weeks += PlannedWeek(weeks.size + 1, start.plusWeeks(weeks.size.toLong()), kind, ordinal)
    }
    add(WeekKind.TEST, 1)
    shapes.forEachIndexed { i, shape ->
        val ordinal = i + 1
        for (w in 1..shape.developmentWeeks) {
            add(WeekKind.TRENING, ordinal)
            if (elbowAfter > 0 && w % elbowAfter == 0 && w < shape.developmentWeeks) add(WeekKind.LAKAT_DELOAD, ordinal)
        }
        add(WeekKind.DELOAD, ordinal)
        if (shape.transitionWeeks > 1) add(WeekKind.TAPER, ordinal)
        add(WeekKind.RETEST, ordinal)
    }
    return weeks
}
