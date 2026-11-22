package dev.trening.app.feature.wizard

import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.SpecPriority
import dev.trening.engine.schedule.SCHEDULE_RULES
import kotlinx.serialization.Serializable
import java.math.BigDecimal
import java.time.DateTimeException
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.TemporalAdjusters

// Odgovori koraka equipment, muscles, schedule i horizon (T064, D188). Sve je deo `WizardPayload` (nacrt, D181):
// nista se ne upisuje u `equipment_item`, `specialization_target` ni profil dok T075 ne potvrdi predlog.

/** Granice iz DB 3.1 (`equipment_item`) i UI ogranicenja spiskova. */
object EquipmentLimits {
    const val DUMBBELL_MIN_G = 250
    const val DUMBBELL_MAX_G = 100_000
    const val QUANTITY_MIN = 1
    const val QUANTITY_MAX = 10
    const val QUANTITY_PAIR = 2
    const val HEIGHT_MIN_CM = 5
    const val HEIGHT_MAX_CM = 200
    const val HEIGHT_STEP_CM = 5
    const val LOW_BAR_DEFAULT_CM = 100
    const val SUPPORT_DEFAULT_CM = 30
    const val MAX_DUMBBELLS = 20
    const val MAX_BANDS = 10
    const val MAX_SUPPORTS = 8
    const val BAND_LABEL_MAX = 30
}

/** Jedan red buducceg `equipment_item` (kolone iz DB 3.1); T075 ga upisuje. */
data class EquipmentDraft(
    val kind: EquipmentKind,
    val label: String? = null,
    val loadG: Int? = null,
    val quantity: Int = 1,
    val heightCm: Int? = null,
    val resistanceRank: Int? = null,
)

/** Bucica: tacna tezina jedne bucice u gramima i broj komada (par = 2). */
@Serializable
data class DumbbellEntry(
    val loadGrams: Int,
    val quantity: Int = EquipmentLimits.QUANTITY_PAIR,
)

/**
 * Oprema (PRD F13.3). Podrazumevano su ukljuceni sipka za zgibove i razboj (Sistem ih pretpostavlja); ostalo je
 * prazno dok korisnik ne doda. Gume se cuvaju redom od najlakse (rang = polozaj), visine oslonca u cm.
 */
@Serializable
data class EquipmentAnswers(
    val pullupBar: Boolean = true,
    val dipBars: Boolean = true,
    /** `null` = nema niske sipke. */
    val lowBarHeightCm: Int? = null,
    val dumbbells: List<DumbbellEntry> = emptyList(),
    val bands: List<String> = emptyList(),
    val supportHeightsCm: List<Int> = emptyList(),
) {
    /** Redovi za `equipment_item` (jedan po komadu ili opciji). */
    val items: List<EquipmentDraft>
        get() =
            buildList {
                if (pullupBar) add(EquipmentDraft(EquipmentKind.PULLUP_BAR))
                if (dipBars) add(EquipmentDraft(EquipmentKind.DIP_BARS))
                lowBarHeightCm?.let { add(EquipmentDraft(EquipmentKind.LOW_BAR, heightCm = it)) }
                dumbbells.sortedBy { it.loadGrams }.forEach {
                    add(EquipmentDraft(EquipmentKind.DUMBBELL, loadG = it.loadGrams, quantity = it.quantity))
                }
                bands.forEachIndexed { index, label ->
                    add(EquipmentDraft(EquipmentKind.BAND, label = label, resistanceRank = index + 1))
                }
                supportHeightsCm.sorted().forEach { add(EquipmentDraft(EquipmentKind.SUPPORT, heightCm = it)) }
            }

    fun withDumbbell(grams: Int): EquipmentAnswers =
        if (dumbbells.any { it.loadGrams == grams } || dumbbells.size >= EquipmentLimits.MAX_DUMBBELLS) {
            this
        } else {
            copy(dumbbells = (dumbbells + DumbbellEntry(grams)).sortedBy { it.loadGrams })
        }

    fun withQuantity(
        grams: Int,
        quantity: Int,
    ): EquipmentAnswers =
        copy(
            dumbbells =
                dumbbells.map {
                    if (it.loadGrams == grams) {
                        it.copy(
                            quantity = quantity.coerceIn(EquipmentLimits.QUANTITY_MIN, EquipmentLimits.QUANTITY_MAX),
                        )
                    } else {
                        it
                    }
                },
        )

    fun withoutDumbbell(grams: Int): EquipmentAnswers = copy(dumbbells = dumbbells.filter { it.loadGrams != grams })

    fun withBand(label: String): EquipmentAnswers {
        val clean = label.trim().take(EquipmentLimits.BAND_LABEL_MAX)
        val duplicate = bands.any { it.equals(clean, ignoreCase = true) }
        return if (clean.isEmpty() || duplicate ||
            bands.size >= EquipmentLimits.MAX_BANDS
        ) {
            this
        } else {
            copy(bands = bands + clean)
        }
    }

    fun withoutBand(index: Int): EquipmentAnswers = copy(bands = bands.filterIndexed { i, _ -> i != index })

    fun withSupport(heightCm: Int): EquipmentAnswers =
        if (
            heightCm !in EquipmentLimits.HEIGHT_MIN_CM..EquipmentLimits.HEIGHT_MAX_CM ||
            heightCm in supportHeightsCm ||
            supportHeightsCm.size >= EquipmentLimits.MAX_SUPPORTS
        ) {
            this
        } else {
            copy(supportHeightsCm = (supportHeightsCm + heightCm).sorted())
        }

    fun withoutSupport(heightCm: Int): EquipmentAnswers = copy(supportHeightsCm = supportHeightsCm - heightCm)
}

/** Unos tezine bucice u kg ("7,5" ili "7.5", najvise dve decimale) i prikaz u kg sa zarezom. */
object DumbbellWeight {
    private val PATTERN = Regex("""\d{1,3}([.,]\d{1,2})?""")
    private const val GRAMS_PER_KG = 1000

    /** Gramovi ili `null` ako tekst nije broj u tom obliku. Opseg proverava [inRange]. */
    fun parseGrams(text: String): Int? {
        val clean = text.trim()
        if (!PATTERN.matches(clean)) return null
        return BigDecimal(clean.replace(',', '.')).movePointRight(3).toInt()
    }

    fun inRange(grams: Int): Boolean = grams in EquipmentLimits.DUMBBELL_MIN_G..EquipmentLimits.DUMBBELL_MAX_G

    /** 7500 -> "7,5", 8000 -> "8", 2250 -> "2,25". */
    fun formatKg(grams: Int): String {
        val whole = grams / GRAMS_PER_KG
        val rest = (grams % GRAMS_PER_KG).toString().padStart(3, '0').trimEnd('0')
        return if (rest.isEmpty()) "$whole" else "$whole,$rest"
    }
}

/**
 * Misicne grupe koje zaostaju (PRD F20.1). `targets == null` znaci da korisnik nista nije izmenio i da se
 * pokazuje podrazumevani profil; on se cuva tek kad korisnik potvrdi korak (`confirmed`, "Dalje"), a do tada
 * [WizardPayload.specializationTargets] je prazan (D188).
 */
@Serializable
data class MuscleAnswers(
    val targets: Map<MuscleGroup, SpecPriority>? = null,
    val confirmed: Boolean = false,
) {
    /** Ono sto korak prikazuje: izmene korisnika ili podrazumevani profil. */
    val shown: Map<MuscleGroup, SpecPriority> get() = targets ?: DEFAULT_TARGETS

    fun with(
        group: MuscleGroup,
        priority: SpecPriority?,
    ): MuscleAnswers {
        val current = shown
        val next = if (priority == null) current - group else current + (group to priority)
        return if (next == targets) this else copy(targets = next)
    }

    fun confirm(): MuscleAnswers = copy(targets = shown, confirmed = true)

    companion object {
        /** PRD F20.1: gornji deo grudi i srednji deltoid, visok prioritet. */
        val DEFAULT_TARGETS: Map<MuscleGroup, SpecPriority> =
            mapOf(
                MuscleGroup.CHEST_UPPER to SpecPriority.HIGH,
                MuscleGroup.DELT_SIDE to SpecPriority.HIGH,
            )
    }
}

/** Jedan red buduceg `specialization_target` (izvor `engine`, prepopunjeno; DB 3.9). */
data class SpecializationDraft(
    val muscle: MuscleGroup,
    val priority: SpecPriority,
)

/** Problem u rasporedu na jednostavnom jeziku (PRD F3.4); tekst gradi ekran. */
sealed interface ScheduleProblem {
    data class UpperCount(
        val count: Int,
    ) : ScheduleProblem

    data class LegCount(
        val count: Int,
    ) : ScheduleProblem

    /** Lakat rezim: dva gornja dana zaredom (ukljucuje nedelju -> ponedeljak). */
    data class ElbowConsecutive(
        val first: ScheduleDay,
        val second: ScheduleDay,
    ) : ScheduleProblem
}

/**
 * Provera rasporeda za "Dalje". Ista pravila kao `validateSchedule` u engine-u (PRD F3.4), ali kao spisak problema
 * umesto izuzetka, da ekran moze da ih prikaze sve odjednom (test proverava da se oba slazu za svaku kombinaciju).
 */
object ScheduleCheck {
    private val DAYS = ScheduleDay.entries

    /** PRD F13.3: pon gornji, uto noge, sre odmor, cet gornji, pet noge, sub gornji, ned odmor. */
    val default: Schedule =
        mapOf(
            ScheduleDay.PON to ScheduleSlot.UPPER,
            ScheduleDay.UTO to ScheduleSlot.NOGE,
            ScheduleDay.SRE to ScheduleSlot.ODMOR,
            ScheduleDay.CET to ScheduleSlot.UPPER,
            ScheduleDay.PET to ScheduleSlot.NOGE,
            ScheduleDay.SUB to ScheduleSlot.UPPER,
            ScheduleDay.NED to ScheduleSlot.ODMOR,
        )

    /** Sedam dana; dan koji nedostaje u (pokvarenom) nacrtu je odmor. */
    fun complete(schedule: Map<ScheduleDay, ScheduleSlot>): Schedule =
        DAYS.associateWith { schedule[it] ?: ScheduleSlot.ODMOR }

    fun problems(
        schedule: Map<ScheduleDay, ScheduleSlot>,
        elbow: Boolean,
    ): List<ScheduleProblem> {
        val full = complete(schedule)
        val upper = full.count { it.value == ScheduleSlot.UPPER }
        val legs = full.count { it.value == ScheduleSlot.NOGE }
        return buildList {
            val rules = SCHEDULE_RULES
            if (upper < rules.minUpper || upper > rules.maxUpper) add(ScheduleProblem.UpperCount(upper))
            if (legs < rules.minLegs || legs > rules.maxLegs) add(ScheduleProblem.LegCount(legs))
            if (elbow) {
                DAYS.forEachIndexed { index, day ->
                    val next = DAYS[(index + 1) % DAYS.size]
                    if (full[day] == ScheduleSlot.UPPER && full[next] == ScheduleSlot.UPPER) {
                        add(ScheduleProblem.ElbowConsecutive(day, next))
                    }
                }
            }
        }
    }
}

/** Dozvoljeni horizonti plana u nedeljama (PRD F13.3); podrazumevano 26. */
object Horizon {
    val OPTIONS: List<Int> = listOf(12, 26, 52)
    const val DEFAULT_WEEKS = 26
}

/** Ishod provere datuma pocetka plana. */
sealed interface StartDateCheck {
    data class Valid(
        val date: LocalDate,
    ) : StartDateCheck

    /** Tekst nije datum u obliku `d.M.gggg`. */
    data object Malformed : StartDateCheck

    /** Datum je pre danas. */
    data object InPast : StartDateCheck

    /** Datum je dalje od godinu dana. */
    data object TooFar : StartDateCheck
}

/** Pocetak plana: podrazumevano prvi sledeci ponedeljak (PRD F13.3); [today] je ulaz, nikad sistemsko vreme. */
object StartDate {
    private val FORMAT = DateTimeFormatter.ofPattern("d.M.uuuu").withResolverStyle(ResolverStyle.STRICT)
    private const val MAX_DAYS_AHEAD = 366L

    /** Prvi ponedeljak posle [today] (ako je danas ponedeljak, onaj za nedelju dana). */
    fun nextMonday(today: LocalDate): LocalDate = today.with(TemporalAdjusters.next(DayOfWeek.MONDAY))

    /** Oblik koji polje prikazuje i prihvata: "23.11.2026.". */
    fun formatInput(date: LocalDate): String = "${FORMAT.format(date)}."

    fun check(
        text: String,
        today: LocalDate,
    ): StartDateCheck {
        val clean =
            text
                .trim()
                .trimEnd('.')
                .trim()
                .replace(" ", "")
        val date =
            try {
                LocalDate.parse(clean, FORMAT)
            } catch (_: DateTimeException) {
                return StartDateCheck.Malformed
            }
        return when {
            date.isBefore(today) -> StartDateCheck.InPast
            date.isAfter(today.plusDays(MAX_DAYS_AHEAD)) -> StartDateCheck.TooFar
            else -> StartDateCheck.Valid(date)
        }
    }
}

/**
 * Trajanje i pocetak. `startDateText == null` znaci "nije menjano": vazi sledeci ponedeljak od danasnjeg datuma
 * i polje ga pokazuje kao popunjenu vrednost; cim korisnik ukuca nesto, vazi njegov tekst.
 */
@Serializable
data class HorizonAnswers(
    val weeks: Int = Horizon.DEFAULT_WEEKS,
    val startDateText: String? = null,
) {
    fun fieldText(today: LocalDate): String = startDateText ?: StartDate.formatInput(StartDate.nextMonday(today))

    fun startCheck(today: LocalDate): StartDateCheck = StartDate.check(fieldText(today), today)

    /** Datum pocetka za plan; samo kad je unos ispravan. */
    fun startDate(today: LocalDate): LocalDate? = (startCheck(today) as? StartDateCheck.Valid)?.date

    fun isValid(today: LocalDate): Boolean = weeks in Horizon.OPTIONS && startDate(today) != null

    /** Okvirni kraj horizonta (poslednji dan), samo kao orijentir (PRD F13.3). */
    fun roughEnd(today: LocalDate): LocalDate? = startDate(today)?.plusDays(weeks * DAYS_IN_WEEK - 1L)

    private companion object {
        const val DAYS_IN_WEEK = 7
    }
}

/** Potvrda koraka `muscles`: prikazani profil postaje sačuvan. */
internal fun WizardPayload.confirmMuscles(): WizardPayload =
    if (muscles.confirmed && muscles.targets != null) this else copy(muscles = muscles.confirm())

internal fun WizardPayload.withEquipment(change: EquipmentAnswers.() -> EquipmentAnswers): WizardPayload =
    copy(equipment = equipment.change())
