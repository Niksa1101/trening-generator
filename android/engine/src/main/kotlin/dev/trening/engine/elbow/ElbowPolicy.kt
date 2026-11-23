package dev.trening.engine.elbow

import dev.trening.engine.calendar.addDays
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.formula.jsRound
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DEFAULT_START_PHASES
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ElbowPhases
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.HoldCode
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.PhaseHistoryEntry
import dev.trening.engine.model.RestKind
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import dev.trening.engine.model.blockKind
import dev.trening.engine.model.with
import dev.trening.engine.rest.RestQuery
import dev.trening.engine.rest.resolveRest
import dev.trening.engine.schedule.ELBOW_MIN_EMOM_SEC
import dev.trening.engine.schedule.deHeavyBlock
import dev.trening.engine.templates.blockItems
import dev.trening.engine.templates.withoutAZBlock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// Lakat politika (PRD F7, Sistem 13; D37-engine): spaja projekciju faza, tabele 13.2/13.6, zabrane, zamene 13.5/13.6,
// modifikatore 13.3 i kontrolu volumena (tolerisano, rast <= 15%). Port `elbow/policy.ts`.
// Politika ima stanje (volumen prethodne trening nedelje po slotu), zato fabrika pravi novu za svako generisanje, a
// generator poziva dane hronoloski. Ugovor (`ElbowPolicy`, konteksti) je u `ElbowPolicyContracts.kt`.

/** Lakat deload (F7.10): L1 modifikatori, nikad teze od trenutne faze. */
val ELBOW_DELOAD_PHASE: ElbowPhase = ElbowPhase.L1

/** Sistem 13.7: u L0-L2 slot 3 je samo EMOM >= 60s. */
val EMOM_ONLY_UNTIL: ElbowPhase = ElbowPhase.L2

/** Najteza top serija dozvoljena u L3 (Sistem 13.2: zabranjene top serije >= 90%). */
const val L3_TOP_LIMIT: Double = 0.9

/** L0-L1: minimalna pauza na vuci postaje "Do 60s" (pa x faktor pauze). */
const val PULL_MIN_REST_SEC: Int = 60

private fun minElbow(
    a: ElbowPhase,
    b: ElbowPhase,
): ElbowPhase = if (elbowIndex(a) <= elbowIndex(b)) a else b

private fun JsonObject?.orEmpty(): JsonObject = this ?: JsonObject(emptyMap())

private fun BlockSpec.withMeta(
    key: String,
    value: JsonElement,
): JsonObject = meta.orEmpty().with(key, value)

// ---------------------------------------------------------------------------
// Zabrane (transformDay)
// ---------------------------------------------------------------------------

private fun topPct(spec: BlockSpec.TopBackoff): Double = if (spec.top.max == true) 1.0 else spec.top.pct ?: 0.0

/** Top serija -> prva serija je prvi back-off (isti broj serija, ista baza kao back-off). */
private fun withoutTop(spec: BlockSpec.TopBackoff): BlockSpec {
    if (spec.backoff.isEmpty()) return spec
    val base = spec.backoffBase ?: getExercise(spec.top.exercise).defaultBase
    val top = spec.top.copy(pct = spec.backoff[0], max = null, base = base ?: spec.top.base)
    return spec.copy(
        top = top,
        label = spec.label ?: "Ravne serije (bez top serije)",
        meta = spec.withMeta("elbowNoTop", JsonPrimitive(true)),
    )
}

/** Zabrane L faze za jedan blok (Sistem 13.2); `null` = blok otpada. */
fun prohibitBlock(
    spec: BlockSpec,
    l: ElbowPhaseParams,
    elbowWeek: Int,
): BlockSpec? {
    val f = l.forbidden
    var out: BlockSpec = spec
    if (f.az && !azAllowed(l.phase, elbowWeek)) out = withoutAZBlock(out) ?: return null
    if (out is BlockSpec.Myo) {
        if (f.myo) out = deHeavyBlock(out)
    } else if (f.max) {
        // MAX, lestvica do otkaza i penalty serije (rad iznad maxa, D69-engine) -> 70%.
        out = deHeavyBlock(out)
    }
    if (out is BlockSpec.ThBh && out.hold == HoldCode.BH && f.bottomHold) {
        out = out.copy(hold = HoldCode.TH, meta = out.withMeta("elbowHoldFrom", JsonPrimitive("BH")))
    }
    if (out is BlockSpec.TopBackoff &&
        (f.top == TopBan.SVE || (f.top == TopBan.OD_90 && topPct(out) >= L3_TOP_LIMIT))
    ) {
        out = withoutTop(out)
    }
    return out
}

/** Pauza i meta bloka koji ima pauzu; `null` kad blok nema `rest` (u TS `"rest" in spec`). */
private fun BlockSpec.restOrNull(): RestSpec? =
    when (this) {
        is BlockSpec.Ravne -> rest
        is BlockSpec.TopBackoff -> rest
        is BlockSpec.Superset -> rest
        is BlockSpec.Kompleks -> rest
        is BlockSpec.Silazne -> rest
        is BlockSpec.PiramidaSilazna -> rest
        is BlockSpec.PiramidaPuna -> rest
        is BlockSpec.Lestvica -> rest
        is BlockSpec.Tempo -> rest
        is BlockSpec.Myo -> rest
        is BlockSpec.Jr -> rest
        is BlockSpec.Ladder -> rest
        is BlockSpec.Kruzni -> rest
        is BlockSpec.Abs -> rest
        is BlockSpec.Hiit -> rest
        is BlockSpec.ThBh -> rest
        is BlockSpec.Penalty -> rest
        // Talas ima drugaciju pauzu (po ponavljanju); EMOM, active rest, tekst i test je nemaju.
        is BlockSpec.Talas, is BlockSpec.Emom, is BlockSpec.ActiveRest, is BlockSpec.Tekst, is BlockSpec.Test -> null
    }

private fun BlockSpec.withRest(
    rest: RestSpec,
    meta: JsonObject,
): BlockSpec =
    when (this) {
        is BlockSpec.Ravne -> copy(rest = rest, meta = meta)
        is BlockSpec.TopBackoff -> copy(rest = rest, meta = meta)
        is BlockSpec.Superset -> copy(rest = rest, meta = meta)
        is BlockSpec.Kompleks -> copy(rest = rest, meta = meta)
        is BlockSpec.Silazne -> copy(rest = rest, meta = meta)
        is BlockSpec.PiramidaSilazna -> copy(rest = rest, meta = meta)
        is BlockSpec.PiramidaPuna -> copy(rest = rest, meta = meta)
        is BlockSpec.Lestvica -> copy(rest = rest, meta = meta)
        is BlockSpec.Tempo -> copy(rest = rest, meta = meta)
        is BlockSpec.Myo -> copy(rest = rest, meta = meta)
        is BlockSpec.Jr -> copy(rest = rest, meta = meta)
        is BlockSpec.Ladder -> copy(rest = rest, meta = meta)
        is BlockSpec.Kruzni -> copy(rest = rest, meta = meta)
        is BlockSpec.Abs -> copy(rest = rest, meta = meta)
        is BlockSpec.Hiit -> copy(rest = rest, meta = meta)
        is BlockSpec.ThBh -> copy(rest = rest, meta = meta)
        is BlockSpec.Penalty -> copy(rest = rest, meta = meta)
        is BlockSpec.Talas, is BlockSpec.Emom, is BlockSpec.ActiveRest, is BlockSpec.Tekst, is BlockSpec.Test -> this
    }

/**
 * L0-L1: minimalna pauza u bloku sa vucom -> "Do 60s". Blok bez zadate pauze (opcioni `rest`: myo, kruzni, ABS, HIIT)
 * ostaje isti, kao u TS-u gde se proverava prisustvo kljuca.
 */
fun noMinimalPullRest(
    spec: BlockSpec,
    template: TemplateId? = null,
): BlockSpec {
    val rest = spec.restOrNull() ?: return spec
    val exercises = blockItems(spec).map { it.exercise }
    if (exercises.none { getExercise(it).pattern == Pattern.VUCA }) return spec
    if (rest !is RestSpec.Minimalna && rest !is RestSpec.Auto) return spec
    val resolved = resolveRest(rest, RestQuery(blockKind = spec.blockKind, template = template, exercises = exercises))
    if (resolved.kind != RestKind.MINIMALNA) return spec
    return spec.withRest(RestSpec.Do(PULL_MIN_REST_SEC), spec.withMeta("restFrom", JsonPrimitive("minimalna")))
}

// ---------------------------------------------------------------------------
// Politika
// ---------------------------------------------------------------------------

private class PhaseState(
    val elbow: ElbowPhase,
    val elbowWeek: Int,
    val dips: DipsPhase,
    val dipsWeek: Int,
)

private fun round2(x: Double): Double = jsRound(x * 100) / 100

internal fun ElbowPolicy.projectedEnvironment(
    date: String,
    phases: ElbowPhases,
): ElbowModifierEnv? = (this as? LegacyElbowPolicy)?.environment(date, phases)

private class LegacyElbowPolicy(
    private val input: ElbowPolicyInput,
    private val history: List<PhaseHistoryEntry>,
) : ElbowPolicy {
    private val start: ElbowPhases = input.startPhases ?: DEFAULT_START_PHASES
    private val projection: ProjectionInput? =
        trainingStartOf(input)?.let { trainingStart ->
            ProjectionInput(start = start, trainingStart = trainingStart, history = history, calendar = input.calendar)
        }

    // Rast <= 15%: volumen po slotu poslednje zavrsene trening nedelje.
    private var weekIndex: Int = -1
    private var weekKind: WeekKind? = null
    private var current: MutableMap<String, VolumeMap> = linkedMapOf()
    private var reference: Map<String, VolumeMap>? = null

    override val enabled: Boolean = true

    private fun project(date: String): PhaseState {
        val pin = projection
        if (pin == null) {
            val p = phasesAt(start, history, date)
            return PhaseState(p.elbow, 0, p.dips, 0)
        }
        val p = projectPhases(pin, date)
        return PhaseState(p.elbow.phase, p.elbow.weekInPhase, p.dips.phase, p.dips.weekInPhase)
    }

    private fun envOf(ctx: ElbowDayContext): ElbowModifierEnv = environment(ctx.date, ctx.phases)

    fun environment(
        date: String,
        phases: ElbowPhases,
    ): ElbowModifierEnv {
        val p = project(date)
        return ElbowModifierEnv(
            elbow = phases.elbow,
            elbowWeek = if (p.elbow == phases.elbow) p.elbowWeek else 0,
            dips = phases.dips,
            dipsWeek = if (p.dips == phases.dips) p.dipsWeek else 0,
            maxes = input.maxes,
            tolerated = input.tolerated,
        )
    }

    private fun roll(ctx: ElbowDayContext) {
        if (ctx.weekIndex == weekIndex) return
        if (weekKind == WeekKind.TRENING && current.isNotEmpty()) reference = current
        current = linkedMapOf()
        weekIndex = ctx.weekIndex
        weekKind = ctx.weekKind
    }

    override fun phasesFor(
        week: ElbowWeekContext,
        date: String,
    ): ElbowPhases {
        val p = project(date)
        return ElbowPhases(
            elbow = if (week.weekKind == WeekKind.LAKAT_DELOAD) minElbow(p.elbow, ELBOW_DELOAD_PHASE) else p.elbow,
            dips = p.dips,
        )
    }

    override fun scheduleOptions(
        week: ElbowWeekContext,
        phases: ElbowPhases?,
    ): ElbowScheduleOptions =
        if (phases != null && elbowIndex(phases.elbow) <= elbowIndex(EMOM_ONLY_UNTIL)) {
            ElbowScheduleOptions(elbowSlot3EmomOnly = true)
        } else {
            ElbowScheduleOptions()
        }

    override fun transformDay(
        day: TemplateDay,
        ctx: ElbowDayContext,
    ): TemplateDay {
        val env = envOf(ctx)
        val l = elbowParams(env.elbow)
        val substitution = SubstitutionContext(env.elbow, env.dips, env.dipsWeek, env.maxes)
        val blocks = mutableListOf<BlockSpec>()
        for (b in day.blocks) {
            val p = prohibitBlock(b, l, env.elbowWeek) ?: continue
            var s = substituteBlock(p, substitution)
            if (l.forbidden.minRestOnPull) s = noMinimalPullRest(s, ctx.template)
            blocks += s
        }
        return day.copy(heavyGrip = false, blocks = blocks)
    }

    override fun modifiers(ctx: ElbowDayContext): PartialModifiers = elbowBlockModifiers(envOf(ctx), null)

    override fun minEmomIntervalSec(ctx: ElbowDayContext): Int? =
        if (elbowParams(ctx.phases.elbow).forbidden.emomUnder60) ELBOW_MIN_EMOM_SEC else null

    override fun expandDay(
        ctx: ElbowDayContext,
        specs: List<BlockSpec>,
        expand: DayExpander,
    ): List<GeneratedBlock> {
        roll(ctx)
        val env = envOf(ctx)
        val nominal = specs.map { blockVolumeFactor(env.elbow, it) }
        val slot = "${ctx.role.code}${ctx.slot}"
        val limits = linkedMapOf<ExerciseCode, Double>()
        val ref = reference?.get(slot)
        if (ref != null && (ctx.weekKind == WeekKind.TRENING || ctx.weekKind == WeekKind.LAKAT_DELOAD)) {
            for ((e, v) in ref) if (v > 0) limits[e] = v * (1 + MAX_WEEKLY_GROWTH)
        }
        val floors = linkedMapOf<ExerciseCode, Double>()
        for (t in env.tolerated.orEmpty()) {
            val total = t.totalPerSession
            if (total != null && total != 0) floors[t.exercise] = total.toDouble()
        }
        val res =
            controlVolume(
                VolumeControl(
                    nominal = nominal,
                    expand = { f -> expand { pos, _ -> elbowBlockModifiers(env, f.getOrNull(pos) ?: 1.0) } },
                    limits = limits,
                    floors = floors,
                    adjustable = specs.map(::volumeAdjustable),
                ),
            )
        val blocks =
            res.blocks.mapIndexed { i, b ->
                val limited = res.limitedBy[i]
                if (nominal[i] < 1 || limited != null) {
                    val volume =
                        linkedMapOf<String, JsonElement>(
                            "factor" to JsonPrimitive(round2(res.factors[i])),
                            "nominal" to JsonPrimitive(round2(nominal[i])),
                        )
                    if (limited != null) volume["limitedBy"] = JsonPrimitive(limited.code)
                    b.copy(meta = b.meta.with("elbowVolume", JsonObject(volume)))
                } else {
                    b
                }
            }
        if (ctx.weekKind == WeekKind.TRENING) current[slot] = dayVolumes(blocks, ::isGrowthTracked)
        return blocks
    }
}

/** Sidro pocetnih faza: prvi dan prve trening nedelje (iz ulaza, iz kalendara ili 7 dana posle test nedelje). */
private fun trainingStartOf(input: ElbowPolicyInput): String? {
    input.trainingStart?.let { return it }
    val calendar = input.calendar.orEmpty()
    calendar.firstOrNull { it.weekKind != WeekKind.TEST }?.let { return it.weekStart }
    return calendar.firstOrNull()?.let { addDays(it.weekStart, 7) }
}

/** Prava lakat politika (PRD F7). Van lakat rezima: [NO_ELBOW_POLICY]. */
fun elbowPolicyFactory(
    input: ElbowPolicyInput,
    history: List<PhaseHistoryEntry>,
): ElbowPolicy = if (input.elbowMode) LegacyElbowPolicy(input, history) else NO_ELBOW_POLICY

/** Fabrika koju generator koristi kad pozivalac ne prosledi svoju. */
val defaultElbowPolicyFactory: ElbowPolicyFactory = ::elbowPolicyFactory

/**
 * Osnovna lakat politika (bez pravila 13.2-13.6): faze = pocetne + potvrdjena istorija, lakat deload = `min(faza, L1)`,
 * modifikatori identitet. Za testove i poredjenje sa pravom politikom.
 */
fun basicElbowPolicy(
    input: ElbowPolicyInput,
    history: List<PhaseHistoryEntry>,
): ElbowPolicy {
    if (!input.elbowMode) return NO_ELBOW_POLICY
    val start = input.startPhases ?: DEFAULT_START_PHASES
    return object : ElbowPolicy {
        override val enabled: Boolean = true

        override fun phasesFor(
            week: ElbowWeekContext,
            date: String,
        ): ElbowPhases {
            val p = phasesAt(start, history, date)
            return ElbowPhases(
                elbow = if (week.weekKind == WeekKind.LAKAT_DELOAD) minElbow(p.elbow, ElbowPhase.L1) else p.elbow,
                dips = p.dips,
            )
        }

        override fun scheduleOptions(
            week: ElbowWeekContext,
            phases: ElbowPhases?,
        ): ElbowScheduleOptions = ElbowScheduleOptions()

        override fun transformDay(
            day: TemplateDay,
            ctx: ElbowDayContext,
        ): TemplateDay = day

        override fun modifiers(ctx: ElbowDayContext): PartialModifiers = PartialModifiers.NONE

        override fun minEmomIntervalSec(ctx: ElbowDayContext): Int? = null
    }
}
