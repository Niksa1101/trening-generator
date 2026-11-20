package dev.trening.engine.week

import dev.trening.engine.model.AdjustmentAction
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.DayRole
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PipelineStage
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleDay.CET
import dev.trening.engine.model.ScheduleDay.NED
import dev.trening.engine.model.ScheduleDay.PET
import dev.trening.engine.model.ScheduleDay.PON
import dev.trening.engine.model.ScheduleDay.SRE
import dev.trening.engine.model.ScheduleDay.SUB
import dev.trening.engine.model.ScheduleDay.UTO
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.Scope
import dev.trening.engine.model.TemplateDay
import dev.trening.engine.model.TemplateWeek
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TrainingDayRole
import dev.trening.engine.model.fromCode
import dev.trening.engine.rules.RuleConfigs
import dev.trening.engine.schedule.RestReason
import dev.trening.engine.schedule.SlotCaps
import dev.trening.engine.testing.Fixtures
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** Korak 4 (T029): uloge dana, `Modification` zapisi i oporavak pred-teskog slota nad `mapWeek` ulazima. */
class SlotMapperTest {
    private val config = RuleConfigs.V1
    private val up = ScheduleSlot.UPPER
    private val legs = ScheduleSlot.NOGE
    private val rest = ScheduleSlot.ODMOR

    private fun sched(vararg slots: ScheduleSlot): Schedule = ScheduleDay.entries.zip(slots.toList()).toMap()

    private val default = sched(up, legs, rest, up, legs, up, rest)
    private val fourUpper = sched(up, legs, up, rest, up, legs, up)
    private val twoUpper = sched(up, rest, legs, rest, up, rest, rest)
    private val oneLeg = sched(up, legs, up, rest, up, rest, up)

    private fun decode(e: JsonElement): List<TemplateWeek> =
        EngineJson.decodeFromJsonElement(ListSerializer(TemplateWeek.serializer()), e)

    private fun week(
        template: String,
        index: Int,
    ): TemplateWeek =
        decode(Fixtures.jsonObject("parity/templates/$template.json").getValue("weeks")).first { it.index == index }

    private fun SlotMapResult.day(weekday: ScheduleDay): SlotDay = days.first { it.weekday == weekday }

    private fun SlotMapResult.mods(reason: ReasonCode): List<Modification> =
        modifications.filter { it.reason == reason }

    // -------------------------------------------------------------------------------------------
    // Uloge dana
    // -------------------------------------------------------------------------------------------

    @Test
    fun `podrazumevani raspored dobija uloge iz F15_1`() {
        val r = mapSlots(week("zimski", 2), default, 2, config)
        val roles = r.days.associate { it.weekday to it.role }
        assertEquals(
            mapOf(
                PON to TrainingDayRole.PERFORMANCE,
                UTO to TrainingDayRole.STRENGTH_CONTROL,
                SRE to TrainingDayRole.REST,
                CET to TrainingDayRole.VOLUME_HYPERTROPHY,
                PET to TrainingDayRole.VOLUME_ENDURANCE,
                SUB to TrainingDayRole.DENSITY_TECHNIQUE,
                NED to TrainingDayRole.REST,
            ),
            roles,
        )
    }

    @Test
    fun `2 upper dana su performance i volume_hypertrophy, jedan dan nogu je strength_control`() {
        val r = mapSlots(week("zimski", 2), twoUpper, 1, config)
        assertEquals(TrainingDayRole.PERFORMANCE, r.day(PON).role)
        assertEquals(TrainingDayRole.VOLUME_HYPERTROPHY, r.day(PET).role)
        assertEquals(TrainingDayRole.STRENGTH_CONTROL, r.day(SRE).role)
        assertEquals(3, r.days.count { it.role != TrainingDayRole.REST })
    }

    @Test
    fun `4 upper dana i jedan dan nogu`() {
        val r = mapSlots(week("letnji", 2), oneLeg, 1, config)
        val upper =
            r.week.order.upper
                .map { r.day(it).role }
        assertEquals(
            listOf(
                TrainingDayRole.PERFORMANCE,
                TrainingDayRole.VOLUME_HYPERTROPHY,
                TrainingDayRole.DENSITY_TECHNIQUE,
                TrainingDayRole.VOLUME_HYPERTROPHY,
            ),
            upper,
        )
        assertEquals(TrainingDayRole.STRENGTH_CONTROL, r.day(UTO).role)
        assertEquals(TrainingDayRole.REST, r.day(CET).role)
    }

    @Test
    fun `dayRoleOf ogranicava slot na poslednju definisanu ulogu`() {
        assertEquals(TrainingDayRole.VOLUME_HYPERTROPHY, dayRoleOf(DayRole.UPPER, 9))
        assertEquals(TrainingDayRole.VOLUME_ENDURANCE, dayRoleOf(DayRole.NOGE, 5))
        assertEquals(TrainingDayRole.PERFORMANCE, dayRoleOf(DayRole.UPPER, 0))
    }

    @Test
    fun `visak slotova je rest bez izmena`() {
        val r = mapSlots(week("beast", 2), fourUpper, 1, config)
        val spare = r.day(r.week.order.upper[3])
        assertEquals(RestReason.VISAK_SLOTOVA, spare.mapped.restReason)
        assertEquals(TrainingDayRole.REST, spare.role)
        assertTrue(r.modifications.none { it.target.blockIndex != null && it.args["slot"] == "4" })
        assertTrue(r.week.omitted.isEmpty() && r.mods(ReasonCode.SLOT_OMITTED).isEmpty())
    }

    // -------------------------------------------------------------------------------------------
    // Slot 2: konflikt najtezeg hvata
    // -------------------------------------------------------------------------------------------

    @Test
    fun `Zimski dan 4 (myo) na slotu 2 postaje ravne 70-60-50 sa slot_deheavy zapisom`() {
        val r = mapSlots(week("zimski", 4), default, 3, config)
        val thu = r.day(CET)
        assertEquals(TrainingDayRole.VOLUME_HYPERTROPHY, thu.role)
        val top = checkNotNull(thu.mapped.templateDay).blocks[0] as BlockSpec.TopBackoff
        assertEquals(0.7, top.top.pct)
        assertEquals(listOf(0.6, 0.5), top.backoff)
        val dh = r.mods(ReasonCode.SLOT_DEHEAVY).single()
        assertEquals(PipelineStage.SLOT, dh.stage)
        assertEquals(config.id, dh.source.ruleConfigId)
        assertEquals(AdjustmentAction.REDUCE_PCT, dh.action)
        assertEquals(Scope.SESSION, dh.scope)
        assertEquals(0, dh.target.blockIndex)
        assertEquals(3, dh.after?.sets)
        assertEquals(0.7, dh.after?.pct)
        assertEquals(ExerciseCode.ZGIB, dh.after?.exercise)
        assertEquals("myo", dh.args["kind"])
        assertEquals("myo", dh.args["from"])
        assertEquals("2", dh.args["slot"])
        assertNotNull(dh.before?.pct)
        assertTrue(r.mods(ReasonCode.SLOT_HEAVY_CAP).isEmpty()) // cet nije pred-teski, 70% < 80%
    }

    @Test
    fun `Zimski MAXXING, penalty na slotu 2 postaje ravne 70 posto Zs`() {
        for ((idx, wi) in listOf(6 to 5, 7 to 6)) {
            val r = mapSlots(week("zimski", idx), default, wi, config)
            val ravne = checkNotNull(r.day(CET).mapped.templateDay).blocks[0] as BlockSpec.Ravne
            assertEquals(0.7, ravne.item.pct)
            val dh = r.mods(ReasonCode.SLOT_DEHEAVY).single()
            assertEquals("penalty", dh.args["kind"])
            assertEquals("penalty", dh.args["from"])
            assertEquals(0.7, dh.after?.pct)
            assertEquals(ravne.sets, dh.after?.sets)
        }
    }

    @Test
    fun `Beast ned 2, AZ x MAX na pred-teskoj subboti, slot_deheavy i plafon vuce`() {
        val r = mapSlots(week("beast", 2), default, 1, config)
        val sat = r.day(SUB)
        assertEquals(SlotCaps(heavyCap = true, preHeavy = true), sat.mapped.caps)
        val dh = r.mods(ReasonCode.SLOT_DEHEAVY)
        assertEquals(listOf("max"), dh.map { it.args["kind"] })
        assertEquals(1.0, dh.single().before?.pct) // x MAX
        assertEquals(0.7, dh.single().after?.pct)
        val caps = r.mods(ReasonCode.SLOT_HEAVY_CAP)
        for (c in caps) {
            assertEquals(AdjustmentAction.REDUCE_PCT, c.action)
            assertEquals(0.75, c.after?.pct)
            assertTrue(checkNotNull(c.before?.pct) > 0.75)
            assertNotNull(c.target.itemIndex)
            assertNotNull(c.target.blockIndex)
        }
        assertTrue(caps.all { it.args["kind"] in setOf("pre_heavy", "heavy_grip") })
    }

    private fun ravne(
        exercise: ExerciseCode,
        pct: Double,
        base: TestCode? = null,
    ) = BlockSpec.Ravne(sets = 3, item = ItemSpec(exercise = exercise, base = base, pct = pct), rest = RestSpec.Auto)

    private fun upperDay(
        day: Int,
        vararg blocks: BlockSpec,
    ) = TemplateDay(
        role = DayRole.UPPER,
        priority = day,
        heavyGrip = false,
        day = day,
        title = "Dan $day",
        blocks = blocks.toList(),
    )

    @Test
    fun `plafon slota daje slot_heavy_cap samo kad stvarno smanjuje procenat`() {
        val topBackoff =
            BlockSpec.TopBackoff(
                top = ItemSpec(exercise = ExerciseCode.ZGIB, base = TestCode.Zs, pct = 0.85),
                backoff = listOf(0.8, 0.7),
                backoffBase = TestCode.Zs,
                rest = RestSpec.Auto,
            )
        val synthetic =
            TemplateWeek(
                index = 1,
                phase = "test",
                days =
                    listOf(
                        upperDay(1, ravne(ExerciseCode.ZGIB, 0.9, TestCode.Zs)),
                        upperDay(
                            2,
                            topBackoff,
                            ravne(ExerciseCode.APSOLUTNI_ZGIB, 0.8),
                            ravne(ExerciseCode.SKLEK, 0.9),
                        ),
                        upperDay(
                            3,
                            ravne(ExerciseCode.ZGIB, 0.9),
                            ravne(ExerciseCode.ZGIB, 0.6),
                            ravne(ExerciseCode.SKLEK, 0.9),
                        ),
                    ),
            )
        val start = LocalDate.of(2026, 11, 16)
        val r = mapSlots(synthetic, default, 1, config, SlotMapOptions(weekStartDate = start))
        val caps = r.mods(ReasonCode.SLOT_HEAVY_CAP)
        // slot 1 (pon): bez plafona; slot 2 (cet): top + back-off 80% + AZ; slot 3 (sub, pred-teski): samo vuca 90%
        assertEquals(
            listOf(
                Triple(start.plusDays(3), 0 to 0, "heavy_grip"),
                Triple(start.plusDays(3), 0 to 1, "heavy_grip"),
                Triple(start.plusDays(3), 1 to 0, "heavy_grip"),
                Triple(start.plusDays(5), 0 to 0, "pre_heavy"),
            ),
            caps.map {
                Triple(
                    it.target.date,
                    checkNotNull(it.target.blockIndex) to checkNotNull(it.target.itemIndex),
                    it.args["kind"],
                )
            },
        )
        assertEquals(listOf(0.85, 0.8, 0.8, 0.9), caps.map { it.before?.pct })
        assertTrue(caps.all { it.after?.pct == 0.75 && it.action == AdjustmentAction.REDUCE_PCT })
        assertEquals(
            listOf("slot.heavyGripCap", "slot.heavyGripCap", "slot.heavyGripCap", "slot.preHeavyPullCap"),
            caps.map { it.source.key },
        )
        assertEquals(ExerciseCode.APSOLUTNI_ZGIB, caps[2].after?.exercise)
    }

    @Test
    fun `slot 1 (pon) nema slot_deheavy, slot_emom_only ni slot_heavy_cap`() {
        val start = LocalDate.of(2026, 11, 16)
        val r = mapSlots(week("zimski", 6), default, 5, config, SlotMapOptions(weekStartDate = start))
        assertEquals(SlotCaps(heavyCap = false, preHeavy = false), r.day(PON).mapped.caps)
        assertTrue(r.modifications.none { it.reason != ReasonCode.SLOT_OMITTED && it.target.date == start })
    }

    // -------------------------------------------------------------------------------------------
    // slot_omitted
    // -------------------------------------------------------------------------------------------

    @Test
    fun `izostavljeni dan dobija slot_omitted na danu koji je dobio slot`() {
        val a = mapSlots(week("zimski", 6), default, 5, config)
        val b = mapSlots(week("zimski", 6), default, 6, config)
        for (r in listOf(a, b)) {
            val om = r.mods(ReasonCode.SLOT_OMITTED).single()
            val omitted = r.week.omitted.single()
            assertEquals(Scope.WEEK, om.scope)
            assertEquals(AdjustmentAction.SKIP_SESSION, om.action)
            assertEquals(omitted.templateDay.toString(), om.args["templateDay"])
            assertEquals("schedule", om.args["cause"])
            assertEquals(omitted.weekday.code, om.args["weekday"])
            assertNull(om.target.blockIndex)
        }
        // naizmenicno: jedna nedelja izostavlja jedan dan, druga drugi
        assertTrue(
            a.mods(ReasonCode.SLOT_OMITTED).single().args["templateDay"] !=
                b.mods(ReasonCode.SLOT_OMITTED).single().args["templateDay"],
        )
    }

    // -------------------------------------------------------------------------------------------
    // Svi parity ulazi
    // -------------------------------------------------------------------------------------------

    private data class Vector(
        val name: String,
        val template: String,
        val source: String,
        val index: Int,
        val schedule: Schedule,
        val weekIndex: Int,
        val options: SlotMapOptions,
    )

    private fun vectors(): List<Vector> {
        val root = Fixtures.jsonObject("parity/schedule.json")
        return root
            .getValue("sections")
            .jsonObject
            .getValue("mapWeek")
            .jsonArray
            .map { it.jsonObject }
            .filter { it["error"] == null }
            .map { case ->
                val i = case.getValue("input").jsonObject
                val o = i.getValue("options").jsonObject
                Vector(
                    name = case.getValue("name").jsonPrimitive.content,
                    template = i.getValue("template").jsonPrimitive.content,
                    source = i.getValue("source").jsonPrimitive.content,
                    index = i.getValue("templateWeek").jsonPrimitive.int,
                    schedule = scheduleOf(i.getValue("schedule")),
                    weekIndex = i.getValue("weekIndex").jsonPrimitive.int,
                    options =
                        SlotMapOptions(
                            weekStart =
                                o["weekStart"]?.let { checkNotNull(fromCode<ScheduleDay>(it.jsonPrimitive.content)) }
                                    ?: PON,
                            elbowSlot3EmomOnly = o["elbowSlot3EmomOnly"]?.jsonPrimitive?.content == "true",
                        ),
                )
            }
    }

    private fun scheduleOf(e: JsonElement): Schedule =
        e.jsonObject.entries
            .mapNotNull { (k, v) ->
                val day = fromCode<ScheduleDay>(k)
                val slot = fromCode<ScheduleSlot>(v.jsonPrimitive.content)
                if (day != null && slot != null) day to slot else null
            }.toMap()

    private fun weeksOf(v: Vector): List<TemplateWeek> {
        val file = Fixtures.jsonObject("parity/templates/${if (v.source == "deload") "deload" else v.template}.json")
        val e: JsonElement =
            when (v.source) {
                "deload" ->
                    file
                        .getValue("byTemplate")
                        .jsonObject
                        .getValue(v.template)
                        .jsonObject
                        .getValue("weeks")
                "bezAZ" -> file.getValue("weeksWithoutAZ")
                else -> file.getValue("weeks")
            }
        return decode(e)
    }

    private fun run(v: Vector): SlotMapResult =
        mapSlots(weeksOf(v).first { it.index == v.index }, v.schedule, v.weekIndex, config, v.options)

    @Test
    fun `izostavljeni blokovi se nikad ne pojavljuju na drugom danu (svi parity ulazi)`() {
        val all = vectors()
        assertTrue(all.size > 200)
        var withOmitted = 0
        for (v in all) {
            val r = run(v)
            val placed = r.days.mapNotNull { it.mapped.templateDay }
            assertEquals(placed.map { it.day }.distinct().size, placed.size, v.name) // nijedan dan dva puta
            for (o in r.week.omitted) {
                withOmitted++
                assertTrue(
                    placed.none {
                        it.day == o.templateDay && it.role == o.role
                    },
                    "${v.name}: ${o.templateDay} je ostao na rasporedu",
                )
            }
            // svaki izostavljeni dan ima tacno jedan slot_omitted zapis, na danu sa kog je izostavljen
            val om = r.mods(ReasonCode.SLOT_OMITTED)
            assertEquals(r.week.omitted.size, om.size, v.name)
            assertEquals(
                r.week.omitted
                    .map { it.templateDay to it.weekday.code }
                    .sortedBy { it.first },
                om.map { it.args.getValue("templateDay").toInt() to it.args.getValue("weekday") }.sortedBy { it.first },
                v.name,
            )
            // nijedan drugi zapis ne dodaje dan koji je izostavljen
            assertTrue(
                r.modifications.none {
                    it.action == AdjustmentAction.ADD_ITEM ||
                        it.action == AdjustmentAction.REPLACE_DAY
                },
                v.name,
            )
        }
        assertTrue(withOmitted > 0)
    }

    @Test
    fun `zapisi su deterministicni, seq ide 1 po 1 i prati redosled dana (svi parity ulazi)`() {
        for (v in vectors()) {
            val a = run(v)
            val b = run(v)
            assertEquals(a.modifications, b.modifications, v.name)
            assertEquals((1..a.modifications.size).toList(), a.modifications.map { it.seq }, v.name)
            assertTrue(a.modifications.all { it.stage == PipelineStage.SLOT && !it.requiresConfirmation }, v.name)
            assertTrue(
                a.modifications.all { it.source.ruleConfigId == config.id && it.target.weekIndex == v.weekIndex },
                v.name,
            )
            assertEquals(ScheduleDay.entries, a.days.map { it.weekday }, v.name)
            // legacy rezultat je netaknut
            assertEquals(mapWeekForTest(v), a.week, v.name)
        }
    }

    private fun mapWeekForTest(v: Vector) =
        dev.trening.engine.schedule.mapWeek(
            weeksOf(v).first { it.index == v.index },
            v.schedule,
            v.weekIndex,
            v.options.let {
                dev.trening.engine.schedule
                    .MapWeekOptions(it.weekStart, it.elbowSlot3EmomOnly)
            },
        )

    @Test
    fun `redosled u danu je slot_omitted, slot_deheavy, slot_emom_only, slot_heavy_cap`() {
        val order =
            listOf(
                ReasonCode.SLOT_OMITTED,
                ReasonCode.SLOT_DEHEAVY,
                ReasonCode.SLOT_EMOM_ONLY,
                ReasonCode.SLOT_HEAVY_CAP,
            )
        val start = LocalDate.of(2026, 11, 16)
        for (v in vectors()) {
            val r =
                mapSlots(
                    weeksOf(v).first {
                        it.index == v.index
                    },
                    v.schedule,
                    v.weekIndex,
                    config,
                    v.options.copy(weekStartDate = start),
                )
            // dani su uzastopne grupe (nijedan dan se ne vraca), a unutar dana vrste idu po redu
            val groups = r.modifications.groupBy { it.target.date }
            val dateOrder = r.modifications.map { it.target.date }.distinct()
            assertEquals(groups.keys.toList(), dateOrder, v.name)
            for ((date, mods) in groups) {
                val rank = mods.map { order.indexOf(it.reason) }
                assertTrue(rank.all { it >= 0 } && rank == rank.sorted(), "${v.name} $date")
                for (reason in order) {
                    val blocks =
                        mods.filter { it.reason == reason }.map {
                            it.args["templateBlock"]?.toInt()
                                ?: it.target.blockIndex
                                ?: -1
                        }
                    assertEquals(blocks.sorted(), blocks, "${v.name} $date $reason")
                }
            }
        }
    }

    @Test
    fun `lakat slot 3 samo EMOM daje slot_emom_only zapise i slot_omitted za odbacen dan`() {
        val elbow = vectors().filter { it.options.elbowSlot3EmomOnly }
        assertTrue(elbow.isNotEmpty())
        val results = elbow.map { run(it) }
        val emom = results.flatMap { it.mods(ReasonCode.SLOT_EMOM_ONLY) }
        assertTrue(emom.isNotEmpty())
        assertTrue(emom.all { it.args["intervalSec"] == "60" && it.args["slot"] == "3" })
        assertTrue(emom.any { it.action == AdjustmentAction.SUBSTITUTE && it.after?.durationSec == 60 })
        assertTrue(emom.all { it.after != null || it.action == AdjustmentAction.REMOVE_BLOCK })
        val dropped =
            results.filter { r -> r.week.days.any { it.restReason == RestReason.LAKAT_SLOT3 } }
        for (r in dropped) {
            val om = r.mods(ReasonCode.SLOT_OMITTED).filter { it.args["cause"] == "elbow_slot3" }
            assertEquals(1, om.size)
            assertEquals(1, r.week.days.count { it.restReason == RestReason.LAKAT_SLOT3 })
            assertEquals(TrainingDayRole.REST, r.days.first { it.mapped.restReason == RestReason.LAKAT_SLOT3 }.role)
        }
        // bez lakat pravila nema emom zapisa
        assertTrue(
            vectors()
                .filter {
                    !it.options.elbowSlot3EmomOnly
                }.all { run(it).mods(ReasonCode.SLOT_EMOM_ONLY).isEmpty() },
        )
        // EMOM blokovi koji su vec EMOM ne dobijaju zapis; indeksi blokova su u konacnom danu
        for ((v, r) in elbow.zip(results)) {
            val day = r.days.firstOrNull { it.mapped.minEmomIntervalSec != null } ?: continue
            val blocks = checkNotNull(day.mapped.templateDay).blocks
            for (m in r.mods(ReasonCode.SLOT_EMOM_ONLY).filter { it.action == AdjustmentAction.SUBSTITUTE }) {
                val bi = checkNotNull(m.target.blockIndex)
                assertTrue(blocks[bi] is BlockSpec.Emom, "${v.name}: blok $bi nije EMOM")
            }
        }
    }

    // -------------------------------------------------------------------------------------------
    // Datumi i oporavak
    // -------------------------------------------------------------------------------------------

    @Test
    fun `datumi dana prate weekStartDate i weekStart`() {
        val start = LocalDate.of(2026, 11, 16) // ponedeljak
        val r = mapSlots(week("zimski", 4), default, 3, config, SlotMapOptions(weekStartDate = start))
        assertEquals(start, r.day(PON).date)
        assertEquals(start.plusDays(3), r.day(CET).date)
        assertEquals(start.plusDays(6), r.day(NED).date)
        assertEquals(
            start.plusDays(3),
            r
                .mods(ReasonCode.SLOT_DEHEAVY)
                .single()
                .target.date,
        )
        // kalendarska nedelja koja pocinje sredom: sre = prvi dan
        val wed = LocalDate.of(2026, 11, 18)
        val s = mapSlots(week("zimski", 4), default, 3, config, SlotMapOptions(weekStart = SRE, weekStartDate = wed))
        assertEquals(wed, s.day(SRE).date)
        assertEquals(wed.plusDays(5), s.day(PON).date)
        assertNull(mapSlots(week("zimski", 4), default, 3, config).day(PON).date)
    }

    @Test
    fun `pred-teski slot izlaze podatke o oporavku za ponedeljak`() {
        val r = mapSlots(week("beast", 2), default, 1, config)
        val rec = checkNotNull(r.preHeavyRecovery)
        assertEquals(SUB, rec.day)
        assertEquals(PON, rec.nextAnchorDay)
        assertEquals(TrainingDayRole.DENSITY_TECHNIQUE, rec.role)
        assertEquals(TrainingDayRole.PERFORMANCE, rec.nextAnchorRole)
        assertEquals(1, rec.daysBetween) // nedelja odmora izmedju
        assertEquals(0.75, rec.pullCapPct)
        assertEquals(5, rec.templateDay)
        assertTrue(rec.pullBlocks > 0)
        assertEquals(0, rec.emomBlocks)
    }

    @Test
    fun `bez pred-teskog slota nema podataka o oporavku`() {
        val r = mapSlots(week("zimski", 2), twoUpper, 1, config)
        assertNull(r.week.order.preHeavy)
        assertNull(r.preHeavyRecovery)
    }

    @Test
    fun `pred-teski slot izostavljen zbog lakta ima templateDay null`() {
        val elbow =
            vectors().filter { it.options.elbowSlot3EmomOnly }.map { run(it) }.filter { r ->
                r.week.days.any { it.restReason == RestReason.LAKAT_SLOT3 && it.weekday == r.week.order.preHeavy }
            }
        for (r in elbow) {
            assertNull(checkNotNull(r.preHeavyRecovery).templateDay)
            assertEquals(TrainingDayRole.REST, r.preHeavyRecovery?.role)
        }
    }
}
