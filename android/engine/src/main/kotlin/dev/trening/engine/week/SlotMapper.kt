package dev.trening.engine.week

import dev.trening.engine.blocks.baseOf
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.Dose
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Modification
import dev.trening.engine.model.OmittedDay
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PctQuery
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RuleRef
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.blockKind
import dev.trening.engine.rules.RuleConfig
import dev.trening.engine.schedule.ELBOW_MIN_EMOM_SEC
import dev.trening.engine.schedule.MapWeekOptions
import dev.trening.engine.schedule.MappedDay
import dev.trening.engine.schedule.MappedWeek
import dev.trening.engine.schedule.PRE_HEAVY_PULL_CAP
import dev.trening.engine.schedule.RestReason
import dev.trening.engine.schedule.SlotCaps
import dev.trening.engine.schedule.deHeavyDay
import dev.trening.engine.schedule.emomOnlyDay
import dev.trening.engine.schedule.mapWeek
import dev.trening.engine.schedule.slotModifiers
import dev.trening.engine.templates.blockItems
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

// Korak 4 pipeline-a (TECH 4.5, PRD F15.1): omotac oko legacy mapiranja (`schedule/`, T015) koji dodaje
//  - uloge dana (`TrainingDayRole`), kao oznake slotova nad istim mapiranjem, ne kao dodatne sablone,
//  - `Modification` zapis za svaku izmenu mapiranja (`slot_omitted`, `slot_deheavy`, `slot_emom_only`, `slot_heavy_cap`),
//  - podatke o oporavku pred-teskog slota za ponedeljak (ulaz budzeta, T041).
// Legacy funkcije se ne menjaju: mapiranje i izmene dana rade `mapWeek`, `deHeavyDay` i `emomOnlyDay`, a ovaj
// fajl samo racuna sta se promenilo. Cista funkcija: bez sata, slucajnosti i I/O; datum nedelje je ulaz.

/** Procenat iz plafona slota (PRD F3.4); isti broj kao u `slotModifiers`. */
const val SLOT_CAP_PCT: Double = PRE_HEAVY_PULL_CAP

private const val FIRST_SLOT = 1
private const val DAYS_IN_WEEK = 7
private const val DE_HEAVY_KEY = "deHeavy"
private const val KEY_OMITTED = "slot.omitted"
private const val KEY_DE_HEAVY = "slot.heavyGripOnlyOnSlot1"
private const val KEY_EMOM_ONLY = "slot.elbowSlot3EmomOnly"
private const val KEY_HEAVY_CAP = "slot.heavyGripCap"
private const val KEY_PRE_HEAVY_CAP = "slot.preHeavyPullCap"
private const val KIND_HEAVY_GRIP = "heavy_grip"
private const val KIND_PRE_HEAVY = "pre_heavy"

/** Opcije koraka 4: `MapWeekOptions` + datum prvog dana kalendarske nedelje (da `ItemRef` dobije datume). */
data class SlotMapOptions(
    /** Prvi dan kalendarske nedelje ciklusa (bira slot 1 kod vise kandidata). */
    val weekStart: ScheduleDay = ScheduleDay.PON,
    /** Lakat L0-L2: slot 3 samo EMOM >= 60s. */
    val elbowSlot3EmomOnly: Boolean = false,
    /** Datum koji pada na `weekStart`; `null` = zapisi izmena nemaju datum (samo indeks nedelje). */
    val weekStartDate: LocalDate? = null,
) {
    internal fun toMapWeek(): MapWeekOptions =
        MapWeekOptions(weekStart = weekStart, elbowSlot3EmomOnly = elbowSlot3EmomOnly)
}

/** Jedan dan nedelje posle koraka 4: legacy rezultat + uloga dana. */
data class SlotDay(
    val weekday: ScheduleDay,
    /** Datum dana (`weekStartDate` + pomeraj od `weekStart`), ili `null` bez `weekStartDate`. */
    val date: LocalDate?,
    val role: TrainingDayRole,
    /** Legacy rezultat mapiranja (sablonski dan posle izmena, plafoni, izostavljeni dani). */
    val mapped: MappedDay,
)

/**
 * Oporavak pred-teskog slota (PRD F15.1: "subota se kontroliše i prema oporavku za ponedeljak").
 * Samo podaci za budzet (T041); mapper ne odlucuje o budzetu.
 */
data class PreHeavyRecovery(
    /** Pred-teski upper slot (dan pre slota 1, najvise 2 dana ranije). */
    val day: ScheduleDay,
    val role: TrainingDayRole,
    /** Sablonski dan koji je taj slot dobio (`null` ako je izostavljen zbog lakta). */
    val templateDay: Int?,
    /** Slot 1 koji sledi (npr. ponedeljak). */
    val nextAnchorDay: ScheduleDay,
    val nextAnchorRole: TrainingDayRole,
    /** Dana odmora/pauze izmedju pred-teskog slota i slota 1 (0 = susedni dani). */
    val daysBetween: Int,
    /** EMOM blokovi na pred-teskom slotu (mali broj ponavljanja u EMOM-u ne znaci mali napor, F15.1). */
    val emomBlocks: Int,
    /** Blokovi sa serijama vuce posle izmena mapiranja. */
    val pullBlocks: Int,
    /** Plafon vuce koji vazi za taj slot (razlomak baze). */
    val pullCapPct: Double,
)

/** Izlaz koraka 4. */
data class SlotMapResult(
    /** Legacy rezultat (nepromenjen). */
    val week: MappedWeek,
    /** 7 dana redom pon ... ned, sa ulogom dana. */
    val days: List<SlotDay>,
    /** Sve izmene mapiranja, `seq` od 1 deterministicki (dan, pa vrsta izmene, pa blok / stavka). */
    val modifications: List<Modification>,
    /** Oporavak pred-teskog slota; `null` bez pred-teskog slota. */
    val preHeavyRecovery: PreHeavyRecovery?,
)

/**
 * Uloga dana po slotu (PRD F15.1; podrazumevani raspored: pon performance, uto strength_control, cet
 * volume_hypertrophy, pet volume_endurance, sub density_technique):
 *  - upper: slot 1 `performance`, slot 2 `volume_hypertrophy`, slot 3 `density_technique`, slot 4
 *    `volume_hypertrophy` (drugi submaksimalni upper dan; najtezi hvat je ionako samo na slotu 1),
 *  - noge: slot 1 `strength_control`, slot 2 `volume_endurance`.
 * Dan odmora (i slot bez treninga) je `rest`. Test nedelju (`test`) oznacava pozivalac, jer nema mapiranja na raspored.
 */
fun dayRoleOf(
    role: DayRole,
    slot: Int,
): TrainingDayRole =
    when (role) {
        DayRole.UPPER -> UPPER_ROLES[(slot - FIRST_SLOT).coerceIn(0, UPPER_ROLES.lastIndex)]
        DayRole.NOGE -> LEG_ROLES[(slot - FIRST_SLOT).coerceIn(0, LEG_ROLES.lastIndex)]
    }

private val UPPER_ROLES =
    listOf(
        TrainingDayRole.PERFORMANCE,
        TrainingDayRole.VOLUME_HYPERTROPHY,
        TrainingDayRole.DENSITY_TECHNIQUE,
        TrainingDayRole.VOLUME_HYPERTROPHY,
    )

private val LEG_ROLES = listOf(TrainingDayRole.STRENGTH_CONTROL, TrainingDayRole.VOLUME_ENDURANCE)

private fun roleOf(day: MappedDay): TrainingDayRole {
    val role = day.role
    val slot = day.slot
    val trains = day.templateDay != null && role != null && slot != null
    return if (trains) dayRoleOf(checkNotNull(role), checkNotNull(slot)) else TrainingDayRole.REST
}

/**
 * Korak 4 (Slot Mapper, TECH 4.5): `mapWeek` + uloge dana + `Modification` zapisi.
 * Izostavljeni dan se nikad ne prebacuje ni duplira: ostaje samo u `week.omitted` i kao `slot_omitted` zapis.
 */
fun mapSlots(
    templateWeek: TemplateWeek,
    schedule: Schedule,
    weekIndex: Int,
    config: RuleConfig,
    options: SlotMapOptions = SlotMapOptions(),
): SlotMapResult {
    val week = mapWeek(templateWeek, schedule, weekIndex, options.toMapWeek())
    val days = week.days.map { SlotDay(it.weekday, dateOf(it.weekday, options), roleOf(it), it) }
    val modifications = ArrayList<Modification>()
    for (day in days) {
        val ctx = DayContext(config, week.weekIndex, day, options.elbowSlot3EmomOnly)
        modifications += omittedMods(ctx)
        val original = originalDay(templateWeek, day.mapped)
        if (original != null) modifications += dayMods(ctx, original)
    }
    val sequenced = modifications.mapIndexed { i, m -> m.copy(seq = i + 1) }
    return SlotMapResult(week, days, sequenced, preHeavyRecovery(week, days))
}

private fun dateOf(
    weekday: ScheduleDay,
    options: SlotMapOptions,
): LocalDate? =
    options.weekStartDate?.plusDays(Math.floorMod(weekday.ordinal - options.weekStart.ordinal, DAYS_IN_WEEK).toLong())

/** Sablonski dan koji je slot dobio, pre izmena mapiranja (po broju dana i ulozi). */
private fun originalDay(
    templateWeek: TemplateWeek,
    mapped: MappedDay,
): TemplateDay? {
    val final = mapped.templateDay ?: return null
    return templateWeek.days.first { it.day == final.day && it.role == final.role }
}

private class DayContext(
    val config: RuleConfig,
    val weekIndex: Int,
    val day: SlotDay,
    val elbowEmomOnly: Boolean,
) {
    fun ref(
        blockIndex: Int? = null,
        itemIndex: Int? = null,
    ): ItemRef = ItemRef(date = day.date, weekIndex = weekIndex, blockIndex = blockIndex, itemIndex = itemIndex)

    fun mod(
        reason: ReasonCode,
        key: String,
        scope: Scope,
        action: AdjustmentAction,
        target: ItemRef,
        before: Dose? = null,
        after: Dose? = null,
        args: Map<String, String> = emptyMap(),
    ): Modification =
        Modification(
            seq = 0,
            stage = PipelineStage.SLOT,
            reason = reason,
            source = RuleRef(config.id, key),
            target = target,
            before = before,
            after = after,
            scope = scope,
            requiresConfirmation = false,
            action = action,
            args = args,
        )
}

// ---------------------------------------------------------------------------
// slot_omitted
// ---------------------------------------------------------------------------

private fun omittedMods(ctx: DayContext): List<Modification> {
    val omitted = ctx.day.mapped.omitted
    // Kad lakat pravilo slota 3 odbaci i dodeljeni dan, on je poslednji u listi izostavljenih.
    val droppedByElbow = ctx.day.mapped.restReason == RestReason.LAKAT_SLOT3
    return omitted.mapIndexed { i, o: OmittedDay ->
        val elbow = droppedByElbow && i == omitted.lastIndex
        ctx.mod(
            reason = ReasonCode.SLOT_OMITTED,
            key = if (elbow) KEY_EMOM_ONLY else KEY_OMITTED,
            scope = Scope.WEEK,
            action = AdjustmentAction.SKIP_SESSION,
            target = ctx.ref(),
            args =
                mapOf(
                    "templateDay" to o.templateDay.toString(),
                    "title" to o.title,
                    "slot" to o.slot.toString(),
                    "role" to o.role.code,
                    "weekday" to o.weekday.code,
                    "cause" to if (elbow) "elbow_slot3" else "schedule",
                ),
        )
    }
}

// ---------------------------------------------------------------------------
// slot_deheavy, slot_emom_only, slot_heavy_cap
// ---------------------------------------------------------------------------

private fun dayMods(
    ctx: DayContext,
    original: TemplateDay,
): List<Modification> {
    val mapped = ctx.day.mapped
    val final = checkNotNull(mapped.templateDay)
    val deHeavied = if (mapped.caps.heavyCap) deHeavyDay(original) else original
    val keep = deHeavied.blocks.indices.filter { i -> emomResult(deHeavied, i, mapped) != null }
    val finalIndex = keep.withIndex().associate { (finalPos, origPos) -> origPos to finalPos }
    return deHeavyMods(ctx, original, deHeavied, finalIndex) +
        emomMods(ctx, deHeavied, finalIndex, mapped) +
        capMods(ctx, final, mapped.caps)
}

/** Rezultat `emomOnlyDay` za jedan blok (`null` = blok otpada); bez lakat pravila blok ostaje isti. */
private fun emomResult(
    day: TemplateDay,
    index: Int,
    mapped: MappedDay,
): BlockSpec? =
    if (mapped.minEmomIntervalSec == null) {
        day.blocks[index]
    } else {
        emomOnlyDay(day.copy(blocks = listOf(day.blocks[index]))).blocks.firstOrNull()
    }

private fun deHeavyMods(
    ctx: DayContext,
    original: TemplateDay,
    deHeavied: TemplateDay,
    finalIndex: Map<Int, Int>,
): List<Modification> =
    original.blocks.indices.mapNotNull { i ->
        val before = original.blocks[i]
        val after = deHeavied.blocks[i]
        if (before == after) return@mapNotNull null
        val kind = (after.meta?.get(DE_HEAVY_KEY) as? JsonPrimitive)?.contentOrNull
        ctx.mod(
            reason = ReasonCode.SLOT_DEHEAVY,
            key = KEY_DE_HEAVY,
            scope = Scope.SESSION,
            action = AdjustmentAction.REDUCE_PCT,
            target = ctx.ref(blockIndex = finalIndex[i]),
            before = doseOf(before),
            after = doseOf(after),
            args =
                buildMap {
                    put(
                        "slot",
                        ctx.day.mapped.slot
                            .toString(),
                    )
                    put("templateBlock", i.toString())
                    put("from", before.blockKind.code)
                    if (kind != null) put("kind", kind)
                },
        )
    }

private fun emomMods(
    ctx: DayContext,
    deHeavied: TemplateDay,
    finalIndex: Map<Int, Int>,
    mapped: MappedDay,
): List<Modification> {
    if (mapped.minEmomIntervalSec == null) return emptyList()
    return deHeavied.blocks.indices.mapNotNull { i ->
        val before = deHeavied.blocks[i]
        val after = emomResult(deHeavied, i, mapped)
        if (after == before) return@mapNotNull null
        val removed = after == null
        ctx.mod(
            reason = ReasonCode.SLOT_EMOM_ONLY,
            key = KEY_EMOM_ONLY,
            scope = Scope.SESSION,
            action = if (removed) AdjustmentAction.REMOVE_BLOCK else AdjustmentAction.SUBSTITUTE,
            target = ctx.ref(blockIndex = finalIndex[i]),
            before = doseOf(before),
            after = after?.let(::doseOf)?.copy(durationSec = ELBOW_MIN_EMOM_SEC),
            args =
                mapOf(
                    "slot" to mapped.slot.toString(),
                    "templateBlock" to i.toString(),
                    "from" to before.blockKind.code,
                    "intervalSec" to ELBOW_MIN_EMOM_SEC.toString(),
                ),
        )
    }
}

/** Stavke bloka koje plafon moze da dotakne; back-off serije top + back-off bloka dolaze posle top serije. */
private fun capItems(spec: BlockSpec): List<ItemSpec> =
    if (spec is BlockSpec.TopBackoff) {
        val base = spec.backoffBase ?: spec.top.base
        listOf(spec.top) + spec.backoff.map { pct -> ItemSpec(exercise = spec.top.exercise, base = base, pct = pct) }
    } else {
        blockItems(spec)
    }

private fun capMods(
    ctx: DayContext,
    final: TemplateDay,
    caps: SlotCaps,
): List<Modification> {
    val cap = slotModifiers(caps).capPct ?: return emptyList()
    val heavyOnly = slotModifiers(SlotCaps(heavyCap = caps.heavyCap, preHeavy = false)).capPct
    return final.blocks.flatMapIndexed { bi, spec ->
        capItems(spec).mapIndexedNotNull { ii, item ->
            val planned = item.pct ?: return@mapIndexedNotNull null
            val query =
                PctQuery(spec.blockKind, item.exercise, getExercise(item.exercise).pattern, baseOf(item), planned)
            val capped = cap(query)
            if (capped >= planned) return@mapIndexedNotNull null
            val byHeavy = heavyOnly != null && heavyOnly(query) <= capped
            ctx.mod(
                reason = ReasonCode.SLOT_HEAVY_CAP,
                key = if (byHeavy) KEY_HEAVY_CAP else KEY_PRE_HEAVY_CAP,
                scope = Scope.SESSION,
                action = AdjustmentAction.REDUCE_PCT,
                target = ctx.ref(blockIndex = bi, itemIndex = ii),
                before = Dose(pct = planned, exercise = item.exercise),
                after = Dose(pct = capped, exercise = item.exercise),
                args =
                    mapOf(
                        "kind" to if (byHeavy) KIND_HEAVY_GRIP else KIND_PRE_HEAVY,
                        "capPct" to SLOT_CAP_PCT.toString(),
                    ),
            )
        }
    }
}

/** Sazetak doze bloka za `before` / `after`: serije (ako ih blok ima), procenat prve stavke i njena vezba. */
private fun doseOf(spec: BlockSpec): Dose {
    val first = blockItems(spec).firstOrNull()
    val sets =
        when (spec) {
            is BlockSpec.Ravne -> spec.sets
            is BlockSpec.Superset -> spec.sets
            is BlockSpec.Kompleks -> spec.sets
            is BlockSpec.Emom -> spec.rounds
            is BlockSpec.TopBackoff -> 1 + spec.backoff.size
            is BlockSpec.Myo -> spec.pcts.size
            is BlockSpec.Penalty -> spec.sets
            else -> null
        }
    val pct =
        if (spec is BlockSpec.Myo) {
            spec.pcts.firstOrNull()
        } else {
            first?.let { it.pct ?: if (it.max == true) 1.0 else null }
        }
    return Dose(sets = sets, pct = pct, exercise = first?.exercise)
}

// ---------------------------------------------------------------------------
// Oporavak pred-teskog slota (ulaz budzeta, T041)
// ---------------------------------------------------------------------------

private fun preHeavyRecovery(
    week: MappedWeek,
    days: List<SlotDay>,
): PreHeavyRecovery? {
    val preHeavy = week.order.preHeavy ?: return null
    val day = days.first { it.weekday == preHeavy }
    val anchor = days.first { it.weekday == week.order.anchor }
    val blocks =
        day.mapped.templateDay
            ?.blocks
            .orEmpty()
    val between = Math.floorMod(anchor.weekday.ordinal - preHeavy.ordinal, DAYS_IN_WEEK) - 1
    return PreHeavyRecovery(
        day = preHeavy,
        role = day.role,
        templateDay = day.mapped.templateDay?.day,
        nextAnchorDay = anchor.weekday,
        nextAnchorRole = anchor.role,
        daysBetween = between,
        emomBlocks = blocks.count { it is BlockSpec.Emom },
        pullBlocks = blocks.count { b -> capItems(b).any { getExercise(it.exercise).pattern == Pattern.VUCA } },
        pullCapPct = SLOT_CAP_PCT,
    )
}
