package dev.trening.data.repo

import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.Goal
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.WeekKind
import dev.trening.engine.today.TodaySnapshot
import java.time.LocalDate

/**
 * Činjenice o backupu koje ne žive u bazi (DataStore, T053/T069): datum poslednjeg uspešnog backupa i da li je
 * poslednji pokušaj propao. Pretvara ih u `TodaySnapshot` polja ([TodayReader.read]).
 */
data class BackupFacts(
    val lastSuccess: LocalDate? = null,
    val lastAttemptFailed: Boolean = false,
    /** Kod razloga poslednjeg neuspeha (`BackupFailureReason.code`); samo za tekst banera, ne utiče na pravila. */
    val failureReason: String? = null,
    /** "Fajl po fajl": backup je dospeo pa "Danas" nudi karticu "Sačuvaj nedeljni backup" (T069). */
    val fileDue: Boolean = false,
    val setupReminder: Boolean = false,
)

/** Aktivan ciklus za prikaz na "Danas": cilj, faza i očekivano trajanje (PRD F22). */
data class TodayCycle(
    val id: Long,
    val goal: Goal,
    val templateId: TemplateId,
    val status: CycleStatus,
    val sequenceNo: Int,
    val developmentWeeks: Int,
    /** Indeks nedelje današnjeg dana u planu (od 1), ako za danas postoji plan. */
    val weekIndex: Int?,
    val weekKind: WeekKind?,
    val startDate: LocalDate?,
    val plannedStartDate: LocalDate,
    /** `end_date` ako je ciklus završen, inače planirani kraj. */
    val plannedEndDate: LocalDate,
)

/** Današnji dan plana (tip, naslov) i status sesije. */
data class TodayDay(
    val planDayId: Long,
    val dayType: DayType,
    val title: String,
    val sessionStatus: SessionStatus?,
)

/**
 * Izmena današnjeg dana i njen razlog (`ReasonCode`; tekst gradi `:app`, F21.1). [args] su argumenti teksta
 * razloga: `sets` = ukupno uklonjenih serija iz doza pre/posle ("Danas 2 serije manje zbog umora").
 */
data class TodayAdjustment(
    val reason: ReasonCode,
    val args: Map<String, String> = emptyMap(),
)

/** Sve što "Danas" prikazuje, pored činjenica za `resolveNextAction`. */
data class TodayView(
    val date: LocalDate,
    val cycle: TodayCycle?,
    val day: TodayDay?,
    val adjustments: List<TodayAdjustment>,
    val nextTrainingDate: LocalDate?,
    /** Prvi dan testa od danas nadalje (ruta "Retest"). */
    val nextTestDate: LocalDate?,
    /** Ciklus za evaluaciju: aktivan ciklus u retestu ili poslednji završen ciklus makrociklusa. */
    val evaluationCycleId: Long?,
    val macrocyclePlannedEnd: LocalDate?,
    /** Otvoren predlog plana aktivnog ciklusa (`plan_version`); list "Potvrdi promenu" ga otvara (T059). */
    val openPlanVersionId: Long? = null,
    /** Ocena današnje provere spremnosti (T071); `null` kad check-in nije urađen. */
    val readiness: ReadinessStatus? = null,
)

/** Rezultat jednog čitanja: činjenice za resolver i prikaz, iz iste transakcije. */
data class TodayState(
    val snapshot: TodaySnapshot,
    val view: TodayView,
)
