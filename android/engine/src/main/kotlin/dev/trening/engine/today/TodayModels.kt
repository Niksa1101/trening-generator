@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.today

import dev.trening.engine.model.Coded
import dev.trening.engine.model.CycleStatus
import dev.trening.engine.model.DayType
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.MacrocycleStatus
import dev.trening.engine.model.SessionStatus
import dev.trening.engine.model.WizardStep
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `resolveNextAction` (TECH 5.6, D101); implementacija u `ResolveNextAction.kt` (T024).

/** Otvoren predlog koji ceka potvrdu (vrsta = tabela predloga, prioritet iz DB 5.1; manji broj = vazniji). */
@Serializable
data class OpenProposal(
    val kind: String,
    val priority: Int,
)

/** Cinjenice za "Danas" (bez logike); pravi ih app iz baze (T060). */
@Serializable
data class TodaySnapshot(
    val unresolvedSafetyEvent: Boolean = false,
    val assessmentRequired: Boolean = false,
    val macrocycleStatus: MacrocycleStatus? = null,
    val cycleStatus: CycleStatus? = null,
    val wizardStep: WizardStep? = null,
    /** Tip danasnjeg planiranog dana; null = nema plana za danas. */
    val todayDayType: DayType? = null,
    val todaySessionStatus: SessionStatus? = null,
    val openProposals: List<OpenProposal> = emptyList(),
    val elbowMode: Boolean = false,
    /** Aktivno upozorenje lakta (baner; ne menja glavnu akciju). */
    val elbowWarning: Boolean = false,
    /** Treninzi juce ili prekjuce bez `sutradan` bol loga. */
    val missingMorningPainDates: List<LocalDate> = emptyList(),
    val checkInDone: Boolean = false,
    val postWorkoutDone: Boolean = false,
    val retestReady: Boolean = false,
    val cycleEndPending: Boolean = false,
    val nextTrainingDate: LocalDate? = null,
    val backupFailed: Boolean = false,
    val lastBackupSuccess: LocalDate? = null,
    val planChangedToday: Boolean = false,
    /** Početni test iz baterije dok još nema numeričkog plana. */
    val initialTestScheduled: Boolean = false,
    /** Datum kraja još otvorene početne baterije. Vodi na pregled nedelje i kad taj datum prođe. */
    val initialTestReviewDate: LocalDate? = null,
    val bridgeReviewDue: Boolean = false,
)

/** Glavna akcija "Danas", jedna (D101, pravila 1-12 redom). */
@Serializable
enum class NextActionKind(
    override val code: String,
) : Coded {
    @SerialName("safety_instructions")
    SAFETY_INSTRUCTIONS("safety_instructions"),

    @SerialName("assessment_required")
    ASSESSMENT_REQUIRED("assessment_required"),

    @SerialName("continue_setup")
    CONTINUE_SETUP("continue_setup"),

    @SerialName("continue_session")
    CONTINUE_SESSION("continue_session"),

    @SerialName("confirm_proposal")
    CONFIRM_PROPOSAL("confirm_proposal"),

    @SerialName("morning_pain_log")
    MORNING_PAIN_LOG("morning_pain_log"),

    @SerialName("readiness_check")
    READINESS_CHECK("readiness_check"),

    @SerialName("test")
    TEST("test"),

    @SerialName("start_session")
    START_SESSION("start_session"),

    @SerialName("post_workout")
    POST_WORKOUT("post_workout"),

    @SerialName("retest_or_evaluation")
    RETEST_OR_EVALUATION("retest_or_evaluation"),

    @SerialName("rest")
    REST("rest"),
}

/** Baner iznad glavne akcije; nikad je ne menja. */
@Serializable
enum class BannerKind(
    override val code: String,
) : Coded {
    @SerialName("backup_failed")
    BACKUP_FAILED("backup_failed"),

    @SerialName("backup_overdue")
    BACKUP_OVERDUE("backup_overdue"),

    @SerialName("elbow_warning")
    ELBOW_WARNING("elbow_warning"),

    @SerialName("plan_changed")
    PLAN_CHANGED("plan_changed"),
}

/** Rezultat: jedna akcija sa argumentima (tekst u `:app`) i baneri. */
@Serializable
data class NextAction(
    val kind: NextActionKind,
    val args: Map<String, String> = emptyMap(),
    val banners: List<BannerKind> = emptyList(),
)
