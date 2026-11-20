package dev.trening.engine.templates

import dev.trening.engine.model.Goal
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestDaySpec

/**
 * Jedan sablon u registru (`Templates`). Podaci su u zasebnom fajlu po sablonu
 * (`LetnjiTemplate.kt`, `BeastTemplate.kt`, `ZimskiTemplate.kt`),
 * koji tiket sablona (T012-T014) popunjava bez izmene registra (D105).
 */
interface TemplateDefinition {
    val id: TemplateId

    /** Verzija sablona koja se upisuje uz plan (`template_version`, DB 2.1), npr. `letnji_v1`. */
    val version: String

    /** Cilj iz kog se sablon bira (PRD 3, D1). */
    val goal: Goal

    /** Broj trening nedelja (PRD 3 / D3: Letnji 6, Beast 7, Zimski 6). */
    val trainingWeeks: Int

    /** Trening nedelje sablona, redom (indeks = nedelja ciklusa po Sistemu 7; test nedelja je 1). */
    val weeks: List<TemplateWeek>
}

/** Deload sabloni posle sablona (TS `getDeload`): dve nedelje po 4 dana treninga (Sistem 9.2-9.4). */
interface DeloadSource {
    fun weeks(template: TemplateId): List<TemplateWeek>
}

/** Vrsta nedelje testiranja (TS `TestWeekOptions.kind`). */
enum class TestWeekKind { TEST, RETEST }

/** Opcije test nedelje / retesta (TS `TestWeekOptions`). */
data class TestWeekOptions(
    val kind: TestWeekKind,
    /** Test nedelja: cilj ciklusa (BUR samo za izdrzljivost, PRD F2.5). */
    val goal: Goal? = null,
    /** Retest: sledeci planirani cilj (BUR samo ako je izdrzljivost, PRD F3.3). */
    val nextGoal: Goal? = null,
    val elbowMode: Boolean = false,
    /** Obavezan u lakat varijanti: testovi idu samo na upper slotove. */
    val schedule: Schedule? = null,
)

/** Test nedelja i retest (TS `getTestWeek`, Sistem 2.2, 9.5). */
interface TestWeekSource {
    fun days(options: TestWeekOptions): List<TestDaySpec>
}
