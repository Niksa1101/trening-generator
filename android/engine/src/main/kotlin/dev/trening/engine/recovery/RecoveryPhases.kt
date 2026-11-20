package dev.trening.engine.recovery

import dev.trening.engine.model.RecoveryPhaseType
import dev.trening.engine.model.WeekKind
import dev.trening.engine.rules.RuleConfig

/** Preklopljene predloge spaja u jednu fazu; identitet prezivele faze je stabilan. */
fun mergeRecoveryPhases(phases: List<RecoveryPhase>): List<RecoveryPhase> {
    val sorted = phases.sortedWith(compareBy<RecoveryPhase> { it.start }.thenBy { it.id })
    val merged = mutableListOf<RecoveryPhase>()
    for (phase in sorted) {
        require(!phase.end.isBefore(phase.start)) { "Kraj faze je pre pocetka" }
        require(phase.id.isNotBlank()) { "Faza mora imati ID" }
        val previous = merged.lastOrNull()
        if (previous == null || phase.start.isAfter(previous.end)) {
            merged += phase
        } else {
            merged[merged.lastIndex] =
                previous.copy(
                    type = stricterType(previous.type, phase.type),
                    end = maxOf(previous.end, phase.end),
                    limits = stricter(previous.limits, phase.limits),
                    elbowDeload = previous.elbowDeload || phase.elbowDeload,
                    mergedIds = (previous.mergedIds + phase.id + phase.mergedIds).distinct(),
                )
        }
    }
    return merged
}

internal fun stricterType(
    a: RecoveryPhaseType,
    b: RecoveryPhaseType,
): RecoveryPhaseType =
    listOf(
        RecoveryPhaseType.PAUSE,
        RecoveryPhaseType.INJURY_DELOAD,
        RecoveryPhaseType.REACTIVE_DELOAD,
        RecoveryPhaseType.PLANNED_DELOAD,
        RecoveryPhaseType.BRIDGE,
        RecoveryPhaseType.TAPER,
    ).first { it == a || it == b }

private fun <T : Comparable<T>> lower(
    a: T?,
    b: T?,
): T? = listOfNotNull(a, b).minOrNull()

private fun <T : Comparable<T>> higher(
    a: T?,
    b: T?,
): T? = listOfNotNull(a, b).maxOrNull()

fun stricter(
    a: RecoveryLimits,
    b: RecoveryLimits,
): RecoveryLimits =
    RecoveryLimits(
        volumeFraction = lower(a.volumeFraction, b.volumeFraction),
        maxSets = lower(a.maxSets, b.maxSets),
        maxRepsPerSet = lower(a.maxRepsPerSet, b.maxRepsPerSet),
        maxPct = lower(a.maxPct, b.maxPct),
        minRestSec = higher(a.minRestSec, b.minRestSec),
        minEmomIntervalSec = higher(a.minEmomIntervalSec, b.minEmomIntervalSec),
        forbiddenKinds = a.forbiddenKinds + b.forbiddenKinds,
    )

/** Planer T027 vec ubacuje lakat nedelju; ovaj upit je potreban za reaktivni nastavak kalendara. */
fun elbowDeloadDue(
    cursor: TemplateCursor,
    config: RuleConfig,
    totalDevelopmentWeeks: Int,
): Boolean =
    cursor.developmentWeeksCompleted > 0 &&
        cursor.developmentWeeksCompleted % config.elbow.deloadAfterDevelopmentWeeks == 0 &&
        cursor.developmentWeeksCompleted < totalDevelopmentWeeks &&
        !cursor.paused

/** Pozivalac ne sme da preskoci ni nadoknadi nedelju tokom pauze ili deloada. */
fun advanceTemplate(
    cursor: TemplateCursor,
    completed: WeekKind,
    tolerated: Boolean,
): TemplateCursor =
    when (completed) {
        WeekKind.TRENING ->
            if (cursor.paused) {
                cursor
            } else {
                cursor.copy(
                    nextTemplateWeek = cursor.nextTemplateWeek + 1,
                    lastToleratedTemplateWeek =
                        if (tolerated) cursor.nextTemplateWeek else cursor.lastToleratedTemplateWeek,
                    developmentWeeksCompleted = cursor.developmentWeeksCompleted + 1,
                )
            }
        WeekKind.PAUZA, WeekKind.REAKTIVNI_DELOAD -> cursor.copy(paused = true)
        else -> cursor
    }

/** Na povratku se ponavlja prethodna tolerisana ili radi modifikovana sledeca, bez preskakanja. */
fun resumeTemplate(
    cursor: TemplateCursor,
    choice: ResumeChoice,
): TemplateCursor {
    require(cursor.paused) { "Sablon nije pauziran" }
    val next =
        when (choice) {
            ResumeChoice.REPEAT_TOLERATED -> cursor.lastToleratedTemplateWeek ?: cursor.nextTemplateWeek
            ResumeChoice.MODIFIED_NEXT -> cursor.nextTemplateWeek
        }
    return cursor.copy(nextTemplateWeek = next, paused = false)
}
