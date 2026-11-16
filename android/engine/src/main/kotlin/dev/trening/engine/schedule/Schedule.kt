package dev.trening.engine.schedule

import dev.trening.engine.formula.descendingCount
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.Pct
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ToFailure
import dev.trening.engine.model.with
import dev.trening.engine.templates.blockItems
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Mapiranje sablonske nedelje na raspored korisnika (PRD F3.4, D10; Sistem 13.7). Port `schedule.ts`.
//  - slot 1 = prvi upper dan posle odmora (od pocetka kalendarske nedelje ciklusa), ostali slotovi
//    idu ciklicno posle njega; isto za dane nogu,
//  - prioritetna lista po sablonu; poslednji slot naizmenicno deli preostale dane
//    (neparne nedelje prvi, parne drugi...), izostavljeni dan se ne prebacuje,
//  - visak slotova = odmor,
//  - najtezi hvat samo na slotu 1: na ostalim slotovima AZ x MAX i lestvice do otkaza -> 2 x 70%,
//    myo -> ravne 70/60/50%, penalty -> ravne 70%, top >= 80% Zs/Ps -> 75%; pred-tezak slot: plafon vuce 75%,
//  - lakat (L0-L2): slot 3 samo EMOM >= 60s.
// Cista funkcija: bez sata, slucajnosti i I/O. Uloge dana i `SLOT_*` provenance (v2) su T029.

/** PRD F3.4: plafon vuce na pred-teskom slotu i plafon "najtezeg hvata" van slota 1. */
const val PRE_HEAVY_PULL_CAP: Pct = 0.75

/** AZ x MAX / lestvica do otkaza van slota 1 -> 2 x 70%. */
const val DE_HEAVY_PCT: Pct = 0.7
const val DE_HEAVY_SETS: Int = 2

/** Myo van slota 1 -> ravne serije 70/60/50%. */
val DE_HEAVY_MYO: List<Pct> = listOf(0.7, 0.6, 0.5)

/** Penalty serije van slota 1 (i dok je MAX zabranjen u laktu) -> ravne 70% iste baze, bez kaznenih serija. */
const val DE_HEAVY_PENALTY_PCT: Pct = 0.7

/** Pred-teski slot: najvise ovoliko dana pre slota 1. */
const val PRE_HEAVY_MAX_GAP: Int = 2

/** Sistem 13.7 / PRD F3.4: EMOM na slotu 3 u L0-L2 (sekunde). */
const val ELBOW_MIN_EMOM_SEC: Int = 60

const val OMITTED_REASON: String = "izostavljeno zbog rasporeda"

private const val INVALID_SCHEDULE = "invalid_schedule"
private const val DEFAULT_PENALTY_STEP: Pct = 0.05
private const val NEAR_FAILURE_PAUSED_PCT: Pct = 0.8
private const val DAYS_IN_WEEK = 7
private const val FIRST_SLOT = 1
private const val ELBOW_EMOM_SLOT = 3
private const val DE_HEAVY_KEY = "deHeavy"

/** Pravila rasporeda (PRD F3.4). */
data class ScheduleRules(
    val minUpper: Int,
    val maxUpper: Int,
    val minLegs: Int,
    val maxLegs: Int,
)

/** PRD F3.4: 2-4 upper, 1-2 dana nogu. */
val SCHEDULE_RULES: ScheduleRules = ScheduleRules(minUpper = 2, maxUpper = 4, minLegs = 1, maxLegs = 2)

private fun dayAt(index: Int): ScheduleDay = ScheduleDay.entries[Math.floorMod(index, DAYS_IN_WEEK)]

private fun Schedule.isUpperAt(index: Int): Boolean = this[dayAt(index)] == ScheduleSlot.UPPER

/**
 * Validacija rasporeda (PRD F3.4): 7 dana, 2-4 upper, 1-2 noge; u lakat rezimu dva upper dana
 * nikad zaredom (i ned -> pon). Dan koji nedostaje u mapi je "nepoznata vrednost" (kao u TS-u:
 * vrednost koju tip ne moze da izrazi stize ovde kao odsutan kljuc). Baca `EngineException("invalid_schedule")`.
 */
fun validateSchedule(
    schedule: Schedule,
    elbowMode: Boolean = false,
) {
    for (d in ScheduleDay.entries) {
        if (schedule[d] == null) {
            throw EngineException(INVALID_SCHEDULE, "Raspored: nepoznata vrednost za ${d.code}")
        }
    }
    val upper = ScheduleDay.entries.count { schedule[it] == ScheduleSlot.UPPER }
    val legs = ScheduleDay.entries.count { schedule[it] == ScheduleSlot.NOGE }
    val r = SCHEDULE_RULES
    if (upper < r.minUpper || upper > r.maxUpper) {
        throw EngineException(
            INVALID_SCHEDULE,
            "Raspored mora imati ${r.minUpper}–${r.maxUpper} upper dana (ima $upper)",
        )
    }
    if (legs < r.minLegs || legs > r.maxLegs) {
        throw EngineException(INVALID_SCHEDULE, "Raspored mora imati ${r.minLegs}–${r.maxLegs} dana nogu (ima $legs)")
    }
    if (elbowMode) {
        for (i in 0 until DAYS_IN_WEEK) {
            if (schedule.isUpperAt(i) && schedule.isUpperAt(i + 1)) {
                throw EngineException(
                    INVALID_SCHEDULE,
                    "Lakat režim: dva upper dana zaredom (${dayAt(i).code}, ${dayAt(i + 1).code})",
                )
            }
        }
    }
}

/** Redosled slotova jedne nedelje (rezultat `slotOrder`). */
@Serializable
data class SlotOrder(
    /** Dan slota 1 (posle odmora). */
    val anchor: ScheduleDay,
    /** Upper dani redom: [slot 1, slot 2, ...]. */
    val upper: List<ScheduleDay>,
    /** Dani nogu redom (ciklicno od slota 1). */
    val legs: List<ScheduleDay>,
    /** Pred-teski upper slot (dan pre slota 1, najvise 2 dana ranije), ako postoji. */
    val preHeavy: ScheduleDay? = null,
)

/**
 * Redosled slotova. Slot 1 = prvi upper dan (od `weekStart`) kome je prethodni dan odmor; ako takvog nema,
 * prvi upper dan kome prethodni nije upper; inace prvi upper dan.
 */
fun slotOrder(
    schedule: Schedule,
    weekStart: ScheduleDay = ScheduleDay.PON,
): SlotOrder {
    val start = weekStart.ordinal
    val scan = (0 until DAYS_IN_WEEK).map { start + it }
    val anchorIdx =
        scan.firstOrNull { schedule.isUpperAt(it) && schedule[dayAt(it - 1)] == ScheduleSlot.ODMOR }
            ?: scan.firstOrNull { schedule.isUpperAt(it) && !schedule.isUpperAt(it - 1) }
            ?: scan.firstOrNull { schedule.isUpperAt(it) }
            ?: throw EngineException(INVALID_SCHEDULE, "Raspored nema upper dan")
    val cycle = (0 until DAYS_IN_WEEK).map { dayAt(anchorIdx + it) }
    val upper = cycle.filter { schedule[it] == ScheduleSlot.UPPER }
    val legs = cycle.filter { schedule[it] == ScheduleSlot.NOGE }
    // Pred-teski slot: poslednji upper slot pre slota 1, ako je najvise 2 dana pre njega
    // (Sistem 13.7: subota je "samo 1 dan" pre ponedeljka, uz nedelju odmora izmedju).
    val last = upper.last()
    val gap = Math.floorMod(anchorIdx - last.ordinal, DAYS_IN_WEEK)
    val preHeavy = if (upper.size > 1 && gap <= PRE_HEAVY_MAX_GAP) last else null
    return SlotOrder(anchor = dayAt(anchorIdx), upper = upper, legs = legs, preHeavy = preHeavy)
}

// ---------------------------------------------------------------------------
// Najtezi hvat van slota 1 (PRD F3.4)
// ---------------------------------------------------------------------------

private fun isPausedBase(base: TestCode?): Boolean = base == TestCode.Zs || base == TestCode.Ps

private fun isNearFailureItem(item: ItemSpec): Boolean {
    if (item.max == true) return true
    val pct = item.pct ?: return false
    return (isPausedBase(item.base) && pct >= NEAR_FAILURE_PAUSED_PCT) ||
        (item.exercise == ExerciseCode.APSOLUTNI_ZGIB && pct > PRE_HEAVY_PULL_CAP)
}

/** Da li blok nosi "najtezi hvat" koji sme samo na slot 1 (MAX, do otkaza, myo, penalty, top >= 80% Zs/Ps, AZ > 75%). */
fun isNearFailureBlock(spec: BlockSpec): Boolean {
    if (spec is BlockSpec.Myo || spec is BlockSpec.Penalty) return true
    if (spec is BlockSpec.Lestvica && spec.target is ToFailure) return true
    val items =
        if (spec is BlockSpec.TopBackoff) {
            listOf(spec.top) +
                spec.backoff.map { pct ->
                    ItemSpec(exercise = spec.top.exercise, base = spec.backoffBase ?: spec.top.base, pct = pct)
                }
        } else {
            blockItems(spec)
        }
    return items.any(::isNearFailureItem)
}

private fun deMax(item: ItemSpec): ItemSpec = if (item.max == true) item.copy(pct = DE_HEAVY_PCT, max = null) else item

private fun BlockSpec.metaWith(
    key: String,
    value: String,
): JsonObject = (meta ?: JsonObject(emptyMap())).with(key, JsonPrimitive(value))

private fun deHeavyMyo(spec: BlockSpec.Myo): BlockSpec {
    val base = spec.item.base
    return BlockSpec.TopBackoff(
        label = "Ravne serije 70/60/50% (umesto myo)",
        top = ItemSpec(exercise = spec.item.exercise, base = base, pct = DE_HEAVY_MYO[0]),
        backoff = DE_HEAVY_MYO.drop(1),
        backoffBase = base,
        rest = spec.rest ?: RestSpec.Auto,
        meta = spec.metaWith(DE_HEAVY_KEY, "myo"),
    )
}

private fun deHeavyPenalty(spec: BlockSpec.Penalty): BlockSpec {
    val sets = spec.sets ?: descendingCount(spec.to, spec.from, spec.stepPct ?: DEFAULT_PENALTY_STEP)
    return BlockSpec.Ravne(
        sets = sets,
        item = deMax(spec.item).copy(pct = DE_HEAVY_PENALTY_PCT),
        rest = spec.rest,
        label = "Ravne serije 70% (umesto penalty serija)",
        meta = spec.metaWith(DE_HEAVY_KEY, "penalty"),
    )
}

private fun deHeavyToFailure(spec: BlockSpec.Lestvica): BlockSpec {
    val items = spec.items.map { deMax(it).copy(pct = DE_HEAVY_PCT) }
    val meta = spec.metaWith(DE_HEAVY_KEY, "do_otkaza")
    return if (items.size == 1) {
        BlockSpec.Ravne(
            sets = DE_HEAVY_SETS,
            item = items[0],
            rest = spec.rest,
            label = "2 × 70% (umesto lestvice do otkaza)",
            meta = meta,
        )
    } else {
        BlockSpec.Superset(sets = DE_HEAVY_SETS, items = items, rest = spec.rest, meta = meta)
    }
}

/** Jedan blok van slota 1: MAX / do otkaza / myo se spustaju (pct plafoni idu kroz `slotModifiers`). */
fun deHeavyBlock(spec: BlockSpec): BlockSpec {
    if (spec is BlockSpec.Myo) return deHeavyMyo(spec)
    if (spec is BlockSpec.Penalty) return deHeavyPenalty(spec)
    if (spec is BlockSpec.Lestvica && spec.target is ToFailure) return deHeavyToFailure(spec)
    if (blockItems(spec).none { it.max == true }) return spec
    val meta = spec.metaWith(DE_HEAVY_KEY, "max")
    return when (spec) {
        is BlockSpec.Ravne ->
            spec.copy(
                sets = DE_HEAVY_SETS,
                item = deMax(spec.item),
                label = spec.label ?: "2 × 70% (umesto MAX)",
                meta = meta,
            )
        is BlockSpec.Tempo -> spec.copy(item = deMax(spec.item), meta = meta)
        is BlockSpec.TopBackoff -> spec.copy(top = deMax(spec.top), meta = meta)
        is BlockSpec.Superset -> spec.copy(items = spec.items.map(::deMax), meta = meta)
        is BlockSpec.Kompleks -> spec.copy(items = spec.items.map(::deMax), meta = meta)
        is BlockSpec.Emom -> spec.copy(items = spec.items.map(::deMax), meta = meta)
        is BlockSpec.Kruzni -> spec.copy(items = spec.items.map(::deMax), meta = meta)
        is BlockSpec.Talas -> spec.copy(items = spec.items.map(::deMax), meta = meta)
        // Ostali blokovi nemaju "x MAX" stavke.
        else -> spec
    }
}

fun deHeavyDay(day: TemplateDay): TemplateDay = day.copy(heavyGrip = false, blocks = day.blocks.map(::deHeavyBlock))

/** Plafoni jednog slota. */
@Serializable
data class SlotCaps(
    /** Van slota 1: top >= 80% Zs/Ps i AZ > 75% -> 75%. */
    val heavyCap: Boolean,
    /** Pred-teski slot: svaka vuca <= 75%. */
    val preHeavy: Boolean,
)

private val NO_CAPS = SlotCaps(heavyCap = false, preHeavy = false)

/** Korak 6 (I plafon) za slot: `capPct` hook (`plannedPct` ostaje iz sablona). Bez plafona nema nijednog hook-a. */
fun slotModifiers(caps: SlotCaps): PartialModifiers {
    if (!caps.heavyCap && !caps.preHeavy) return PartialModifiers.NONE
    return PartialModifiers(
        capPct = { q: PctQuery ->
            var pct = q.pct
            if (caps.preHeavy && q.pattern == Pattern.VUCA) pct = minOf(pct, PRE_HEAVY_PULL_CAP)
            val heavy =
                (isPausedBase(q.base) && pct >= NEAR_FAILURE_PAUSED_PCT) || q.exercise == ExerciseCode.APSOLUTNI_ZGIB
            if (caps.heavyCap && heavy) pct = minOf(pct, PRE_HEAVY_PULL_CAP)
            pct
        },
    )
}

/** Spaja dva skupa modifikatora: plafoni se uzimaju kao manji, ostali hook-ovi se ulancavaju (`a` pa `b`). */
fun composeModifiers(
    a: PartialModifiers,
    b: PartialModifiers,
): PartialModifiers {
    val ac = a.capPct
    val bc = b.capPct
    val asets = a.sets
    val bsets = b.sets
    val apeak = a.peak
    val bpeak = b.peak
    val arf = a.restFactor
    val brf = b.restFactor
    val asub = a.substitute
    val bsub = b.substitute
    return PartialModifiers(
        capPct = if (ac != null && bc != null) ({ q -> minOf(ac(q), bc(q)) }) else bc ?: ac,
        sets = if (asets != null && bsets != null) ({ n, q -> bsets(asets(n, q), q) }) else bsets ?: asets,
        peak = if (apeak != null && bpeak != null) ({ n, q -> bpeak(apeak(n, q), q) }) else bpeak ?: apeak,
        restFactor = if (arf != null && brf != null) ({ q -> arf(q) * brf(q) }) else brf ?: arf,
        substitute = if (asub != null && bsub != null) ({ item, q -> bsub(asub(item, q), q) }) else bsub ?: asub,
    )
}

// ---------------------------------------------------------------------------
// Lakat: slot 3 samo EMOM (Sistem 13.7, PRD F3.4)
// ---------------------------------------------------------------------------

private fun hasEmom(day: TemplateDay): Boolean = day.blocks.any { it is BlockSpec.Emom }

private fun emomFrom(
    source: BlockSpec,
    kind: BlockKind,
    sets: Int,
    items: List<ItemSpec>,
): BlockSpec =
    BlockSpec.Emom(
        intervalSec = ELBOW_MIN_EMOM_SEC,
        rounds = sets,
        items = items,
        meta = source.metaWith("emomFrom", kind.code),
    )

/**
 * Dan za slot 3 u L0-L2: EMOM blokovi ostaju, ravne/superset/kompleks postaju EMOM 60s (runde = serije),
 * ostali trening blokovi otpadaju; ABS/HIIT i tekst ostaju. Interval >= 60s se proverava posle
 * prosirenja (`enforceMinEmom`, posle faktora pauze).
 */
fun emomOnlyDay(day: TemplateDay): TemplateDay {
    val blocks =
        day.blocks.mapNotNull { b ->
            when (b) {
                is BlockSpec.Emom, is BlockSpec.Abs, is BlockSpec.Hiit, is BlockSpec.Tekst -> b
                is BlockSpec.Ravne -> emomFrom(b, BlockKind.RAVNE, b.sets, listOf(b.item))
                is BlockSpec.Superset -> emomFrom(b, BlockKind.SUPERSET, b.sets, b.items)
                is BlockSpec.Kompleks -> emomFrom(b, BlockKind.KOMPLEKS, b.sets, b.items)
                else -> null
            }
        }
    return day.copy(heavyGrip = false, blocks = blocks)
}

private val DEFAULT_EMOM_LABEL = Regex("EMOM \\d+s × \\d+")

/** EMOM interval >= `min` (posle faktora pauze); natpis se uskladuje. Ostali blokovi i interval >= `min` ostaju isti objekat. */
fun enforceMinEmom(
    block: GeneratedBlock,
    min: Int,
): GeneratedBlock {
    val interval = block.emomIntervalSec
    if (block.kind != BlockKind.EMOM || interval == null || interval >= min) return block
    val label = block.label
    return block.copy(
        emomIntervalSec = min,
        label = if (label != null && DEFAULT_EMOM_LABEL.matches(label)) "EMOM ${min}s × ${block.sets ?: 0}" else label,
        meta = block.meta.with("emomIntervalRaisedFrom", JsonPrimitive(interval)),
    )
}

// ---------------------------------------------------------------------------
// mapWeek
// ---------------------------------------------------------------------------

/** Zasto je dan odmor. */
@Serializable
enum class RestReason {
    @SerialName("odmor")
    ODMOR,

    @SerialName("visak_slotova")
    VISAK_SLOTOVA,

    @SerialName("lakat_slot3")
    LAKAT_SLOT3,
}

/** Jedan dan rasporeda posle mapiranja (7 po nedelji, pon ... ned). */
@Serializable
data class MappedDay(
    val weekday: ScheduleDay,
    val scheduleSlot: ScheduleSlot,
    /** Uloga mapiranog sablonskog dana; `null` = odmor. */
    val role: DayRole? = null,
    /** Redni broj slota svoje vrste (1...), `null` za odmor iz rasporeda. */
    val slot: Int? = null,
    /** Sablonski dan posle prilagodjavanja slotu (najtezi hvat, EMOM-only); `null` = odmor. */
    val templateDay: TemplateDay? = null,
    val caps: SlotCaps = NO_CAPS,
    /** EMOM interval >= ovoga posle prosirenja (lakat slot 3). */
    val minEmomIntervalSec: Int? = null,
    val restReason: RestReason? = null,
    /** Dani koje je ovaj slot te nedelje izostavio (naizmenicni slot). */
    val omitted: List<OmittedDay> = emptyList(),
    val notes: String? = null,
)

@Serializable
data class MappedWeek(
    /** `TemplateWeek.index`. */
    val templateWeek: Int,
    /** Kalendarska nedelja ciklusa (1...); odredjuje naizmenicni slot. */
    val weekIndex: Int,
    val order: SlotOrder,
    /** 7 dana redom pon ... ned. */
    val days: List<MappedDay>,
    val omitted: List<OmittedDay>,
)

data class MapWeekOptions(
    /** Prvi dan kalendarske nedelje ciklusa (bira slot 1 kod vise kandidata). */
    val weekStart: ScheduleDay = ScheduleDay.PON,
    /** Lakat L0-L2: slot 3 samo EMOM >= 60s (Sistem 13.7); ukljucuje lakat politika. */
    val elbowSlot3EmomOnly: Boolean = false,
)

private data class Assignment(
    val day: TemplateDay?,
    val omitted: List<TemplateDay>,
    val restReason: RestReason?,
)

private val byPriority: Comparator<TemplateDay> = compareBy<TemplateDay> { it.priority }.thenBy { it.day }

/** Slotovi 1...k-1 fiksno po prioritetu, poslednji naizmenicno (round robin po `weekIndex`), visak = odmor. */
private fun assign(
    days: List<TemplateDay>,
    k: Int,
    weekIndex: Int,
    pickLast: ((List<TemplateDay>) -> TemplateDay?)? = null,
): List<Assignment> =
    List(k) { s ->
        if (s < k - 1 || days.size <= k) {
            val day = days.getOrNull(s)
            Assignment(day, emptyList(), if (day == null) RestReason.VISAK_SLOTOVA else null)
        } else {
            val candidates = days.drop(s)
            val rotated = candidates[Math.floorMod(weekIndex - FIRST_SLOT, candidates.size)]
            val day = pickLast?.invoke(candidates) ?: rotated
            Assignment(day, candidates.filter { it !== day }, null)
        }
    }

private fun restDay(
    weekday: ScheduleDay,
    scheduleSlot: ScheduleSlot,
): MappedDay = MappedDay(weekday = weekday, scheduleSlot = scheduleSlot, restReason = RestReason.ODMOR)

private fun omittedNote(omitted: List<OmittedDay>): String? =
    if (omitted.isEmpty()) {
        null
    } else {
        "Izostavljeno zbog rasporeda: ${omitted.joinToString(", ") { "${it.title} (dan ${it.templateDay})" }}"
    }

private fun omittedOf(
    day: TemplateDay,
    role: DayRole,
    slot: Int,
    weekday: ScheduleDay,
): OmittedDay = OmittedDay(day.day, day.title, role, slot, weekday, OMITTED_REASON)

/** Stanje jednog mapiranja: mapa dan -> rezultat i skupljena izostavljanja. */
private class WeekPlacer(
    private val schedule: Schedule,
    private val order: SlotOrder,
    private val emomOnly: Boolean,
) {
    private val byDay = LinkedHashMap<ScheduleDay, MappedDay>()
    val omittedAll = ArrayList<OmittedDay>()

    fun place(
        role: DayRole,
        weekdays: List<ScheduleDay>,
        assignments: List<Assignment>,
    ) {
        assignments.forEachIndexed { si, a -> placeSlot(role, weekdays[si], si + FIRST_SLOT, a) }
    }

    private fun placeSlot(
        role: DayRole,
        weekday: ScheduleDay,
        slot: Int,
        a: Assignment,
    ) {
        val omitted = a.omitted.map { omittedOf(it, role, slot, weekday) }
        omittedAll += omitted
        val scheduleSlot = if (role == DayRole.UPPER) ScheduleSlot.UPPER else ScheduleSlot.NOGE
        val assigned = a.day
        if (assigned == null) {
            byDay[weekday] =
                restDay(weekday, scheduleSlot).copy(
                    slot = slot,
                    restReason = a.restReason,
                    notes = "Odmor (višak slotova u rasporedu)",
                )
            return
        }
        var day = assigned
        var restReason: RestReason? = null
        var minEmom: Int? = null
        val notes = ArrayList<String>()
        var caps = NO_CAPS
        if (role == DayRole.UPPER && slot != FIRST_SLOT) {
            caps = SlotCaps(heavyCap = true, preHeavy = weekday == order.preHeavy)
            if (day.blocks.any(::isNearFailureBlock)) {
                notes += "Najteži hvat spušten (slot $slot, samo slot 1 nosi MAX/top/myo)"
            }
            if (caps.preHeavy) notes += "Pred-teški slot: vuča najviše 75%"
            day = deHeavyDay(day)
        }
        if (role == DayRole.UPPER && emomOnly && slot == ELBOW_EMOM_SLOT) {
            day = emomOnlyDay(day)
            minEmom = ELBOW_MIN_EMOM_SEC
            notes += "Lakat: slot 3 samo EMOM ≥ 60s"
            if (day.blocks.none { it is BlockSpec.Emom }) restReason = RestReason.LAKAT_SLOT3
        }
        omittedNote(omitted)?.let { notes += it }
        if (restReason != null) {
            val dropped = omittedOf(assigned, role, slot, weekday)
            byDay[weekday] =
                restDay(weekday, scheduleSlot).copy(
                    slot = slot,
                    restReason = restReason,
                    omitted = omitted + dropped,
                    notes =
                        (notes + "Izostavljeno zbog rasporeda: ${assigned.title} (dan ${assigned.day})")
                            .joinToString(
                                ". ",
                            ),
                )
            omittedAll += dropped
            return
        }
        byDay[weekday] =
            MappedDay(
                weekday = weekday,
                scheduleSlot = scheduleSlot,
                role = role,
                slot = slot,
                templateDay = day,
                caps = caps,
                minEmomIntervalSec = minEmom,
                omitted = omitted,
                notes = notes.takeIf { it.isNotEmpty() }?.joinToString(". "),
            )
    }

    fun days(): List<MappedDay> = ScheduleDay.entries.map { d -> byDay[d] ?: restDay(d, schedule.getValue(d)) }
}

/**
 * Mapira sablonsku nedelju na raspored (PRD F3.4). `weekIndex` (1...) odredjuje naizmenicni slot:
 * neparne nedelje prvi preostali dan, parne drugi (round robin kad ih je vise od 2).
 * Baca `EngineException("invalid_schedule")` za neispravan raspored.
 */
fun mapWeek(
    templateWeek: TemplateWeek,
    schedule: Schedule,
    weekIndex: Int,
    options: MapWeekOptions = MapWeekOptions(),
): MappedWeek {
    validateSchedule(schedule)
    val order = slotOrder(schedule, options.weekStart)
    val upperDays = templateWeek.days.filter { it.role == DayRole.UPPER }.sortedWith(byPriority)
    val legDays = templateWeek.days.filter { it.role == DayRole.NOGE }.sortedWith(byPriority)
    val emomOnly = options.elbowSlot3EmomOnly && order.upper.size >= ELBOW_EMOM_SLOT

    val pickEmom: ((List<TemplateDay>) -> TemplateDay?)? =
        if (emomOnly && order.upper.size == ELBOW_EMOM_SLOT) ({ c -> c.firstOrNull(::hasEmom) }) else null
    val upperAssign = assign(upperDays, order.upper.size, weekIndex, pickEmom)
    val legAssign = assign(legDays, order.legs.size, weekIndex)

    val placer = WeekPlacer(schedule, order, emomOnly)
    placer.place(DayRole.UPPER, order.upper, upperAssign)
    placer.place(DayRole.NOGE, order.legs, legAssign)
    return MappedWeek(
        templateWeek = templateWeek.index,
        weekIndex = weekIndex,
        order = order,
        days = placer.days(),
        omitted = placer.omittedAll.toList(),
    )
}
