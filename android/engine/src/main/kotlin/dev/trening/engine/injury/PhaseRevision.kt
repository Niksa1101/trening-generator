@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.injury

import dev.trening.engine.elbow.ProjectionInput
import dev.trening.engine.elbow.ProjectionWeek
import dev.trening.engine.elbow.projectPhases
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DraftDay
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.provenance.EngineStamps
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.validation.validatePlan
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Revizija sačuvanog plana posle odluke o L/P fazi (T080, PRD F7.9, DB 5.4). Plan se ne generiše ponovo: za svaki
// dan od `from` faza dana postaje stroža od sačuvane i nove projekcije (T022 projekcija iz potvrđene istorije), a
// završni validator (T039) sprovodi plafone i zabrane te faze. Doza nikad ne raste; labavija faza važi tek kad se
// plan generiše ponovo (D214-injury).

@Serializable
data class PhaseRevisionInput(
    /** Prvi dan koji revizija sme da menja (DB 5.4 `effective_from`). */
    val from: LocalDate,
    /** Važeći dani sačuvanog plana (dani pre [from] se ignorišu). */
    val days: List<GeneratedDay>,
    /** Nedelje ciklusa za projekciju faza; prazno = svaka nedelja od prvog dana je trening nedelja. */
    val calendar: List<ProjectionWeek> = emptyList(),
    /** Potvrđena istorija faza epizode, zajedno sa novom odlukom (važi od [from]). */
    val history: List<PhaseHistoryEntry>,
    val start: ElbowPhases = ElbowPhases(ElbowPhase.L0, DipsPhase.P0),
    /** Razlikuje nove odluke istih faza od zastarele revizije sa istim danima. */
    val decisionIds: List<Long> = emptyList(),
)

@Serializable
data class PhaseRevisionPlan(
    val days: List<GeneratedDay>,
    /** Izmene validatora, redom (`seq` od 1). */
    val modifications: List<Modification>,
    /** Datumi dana čija se faza ili sadržaj promenio. */
    val changedDates: List<String>,
    /** Dani koji su ostali bez rada i postali odmor. */
    val restDates: List<String>,
    val stamp: EngineStamp,
)

/** Revidirani dani od [PhaseRevisionInput.from] za novu L/P istoriju; sadržaj se samo pooštrava. */
fun revisePlanForPhases(
    input: PhaseRevisionInput,
    config: RuleConfig,
): PhaseRevisionPlan {
    val days = input.days.filter { !LocalDate.parse(it.date).isBefore(input.from) }.sortedBy { it.date }
    val trainingStart = input.calendar.firstOrNull()?.weekStart ?: days.firstOrNull()?.date ?: input.from.toString()
    val projection = ProjectionInput(input.start, trainingStart, input.history, input.calendar.ifEmpty { null })
    val out = mutableListOf<GeneratedDay>()
    val modifications = mutableListOf<Modification>()
    val changed = mutableListOf<String>()
    val rest = mutableListOf<String>()
    for (day in days) {
        val projected = projectPhases(projection, day.date)
        val elbow = stricter(day.elbowPhase, projected.elbow.phase)
        val dips = stricter(day.dipsPhase, projected.dips.phase)
        if (elbow == day.elbowPhase && dips == day.dipsPhase) {
            out += day
            continue
        }
        changed += day.date
        val tightened = day.copy(elbowPhase = elbow, dipsPhase = dips)
        if (tightened.blocks.isEmpty()) {
            out += tightened
            continue
        }
        val date = LocalDate.parse(day.date)
        val constraints =
            injuryConstraints(
                InjuryInput(BodyRegion.ELBOW, phaseHistory = input.history),
                elbow,
                dips,
                emptyList(),
                date,
            ).relativeToStoredPhases(day.elbowPhase, day.dipsPhase)
        val validated = validatePlan(PlanDraft(listOf(tightened.toDraft())), constraints, config)
        modifications += validated.modifications
        val result = validated.draft.days.single()
        if (result.blocks.isEmpty() && result.dayType != DayType.ODMOR) {
            rest += day.date
            out +=
                tightened.copy(
                    dayType = DayType.ODMOR,
                    title = REST_TITLE,
                    templateDay = null,
                    templateWeek = null,
                    blocks = emptyList(),
                )
        } else {
            out += tightened.copy(blocks = result.blocks)
        }
    }
    return PhaseRevisionPlan(
        days = out,
        modifications = modifications.mapIndexed { index, mod -> mod.copy(seq = index + 1) },
        changedDates = changed,
        restDates = rest,
        stamp = EngineStamps.create(PhaseRevisionInput.serializer(), input, config, input.from),
    )
}

private const val REST_TITLE = "Odmor"

private fun stricter(
    stored: ElbowPhase?,
    projected: ElbowPhase,
): ElbowPhase = if (stored == null || projected.ordinal < stored.ordinal) projected else stored

private fun stricter(
    stored: DipsPhase?,
    projected: DipsPhase,
): DipsPhase = if (stored == null || projected.ordinal < stored.ordinal) projected else stored

private fun GeneratedDay.toDraft(): DraftDay =
    DraftDay(
        date = LocalDate.parse(date),
        weekIndex = weekIndex,
        weekKind = weekKind,
        dayType = dayType,
        templateWeek = templateWeek,
        templateDay = templateDay,
        elbowPhase = elbowPhase,
        dipsPhase = dipsPhase,
        blocks = blocks,
        title = title,
        notes = notes,
    )
