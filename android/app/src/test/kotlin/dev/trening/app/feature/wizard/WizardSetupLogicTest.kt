package dev.trening.app.feature.wizard

import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.model.WizardStep
import dev.trening.engine.schedule.validateSchedule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.LocalDate

/** T064: oprema, misicne grupe, raspored i horizont (D188). */
class WizardSetupLogicTest {
    private val today = LocalDate.of(2026, 11, 16) // ponedeljak

    private fun schedule(vararg slots: ScheduleSlot): Map<ScheduleDay, ScheduleSlot> =
        ScheduleDay.entries.zip(slots.toList()).toMap()

    private fun valid(
        schedule: Map<ScheduleDay, ScheduleSlot>,
        elbow: Boolean,
    ): Boolean =
        try {
            validateSchedule(schedule, elbow)
            true
        } catch (_: EngineException) {
            false
        }

    // --- raspored ---

    @Test
    fun `podrazumevani raspored vazi u oba rezima`() {
        assertTrue(ScheduleCheck.problems(ScheduleCheck.default, elbow = false).isEmpty())
        assertTrue(ScheduleCheck.problems(ScheduleCheck.default, elbow = true).isEmpty())
        assertEquals(ScheduleSlot.UPPER, ScheduleCheck.default.getValue(ScheduleDay.PON))
        assertEquals(ScheduleSlot.NOGE, ScheduleCheck.default.getValue(ScheduleDay.UTO))
        assertEquals(ScheduleSlot.ODMOR, ScheduleCheck.default.getValue(ScheduleDay.SRE))
        assertEquals(ScheduleSlot.ODMOR, ScheduleCheck.default.getValue(ScheduleDay.NED))
    }

    @Test
    fun `provera rasporeda se slaze sa engine validatorom za svih 2187 kombinacija u oba rezima`() {
        val slots = ScheduleSlot.entries
        var count = 0

        fun walk(chosen: List<ScheduleSlot>) {
            if (chosen.size == ScheduleDay.entries.size) {
                val schedule = ScheduleDay.entries.zip(chosen).toMap()
                for (elbow in listOf(false, true)) {
                    assertEquals(
                        valid(schedule, elbow),
                        ScheduleCheck.problems(schedule, elbow).isEmpty(),
                        "raspored=$chosen lakat=$elbow",
                    )
                }
                count++
            } else {
                slots.forEach { walk(chosen + it) }
            }
        }
        walk(emptyList())
        assertEquals(2187, count)
    }

    @Test
    fun `greske su razumljive, broj gornjih dana, broj dana nogu`() {
        val one =
            schedule(
                ScheduleSlot.UPPER,
                ScheduleSlot.NOGE,
                ScheduleSlot.ODMOR,
                ScheduleSlot.ODMOR,
                ScheduleSlot.ODMOR,
                ScheduleSlot.ODMOR,
                ScheduleSlot.ODMOR,
            )
        assertEquals(listOf<ScheduleProblem>(ScheduleProblem.UpperCount(1)), ScheduleCheck.problems(one, false))
        val noLegs =
            schedule(
                ScheduleSlot.UPPER,
                ScheduleSlot.ODMOR,
                ScheduleSlot.UPPER,
                ScheduleSlot.ODMOR,
                ScheduleSlot.UPPER,
                ScheduleSlot.ODMOR,
                ScheduleSlot.ODMOR,
            )
        assertEquals(listOf<ScheduleProblem>(ScheduleProblem.LegCount(0)), ScheduleCheck.problems(noLegs, false))
    }

    @Test
    fun `lakat, dva gornja dana zaredom su greska, i nedelja pa ponedeljak`() {
        val sundayMonday =
            schedule(
                ScheduleSlot.UPPER,
                ScheduleSlot.NOGE,
                ScheduleSlot.ODMOR,
                ScheduleSlot.UPPER,
                ScheduleSlot.NOGE,
                ScheduleSlot.ODMOR,
                ScheduleSlot.UPPER,
            )
        assertTrue(ScheduleCheck.problems(sundayMonday, elbow = false).isEmpty())
        assertEquals(
            listOf<ScheduleProblem>(ScheduleProblem.ElbowConsecutive(ScheduleDay.NED, ScheduleDay.PON)),
            ScheduleCheck.problems(sundayMonday, elbow = true),
        )
        val ponUto =
            schedule(
                ScheduleSlot.UPPER,
                ScheduleSlot.UPPER,
                ScheduleSlot.ODMOR,
                ScheduleSlot.NOGE,
                ScheduleSlot.ODMOR,
                ScheduleSlot.UPPER,
                ScheduleSlot.ODMOR,
            )
        assertEquals(
            listOf<ScheduleProblem>(ScheduleProblem.ElbowConsecutive(ScheduleDay.PON, ScheduleDay.UTO)),
            ScheduleCheck.problems(ponUto, elbow = true),
        )
    }

    @Test
    fun `dan koji nedostaje u nacrtu je odmor`() {
        val broken = mapOf(ScheduleDay.PON to ScheduleSlot.UPPER)
        assertEquals(7, ScheduleCheck.complete(broken).size)
        assertEquals(ScheduleSlot.ODMOR, ScheduleCheck.complete(broken).getValue(ScheduleDay.NED))
        assertFalse(ScheduleCheck.problems(broken, false).isEmpty())
    }

    @Test
    fun `izmena jednog dana menja samo taj dan`() {
        val payload = WizardPayload().withScheduleDay(ScheduleDay.SRE, ScheduleSlot.UPPER)
        assertEquals(ScheduleSlot.UPPER, payload.resolvedSchedule.getValue(ScheduleDay.SRE))
        assertEquals(
            ScheduleCheck.default.getValue(ScheduleDay.PON),
            payload.resolvedSchedule.getValue(ScheduleDay.PON),
        )
        assertEquals(payload, payload.withScheduleDay(ScheduleDay.SRE, ScheduleSlot.UPPER))
    }

    // --- oprema ---

    @Test
    fun `tezina bucice, unos sa zarezom ili tackom, najvise dve decimale, prikaz sa zarezom`() {
        assertEquals(7500, DumbbellWeight.parseGrams("7,5"))
        assertEquals(7500, DumbbellWeight.parseGrams("7.5"))
        assertEquals(2250, DumbbellWeight.parseGrams(" 2,25 "))
        assertEquals(8000, DumbbellWeight.parseGrams("8"))
        assertNull(DumbbellWeight.parseGrams(""))
        assertNull(DumbbellWeight.parseGrams("abc"))
        assertNull(DumbbellWeight.parseGrams("7,555"))
        assertNull(DumbbellWeight.parseGrams("-5"))
        assertTrue(DumbbellWeight.inRange(250))
        assertTrue(DumbbellWeight.inRange(100_000))
        assertFalse(DumbbellWeight.inRange(240))
        assertFalse(DumbbellWeight.inRange(100_010))
        assertEquals("7,5", DumbbellWeight.formatKg(7500))
        assertEquals("8", DumbbellWeight.formatKg(8000))
        assertEquals("2,25", DumbbellWeight.formatKg(2250))
        assertEquals("0,25", DumbbellWeight.formatKg(250))
    }

    @Test
    fun `oprema daje redove za equipment_item u granicama DB-a`() {
        val equipment =
            EquipmentAnswers(lowBarHeightCm = 100)
                .withDumbbell(12_000)
                .withDumbbell(7500)
                .withDumbbell(7500)
                .withQuantity(12_000, 1)
                .withBand("crvena guma")
                .withBand("crna guma")
                .withBand("CRVENA guma")
                .withSupport(40)
                .withSupport(30)
                .withSupport(30)
        val items = equipment.items
        assertEquals(
            listOf(
                EquipmentKind.PULLUP_BAR,
                EquipmentKind.DIP_BARS,
                EquipmentKind.LOW_BAR,
                EquipmentKind.DUMBBELL,
                EquipmentKind.DUMBBELL,
                EquipmentKind.BAND,
                EquipmentKind.BAND,
                EquipmentKind.SUPPORT,
                EquipmentKind.SUPPORT,
            ),
            items.map { it.kind },
        )
        val dumbbells = items.filter { it.kind == EquipmentKind.DUMBBELL }
        assertEquals(listOf(7500, 12_000), dumbbells.map { it.loadG })
        assertEquals(listOf(2, 1), dumbbells.map { it.quantity })
        assertEquals(listOf(1, 2), items.filter { it.kind == EquipmentKind.BAND }.map { it.resistanceRank })
        assertEquals(listOf(30, 40), items.filter { it.kind == EquipmentKind.SUPPORT }.map { it.heightCm })
        // Samo bucice nose `load_g`, i samo one (DB check `kind = 'dumbbell'` <=> `load_g IS NOT NULL`).
        assertTrue(items.all { (it.kind == EquipmentKind.DUMBBELL) == (it.loadG != null) })
        assertTrue(items.all { it.quantity in 1..10 })
    }

    @Test
    fun `bez opreme nema redova, podrazumevano su sipka i razboj`() {
        assertEquals(
            listOf(EquipmentKind.PULLUP_BAR, EquipmentKind.DIP_BARS),
            EquipmentAnswers().items.map { it.kind },
        )
        assertTrue(EquipmentAnswers(pullupBar = false, dipBars = false).items.isEmpty())
    }

    @Test
    fun `ogranicenja spiskova opreme`() {
        var equipment = EquipmentAnswers()
        repeat(EquipmentLimits.MAX_DUMBBELLS + 5) { equipment = equipment.withDumbbell(1000 + it * 10) }
        assertEquals(EquipmentLimits.MAX_DUMBBELLS, equipment.dumbbells.size)
        assertEquals(equipment, equipment.withSupport(4).withSupport(201))
        assertEquals(equipment, equipment.withBand("   "))
        assertEquals(
            10,
            equipment
                .withQuantity(1000, 99)
                .dumbbells
                .first { it.loadGrams == 1000 }
                .quantity,
        )
    }

    // --- misicne grupe ---

    @Test
    fun `podrazumevani profil se prikazuje ali se ne cuva dok se korak ne potvrdi`() {
        val payload = WizardPayload()
        assertEquals(
            mapOf(MuscleGroup.CHEST_UPPER to SpecPriority.HIGH, MuscleGroup.DELT_SIDE to SpecPriority.HIGH),
            payload.muscles.shown,
        )
        assertTrue(payload.specializationTargets.isEmpty())
        val confirmed = payload.confirmMuscles()
        assertEquals(
            listOf(
                SpecializationDraft(MuscleGroup.CHEST_UPPER, SpecPriority.HIGH),
                SpecializationDraft(MuscleGroup.DELT_SIDE, SpecPriority.HIGH),
            ),
            confirmed.specializationTargets,
        )
        assertEquals(confirmed, confirmed.confirmMuscles())
    }

    @Test
    fun `izmene profila se cuvaju tek posle potvrde, prazan izbor je dozvoljen`() {
        val edited =
            WizardPayload()
                .withMuscle(MuscleGroup.CHEST_UPPER, null)
                .withMuscle(MuscleGroup.TRICEPS, SpecPriority.DEVELOP)
        assertTrue(edited.specializationTargets.isEmpty())
        assertEquals(
            listOf(
                SpecializationDraft(MuscleGroup.DELT_SIDE, SpecPriority.HIGH),
                SpecializationDraft(MuscleGroup.TRICEPS, SpecPriority.DEVELOP),
            ),
            edited.confirmMuscles().specializationTargets,
        )
        val none =
            WizardPayload()
                .withMuscle(MuscleGroup.CHEST_UPPER, null)
                .withMuscle(MuscleGroup.DELT_SIDE, null)
                .confirmMuscles()
        assertTrue(none.muscles.confirmed)
        assertTrue(none.specializationTargets.isEmpty())
    }

    // --- horizont i pocetak ---

    @Test
    fun `sledeci ponedeljak je uvek posle danas`() {
        assertEquals(LocalDate.of(2026, 11, 23), StartDate.nextMonday(LocalDate.of(2026, 11, 16)))
        assertEquals(LocalDate.of(2026, 11, 23), StartDate.nextMonday(LocalDate.of(2026, 11, 18)))
        assertEquals(LocalDate.of(2026, 11, 23), StartDate.nextMonday(LocalDate.of(2026, 11, 22)))
    }

    @Test
    fun `horizont je podrazumevano 26 nedelja i sledeci ponedeljak`() {
        val horizon = HorizonAnswers()
        assertEquals(26, horizon.weeks)
        assertEquals("23.11.2026.", horizon.fieldText(today))
        assertEquals(LocalDate.of(2026, 11, 23), horizon.startDate(today))
        assertTrue(horizon.isValid(today))
        assertEquals(LocalDate.of(2027, 5, 23), horizon.roughEnd(today))
    }

    @Test
    fun `datum pocetka, ispravan, pogresan oblik, prosli i predaleki`() {
        assertEquals(StartDateCheck.Valid(today), StartDate.check("16.11.2026", today))
        assertEquals(StartDateCheck.Valid(LocalDate.of(2026, 12, 1)), StartDate.check(" 1. 12. 2026. ", today))
        assertEquals(StartDateCheck.Malformed, StartDate.check("", today))
        assertEquals(StartDateCheck.Malformed, StartDate.check("31.2.2027", today))
        assertEquals(StartDateCheck.Malformed, StartDate.check("sutra", today))
        assertEquals(StartDateCheck.InPast, StartDate.check("15.11.2026", today))
        assertEquals(StartDateCheck.TooFar, StartDate.check("1.1.2028", today))
        assertFalse(HorizonAnswers(startDateText = "").isValid(today))
        assertFalse(HorizonAnswers(weeks = 13).isValid(today))
        assertTrue(HorizonAnswers(weeks = 52, startDateText = "30.11.2026").isValid(today))
    }

    // --- tok i nacrt ---

    @Test
    fun `Dalje, oprema i misice uvek, raspored i datum samo kad su ispravni`() {
        val payload = WizardPayload()
        assertTrue(WizardFlow.canProceed(WizardStep.EQUIPMENT, payload, today))
        assertTrue(WizardFlow.canProceed(WizardStep.MUSCLES, payload, today))
        assertTrue(WizardFlow.canProceed(WizardStep.SCHEDULE, payload, today))
        assertTrue(WizardFlow.canProceed(WizardStep.HORIZON, payload, today))
        val bad =
            payload
                .withScheduleDay(
                    ScheduleDay.PON,
                    ScheduleSlot.ODMOR,
                ).withScheduleDay(ScheduleDay.CET, ScheduleSlot.ODMOR)
        assertFalse(WizardFlow.canProceed(WizardStep.SCHEDULE, bad, today))
        val consecutive = payload.withScheduleDay(ScheduleDay.SRE, ScheduleSlot.UPPER)
        assertTrue(WizardFlow.canProceed(WizardStep.SCHEDULE, consecutive, today))
        val elbow = consecutive.copy(state = consecutive.state.copy(elbowInjury = true))
        assertFalse(WizardFlow.canProceed(WizardStep.SCHEDULE, elbow, today))
        val past = payload.copy(horizon = HorizonAnswers(startDateText = "1.1.2026"))
        assertFalse(WizardFlow.canProceed(WizardStep.HORIZON, past, today))
    }

    @Test
    fun `svi koraci iz T064 su nacrtani`() {
        listOf(WizardStep.EQUIPMENT, WizardStep.MUSCLES, WizardStep.SCHEDULE, WizardStep.HORIZON).forEach {
            assertTrue(WizardFlow.isDrawn(it), it.code)
        }
    }

    @Test
    fun `nacrt sa novim poljima se cuva kao JSON, stari nacrt dobija podrazumevane vrednosti`() {
        val payload =
            WizardPayload(
                equipment = EquipmentAnswers(lowBarHeightCm = 95).withDumbbell(7500).withBand("zuta"),
                muscles = MuscleAnswers().with(MuscleGroup.LATS, SpecPriority.DEVELOP).confirm(),
                horizon = HorizonAnswers(weeks = 52, startDateText = "30.11.2026"),
            ).withScheduleDay(ScheduleDay.SUB, ScheduleSlot.NOGE)
        assertEquals(payload, WizardPayloadCodec.decode(WizardPayloadCodec.encode(payload)))
        val old = WizardPayloadCodec.decode("""{"goals":{"targetText":"15 zgibova"}}""")
        assertEquals(ScheduleCheck.default, old.schedule)
        assertEquals(26, old.horizon.weeks)
        assertFalse(old.muscles.confirmed)
    }
}
