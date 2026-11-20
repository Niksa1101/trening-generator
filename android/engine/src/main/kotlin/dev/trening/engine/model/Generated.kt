package dev.trening.engine.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Izlaz (snapshot): 1:1 sa `plan_day` / `plan_block` / `plan_item` (DB 3.5). types.ts, TECH 4.3.
// Datumi su ISO stringovi `YYYY-MM-DD` kao u TS (racun nad datumima je u `calendar/`).

/** Formula jedne serije u semi (za prikaz F4.4 kad serije nemaju isti procenat ili bazu). */
@Serializable
data class SetFormula(
    val base: TestCode,
    val baseValue: Int,
    val pct: Pct,
    val plannedPct: Pct,
)

/**
 * Stavka dana (`plan_item`). Polja posle `note` su v2 atributi (DB 3.5); `null` znaci legacy podrazumevanu
 * vrednost: `variantCode` = `std`, `role` = `main`, `unilateral` = `false`, `rehabSubstitution` = `false`,
 * a ostalo "nije zadato". Legacy izlaz ih ne upisuje (`explicitNulls = false`), pa parity ostaje isti.
 */
@Serializable
data class GeneratedItem(
    val position: Int,
    val exerciseCode: ExerciseCode,
    val baseCode: TestCode? = null,
    val baseValue: Int? = null,
    /** Posle plafona (korak 6) i zamene (korak 10). */
    val pct: Pct? = null,
    /** Iz sablona, pre plafona. */
    val plannedPct: Pct? = null,
    /** Tacno jedno od `reps`, `repsScheme`, `durationSec` nije `null`. */
    val reps: Int? = null,
    val repsScheme: List<Int>? = null,
    val durationSec: Int? = null,
    val perLeg: Boolean,
    val band: String? = null,
    val substitutedFrom: ExerciseCode? = null,
    val note: String? = null,
    val variantCode: String? = null,
    val role: ItemRole? = null,
    val unilateral: Boolean? = null,
    /** Spoljasnje opterecenje u gramima. */
    val loadG: Int? = null,
    val supportHeightCm: Int? = null,
    val tempo: String? = null,
    val targetRir: Int? = null,
    val repRangeMin: Int? = null,
    val repRangeMax: Int? = null,
    val rehabSubstitution: Boolean? = null,
)

/**
 * `plan_block.meta` (jsonb). Kljucevi su opcioni, a nepoznati se prenose iz sablona; zato je meta
 * JSON objekat, a tipizovan pristup poznatim kljucevima je u `BlockMeta.kt` (`MetaKeys`, `DescendingMeta`...).
 */
typealias BlockMeta = JsonObject

@Serializable
data class GeneratedBlock(
    val position: Int,
    val kind: BlockKind,
    val label: String? = null,
    /** Serije / krugovi / runde. */
    val sets: Int? = null,
    val restKind: RestKind,
    val restSec: Int? = null,
    val restPerRepSec: Int? = null,
    val emomIntervalSec: Int? = null,
    val text: String? = null,
    val meta: BlockMeta = JsonObject(emptyMap()),
    val items: List<GeneratedItem>,
)

@Serializable
data class GeneratedDay(
    /** ISO datum `YYYY-MM-DD` (Europe/Belgrade). */
    val date: String,
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val templateDay: Int? = null,
    val dayType: DayType,
    val title: String,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    val notes: String? = null,
    val blocks: List<GeneratedBlock>,
)

/** Sablonski dan koji raspored te nedelje nije dobio (PRD F3.4: "izostavljeno zbog rasporeda"). */
@Serializable
data class OmittedDay(
    val templateDay: Int,
    val title: String,
    val role: DayRole,
    /** Slot koji je te nedelje dobio drugi dan. */
    val slot: Int,
    val weekday: ScheduleDay,
    val reason: String,
)

/** Pregled kalendarske nedelje ciklusa (nije tabela; za prikaz F4.3 i servis). */
@Serializable
data class GeneratedWeek(
    val weekIndex: Int,
    val weekKind: WeekKind,
    val templateWeek: Int? = null,
    val startDate: String,
    val endDate: String,
    val omitted: List<OmittedDay>,
)

@Serializable
data class GeneratedPlan(
    val engineVersion: String,
    val inputsHash: String,
    val days: List<GeneratedDay>,
    /** Poslednji dan retesta (`cycle.end_date`). */
    val endDate: String,
    /** Broj trening nedelja sablona (`cycle.training_weeks`, bez lakat deload nedelja). */
    val trainingWeeks: Int,
    val weeks: List<GeneratedWeek>,
)
