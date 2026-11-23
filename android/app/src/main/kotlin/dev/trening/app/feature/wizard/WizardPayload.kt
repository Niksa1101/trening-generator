package dev.trening.app.feature.wizard

import dev.trening.engine.catalog.getExercise
import dev.trening.engine.injury.Restriction
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Goal
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.RestrictionKind
import dev.trening.engine.model.Schedule
import dev.trening.engine.model.ScheduleDay
import dev.trening.engine.model.ScheduleSlot
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.ThyroidStatus
import dev.trening.engine.model.ToleratedVolume
import dev.trening.engine.periodization.Priorities
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Svi odgovori wizarda; to je `wizard_draft.payload_json` (D103, D181). Nista se ne upisuje u profil, ogranicenja
 * ni tolerisane doze dok T075 ne potvrdi predlog (jedna transakcija), pa odustajanje ne ostavlja tragove.
 *
 * Svako polje ima podrazumevanu vrednost i JSON ignorise nepoznata polja, pa tiketi T064 i T075 samo dodaju
 * polja na kraj (bez migracije nacrta).
 */
@Serializable
data class WizardPayload(
    val goals: GoalsAnswers = GoalsAnswers(),
    /** Proporcije koje je korisnik izmenio; `null` = vaze predlozene iz odgovora (zbir je uvek 100). */
    val priorityEdits: Map<Goal, Int>? = null,
    val state: StateAnswers = StateAnswers(),
    /** Samo uz lakat rezim; po jedan red po vezbi, redosled kao u [ToleratedExercises.all]. */
    val tolerated: List<ToleratedEntry> = emptyList(),
    /** Koraci iz T064 (D188). */
    val equipment: EquipmentAnswers = EquipmentAnswers(),
    val muscles: MuscleAnswers = MuscleAnswers(),
    val schedule: Map<ScheduleDay, ScheduleSlot> = ScheduleCheck.default,
    val horizon: HorizonAnswers = HorizonAnswers(),
    val firstGoal: Goal? = null,
    val extendHorizon: Boolean = false,
) {
    /** Prioriteti koji idu u plan: izmene korisnika ili predlog iz odgovora (PRD F13.2). */
    val priorities: Map<Goal, Int> get() = priorityEdits ?: WizardPriorities.suggested(goals)

    /** Redovi za `equipment_item` (T075). */
    val equipmentItems: List<EquipmentDraft> get() = equipment.items

    /** Mišićne grupe za `specialization_target` (T075): prazno dok korak `muscles` nije potvrđen (D188). */
    val specializationTargets: List<SpecializationDraft>
        get() =
            if (!muscles.confirmed) {
                emptyList()
            } else {
                MuscleGroup.entries.mapNotNull { group ->
                    muscles.shown[group]?.let { SpecializationDraft(group, it) }
                }
            }

    /** Raspored sa sva sedam dana (T075 ga upisuje u profil). */
    val resolvedSchedule: Schedule get() = ScheduleCheck.complete(schedule)

    /** Ogranicenja iz koraka `state` kao ulaz engine-a (T075 ih upisuje u `user_restriction`). */
    val restrictions: List<Restriction> get() = state.limitations.map { it.toRestriction() }

    /**
     * Tolerisane doze (izvor `wizard`): samo uz lakat rezim i samo za vezbe koje ogranicenja ne iskljucuju.
     * Hashimoto i ostali podaci o zdravlju ovde ne ucestvuju (PRD F13.3).
     */
    val toleratedVolumes: List<ToleratedVolume>
        get() =
            if (!state.elbowInjury) {
                emptyList()
            } else {
                val allowed = ToleratedExercises.available(state).toSet()
                tolerated
                    .filter { it.exercise in allowed }
                    .map {
                        ToleratedVolume(
                            exercise = it.exercise,
                            repsPerSet = it.repsPerSet.takeIf { reps -> reps > 0 },
                            totalPerSession = it.totalPerSession.takeIf { total -> total > 0 },
                        )
                    }
            }
}

/** Opcioni nacin rada: PRD F13.2 "cilj odrzavanja ili napretka". */
@Serializable
enum class GoalMode {
    @SerialName("progress")
    PROGRESS,

    @SerialName("maintain")
    MAINTAIN,
}

/** Odgovori iz koraka `goals` (PRD F13.2). Nedostajuci odgovor znaci da pitanje nije odgovoreno. */
@Serializable
data class GoalsAnswers(
    val answers: Map<Goal, Int> = emptyMap(),
    /** Najvazniji cilj kad su ocene izjednacene (ili sve 0); `null` = balansirano / po redosledu odgovora. */
    val mostImportant: Goal? = null,
    /** Konkretan rezultat, slobodan tekst (npr. "15 zgibova"). */
    val targetText: String = "",
    /** Datum kako ga je korisnik ukucao (`d.M.gggg`); parsira ga [TargetDate]. */
    val targetDateText: String = "",
    val preferredTests: Set<TestCode> = emptySet(),
    val mode: GoalMode? = null,
) {
    val allAnswered: Boolean get() = Goal.entries.all { it in answers }

    /** Sve ocene su 0 (PRD F13.2: tada se pita samo koji je cilj najvazniji). */
    val allZero: Boolean get() = answers.values.sum() == 0
}

/** Odgovori iz koraka `state`. */
@Serializable
data class StateAnswers(
    val limitations: Set<Limitation> = emptySet(),
    /** Lekar je zabranio ili ogranicio trening (`training_profile.medical_training_restriction`). */
    val medicalRestriction: Boolean = false,
    val elbowInjury: Boolean = false,
    /** Samo kontekst (PRD F13.3); ne ulazi ni u jedan racun. */
    val hashimoto: Boolean = false,
    val thyroidStatus: ThyroidStatus? = null,
)

/** Jedna tolerisana doza; 0 znaci "nije uneto" (D181). Najmanje jedna vrednost je pozitivna. */
@Serializable
data class ToleratedEntry(
    val exercise: ExerciseCode,
    val repsPerSet: Int = 0,
    val totalPerSession: Int = 0,
)

/** Poznata ogranicenja iz F13.3, na jednostavnom jeziku; svako se pretvara u jedno `user_restriction` pravilo. */
@Serializable
enum class Limitation {
    @SerialName("no_hang")
    NO_HANG,

    @SerialName("no_dips")
    NO_DIPS,

    @SerialName("no_pushups")
    NO_PUSHUPS,

    @SerialName("no_pullups")
    NO_PULLUPS,

    @SerialName("no_legs")
    NO_LEGS,

    ;

    fun toRestriction(): Restriction =
        when (this) {
            NO_HANG -> Restriction(RestrictionKind.FORBID_HANG)
            NO_DIPS -> Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.PROPADANJE)
            NO_PUSHUPS -> Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.SKLEK)
            NO_PULLUPS -> Restriction(RestrictionKind.FORBID_FAMILY, family = ExerciseFamily.ZGIB)
            NO_LEGS -> Restriction(RestrictionKind.FORBID_PATTERN, pattern = Pattern.NOGE)
        }

    /** `true` ako ogranicenje iskljucuje vezbu [code]. */
    fun excludes(code: ExerciseCode): Boolean {
        val exercise = getExercise(code)
        return when (this) {
            NO_HANG -> exercise.hang
            NO_DIPS -> exercise.family == ExerciseFamily.PROPADANJE
            NO_PUSHUPS -> exercise.family == ExerciseFamily.SKLEK
            NO_PULLUPS -> exercise.family == ExerciseFamily.ZGIB
            NO_LEGS -> exercise.pattern == Pattern.NOGE
        }
    }
}

/** Vezbe za korak `tolerated` (laktovi): vuca i potisak koji opterecuju lakat (PRD F7.4). */
object ToleratedExercises {
    val all: List<ExerciseCode> =
        listOf(
            ExerciseCode.ZGIB,
            ExerciseCode.NEUTRALNI_ZGIB,
            ExerciseCode.CHIN_UP,
            ExerciseCode.AUSTRALIJSKI_ZGIB,
            ExerciseCode.PROPADANJE,
            ExerciseCode.PROPADANJE_NA_SIPCI,
            ExerciseCode.SKLEK,
            ExerciseCode.INCLINE_SKLEK,
        )

    /** Vezbe koje ogranicenja iz [state] ne iskljucuju. */
    fun available(state: StateAnswers): List<ExerciseCode> =
        all.filter { code -> state.limitations.none { it.excludes(code) } }
}

/** JSON oblik nacrta: stabilan redosled polja i `ignoreUnknownKeys` (D181). */
object WizardPayloadCodec {
    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    fun encode(payload: WizardPayload): String = json.encodeToString(WizardPayload.serializer(), payload)

    /** Pokvaren ili prazan JSON daje prazne odgovore (korisnik ih ponovo unosi), nikad izuzetak. */
    fun decode(text: String): WizardPayload =
        runCatching { json.decodeFromString(WizardPayload.serializer(), text) }.getOrDefault(WizardPayload())
}

/** Sve ocene su celi brojevi 0-4 (engine ih ponovo proverava). */
internal fun GoalsAnswers.withAnswer(
    goal: Goal,
    value: Int,
): GoalsAnswers = copy(answers = answers + (goal to value.coerceIn(Priorities.ANSWER_MIN, Priorities.ANSWER_MAX)))
