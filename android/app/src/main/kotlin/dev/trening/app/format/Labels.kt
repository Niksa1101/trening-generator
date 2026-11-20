package dev.trening.app.format

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.DayType
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MaxSource
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.WeekKind
import dev.trening.engine.templates.TEST_DEFS

// Nazivi za UI (srpski latinica). Port `labels.ts` + naziva iz `notation.ts`. Samo prikaz, bez racunanja.

/** Prvo slovo veliko ("zgib" -> "Zgib"). */
internal fun capitalize(s: String): String = if (s.isEmpty()) s else s.substring(0, 1).uppercase() + s.substring(1)

object Labels {
    fun goal(goal: Goal): String =
        when (goal) {
            Goal.MAX -> "Povećanje maxa"
            Goal.IZDRZLJIVOST -> "Izdržljivost"
            Goal.IZGLED -> "Izgled"
        }

    fun template(id: TemplateId): String =
        when (id) {
            TemplateId.ZIMSKI -> "Zimski"
            TemplateId.BEAST -> "Beast"
            TemplateId.LETNJI -> "Letnji"
        }

    fun weekKind(kind: WeekKind): String =
        when (kind) {
            WeekKind.TEST -> "Test nedelja"
            WeekKind.TRENING -> "Trening"
            WeekKind.LAKAT_DELOAD -> "Lakat deload"
            WeekKind.DELOAD -> "Deload"
            WeekKind.RETEST -> "Retest"
            WeekKind.TAPER -> "Taper"
            WeekKind.REAKTIVNI_DELOAD -> "Reaktivni deload"
            WeekKind.BRIDGE -> "Prelazna nedelja"
            WeekKind.PAUZA -> "Pauza"
            WeekKind.KALIBRACIJA -> "Kalibracija"
        }

    fun dayType(type: DayType): String =
        when (type) {
            DayType.UPPER -> "Gornji deo"
            DayType.NOGE -> "Noge"
            DayType.ODMOR -> "Odmor"
            DayType.TEST -> "Testovi"
        }

    fun maxSource(source: MaxSource): String =
        when (source) {
            MaxSource.TESTIRANO -> "testirano"
            MaxSource.IZVEDENO -> "izvedeno"
            MaxSource.RIR_KORIGOVANO -> "rezultat + 2 (lakat)"
            MaxSource.PRENET -> "iz retesta"
        }

    fun scheduleDay(day: ScheduleDay): String =
        when (day) {
            ScheduleDay.PON -> "Ponedeljak"
            ScheduleDay.UTO -> "Utorak"
            ScheduleDay.SRE -> "Sreda"
            ScheduleDay.CET -> "Četvrtak"
            ScheduleDay.PET -> "Petak"
            ScheduleDay.SUB -> "Subota"
            ScheduleDay.NED -> "Nedelja"
        }

    fun scheduleSlot(slot: ScheduleSlot): String =
        when (slot) {
            ScheduleSlot.UPPER -> "Gornji"
            ScheduleSlot.NOGE -> "Noge"
            ScheduleSlot.ODMOR -> "Odmor"
        }

    fun region(region: BodyRegion): String =
        when (region) {
            BodyRegion.ELBOW -> "lakat"
            BodyRegion.SHOULDER -> "rame"
            BodyRegion.WRIST -> "zglob šake"
            BodyRegion.KNEE -> "koleno"
            BodyRegion.LOWER_BACK -> "donji deo leđa"
            BodyRegion.OTHER -> "drugo"
        }

    /** Naziv vezbe iz kataloga ("Bugarski čučanj"). */
    fun exercise(code: ExerciseCode): String = getExercise(code).name

    /** Naziv testa na srpskom ("Zgib sa zastajanjem"). */
    fun test(code: TestCode): String = capitalize(TEST_DEFS[code]?.name ?: code.code)

    /** Kratka oznaka baze za formulu (Sistem 2.1: Z, Zs, beep Z...). */
    fun base(code: TestCode): String =
        when (code) {
            TestCode.BEEP_Z -> "beep Z"
            TestCode.BEEP_S -> "beep S"
            TestCode.BEEP_P -> "beep P"
            TestCode.P_GUMA -> "P guma"
            else -> code.code
        }

    /** Naziv vrste bloka kad blok nema natpis. */
    fun blockKind(kind: BlockKind): String =
        when (kind) {
            BlockKind.RAVNE -> "Ravne serije"
            BlockKind.TOP_BACKOFF -> "Top serija + back-off"
            BlockKind.SUPERSET -> "Superset"
            BlockKind.KOMPLEKS -> "Kompleks"
            BlockKind.SILAZNE -> "Silazne serije"
            BlockKind.PIRAMIDA_SILAZNA -> "Silazna piramida"
            BlockKind.PIRAMIDA_PUNA -> "Puna piramida"
            BlockKind.LESTVICA -> "Lestvica"
            BlockKind.EMOM -> "EMOM"
            BlockKind.TALAS -> "Talas"
            BlockKind.TEMPO -> "Tempo"
            BlockKind.MYO -> "Myo"
            BlockKind.JR -> "JR"
            BlockKind.LADDER -> "Ladder"
            BlockKind.KRUZNI -> "Kružni"
            BlockKind.ACTIVE_REST -> "Active rest"
            BlockKind.ABS -> "ABS"
            BlockKind.HIIT -> "HIIT"
            BlockKind.TEKST -> "Napomena"
            BlockKind.TEST -> "Test"
            BlockKind.TH_BH -> "Serije sa izdržajem"
            BlockKind.PENALTY -> "Penalty serije"
        }
}

/** Srpski oblik uz broj: `plural(2, "krug", "kruga", "krugova")` = "kruga". */
fun plural(
    n: Int,
    one: String,
    few: String,
    many: String,
): String {
    val m10 = n % 10
    val m100 = n % 100
    return when {
        m10 == 1 && m100 != 11 -> one
        m10 in 2..4 && (m100 < 12 || m100 > 14) -> few
        else -> many
    }
}
