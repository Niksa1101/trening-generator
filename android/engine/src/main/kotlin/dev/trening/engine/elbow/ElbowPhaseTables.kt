package dev.trening.engine.elbow

import dev.trening.engine.formula.normalize
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.Pct
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Tabele lakat rezima: L0-L4 (Sistem 13.2) i P0-P4 (Sistem 13.6); PRD F7.2-F7.6, D5 (start L0/P0). Port `elbow/phases.ts`.
// Opsezi iz tabele ("65-70%", "20-30s", "3-5 pon.", "85% -> 100% +5%/ned.") rastu po nedelji u fazi:
// prva vrednost u prvoj nedelji faze, sledeca u drugoj..., poslednja ostaje (D37-engine).

/** Minimalno trajanje svake L i P faze (nedelje, Sistem 13.2 / 13.6). */
const val PHASE_MIN_WEEKS: Int = 2

/** Pravilo bola: minimalno trajanje u danima (TECH 4.6). */
const val PHASE_MIN_DAYS: Int = 14

/** Vrednost opsega za nedelju u fazi (0...); poslednja vrednost ostaje, negativna nedelja daje prvu. */
fun <T> byWeek(
    values: List<T>,
    weekInPhase: Int,
): T = values[weekInPhase.coerceIn(0, values.size - 1)]

/** Top serije koje faza zabranjuje: sve (L0-L2) ili samo >= 90% (L3). */
@Serializable
enum class TopBan {
    @SerialName("sve")
    SVE,

    @SerialName("od90")
    OD_90,
}

/** Zabrane faze (Sistem 13.2, 13.5). */
@Serializable
data class ElbowForbidden(
    /** Apsolutni zgib (13.5: izbaciti do L4; L4: dok L4 ne prodje). */
    val az: Boolean,
    /** "x MAX" i lestvice do otkaza. */
    val max: Boolean,
    val top: TopBan?,
    val myo: Boolean,
    val chinUp: Boolean,
    val skullcrusher: Boolean,
    /** EMOM interval < 60s (posle faktora pauze). */
    val emomUnder60: Boolean,
    /** Minimalne pauze u blokovima sa vucom. */
    val minRestOnPull: Boolean,
    /**
     * Bottom hold (BH) u visu izmedju delova serije (Zimski MAXXING, D69-engine): pun opruzen lakat pod tezinom tela +
     * stisak; u L0-L1 postaje top hold (TH, izometrija, Sistem 13.5).
     */
    val bottomHold: Boolean,
)

/** V faktor po obrascu: serije x V, vrh x sqrt(V). Propadanje ide svojim tokom (P). */
@Serializable
data class ElbowVolume(
    val vuca: Double,
    val potisak: Double,
    val noge: Double,
)

/** Parametri jedne L faze (red tabele Sistema 13.2). */
@Serializable
data class ElbowPhaseParams(
    val phase: ElbowPhase,
    val title: String,
    val volume: ElbowVolume,
    /** I plafon vuce po nedelji u fazi. */
    val pullCap: List<Pct>,
    /** I plafon skleka (potisak bez porodice propadanja). */
    val pushCap: Pct,
    /** F vuca: najvise dana nedeljno (nikad 2 zaredom, `validateSchedule`). */
    val maxPullDays: Int,
    /** Faktor pauze (i EMOM intervala). */
    val restFactor: Double,
    val forbidden: ElbowForbidden,
    /** Zamene 13.5 (chin-up, siroki, skullcrusher, zgib < 8 sa gumom) vaze u L0-L2. */
    val substitutions: Boolean,
    /** Bez otkaza: ponavljanja u rezervi (informativno). */
    val reserve: String?,
)

private val L01_FORBIDDEN =
    ElbowForbidden(
        az = true,
        max = true,
        top = TopBan.SVE,
        myo = true,
        chinUp = true,
        skullcrusher = true,
        emomUnder60 = true,
        minRestOnPull = true,
        bottomHold = true,
    )

private val NONE_FORBIDDEN =
    ElbowForbidden(
        az = false,
        max = false,
        top = null,
        myo = false,
        chinUp = false,
        skullcrusher = false,
        emomUnder60 = false,
        minRestOnPull = false,
        bottomHold = false,
    )

/** Sistem 13.2 (tabela "Polazne vrednosti i faze"). */
val ELBOW_PHASE_TABLE: Map<ElbowPhase, ElbowPhaseParams> =
    listOf(
        ElbowPhaseParams(
            phase = ElbowPhase.L0,
            title = "Uvod",
            volume = ElbowVolume(vuca = 0.5, potisak = 0.7, noge = 1.0),
            pullCap = listOf(0.6),
            pushCap = 0.7,
            maxPullDays = 3,
            restFactor = 1.5,
            forbidden = L01_FORBIDDEN,
            substitutions = true,
            reserve = "2–3 pon. u rezervi",
        ),
        ElbowPhaseParams(
            phase = ElbowPhase.L1,
            title = "Frekvencija",
            volume = ElbowVolume(vuca = 0.6, potisak = 0.8, noge = 1.0),
            pullCap = listOf(0.6),
            pushCap = 0.75,
            maxPullDays = 4,
            restFactor = 1.5,
            forbidden = L01_FORBIDDEN,
            substitutions = true,
            reserve = "2–3 pon. u rezervi",
        ),
        ElbowPhaseParams(
            phase = ElbowPhase.L2,
            title = "Volumen",
            volume = ElbowVolume(vuca = 0.8, potisak = 0.9, noge = 1.0),
            pullCap = listOf(0.65, 0.7),
            pushCap = 0.8,
            maxPullDays = 4,
            restFactor = 1.25,
            forbidden = NONE_FORBIDDEN.copy(az = true, max = true, top = TopBan.SVE, myo = true),
            substitutions = true,
            reserve = null,
        ),
        ElbowPhaseParams(
            phase = ElbowPhase.L3,
            title = "Gustina",
            volume = ElbowVolume(vuca = 0.9, potisak = 1.0, noge = 1.0),
            pullCap = listOf(0.7, 0.75),
            pushCap = 0.9,
            maxPullDays = 4,
            restFactor = 1.0,
            forbidden = NONE_FORBIDDEN.copy(az = true, max = true, top = TopBan.OD_90),
            substitutions = false,
            reserve = null,
        ),
        ElbowPhaseParams(
            phase = ElbowPhase.L4,
            title = "Intenzitet",
            volume = ElbowVolume(vuca = 1.0, potisak = 1.0, noge = 1.0),
            // 85% -> 100% (+5%/ned.); posle toga plafon 100% (PRD F7.11).
            pullCap = listOf(0.85, 0.9, 0.95, 1.0),
            pushCap = 1.0,
            maxPullDays = 4,
            restFactor = 1.0,
            // AZ tek kad L4 prodje (min. trajanje bez vracanja, `azAllowed`).
            forbidden = NONE_FORBIDDEN.copy(az = true),
            substitutions = false,
            reserve = null,
        ),
    ).associateBy { it.phase }

fun elbowParams(phase: ElbowPhase): ElbowPhaseParams = ELBOW_PHASE_TABLE.getValue(phase)

/** I plafon vuce za nedelju u fazi. */
fun pullCapFor(
    phase: ElbowPhase,
    weekInPhase: Int,
): Pct = normalize(byWeek(elbowParams(phase).pullCap, weekInPhase))

/** AZ: zabranjen do L4 i u L4 dok faza ne prodje (min. trajanje), Sistem 13.2 / 13.5. */
fun azAllowed(
    phase: ElbowPhase,
    weekInPhase: Int,
): Boolean = phase == ElbowPhase.L4 && weekInPhase >= PHASE_MIN_WEEKS

// ---------------------------------------------------------------------------
// P faze (Sistem 13.6)
// ---------------------------------------------------------------------------

/** Doziranje zamene za samostalne serije propadanja (ravne/tempo/top/silazne/myo). */
@Serializable
sealed interface StandaloneDose {
    /** Trajanje u sekundama po nedelji u fazi. */
    @Serializable
    @SerialName("sec")
    data class Sec(
        val values: List<Int>,
    ) : StandaloneDose

    /** Ponavljanja po nedelji u fazi. */
    @Serializable
    @SerialName("reps")
    data class Reps(
        val values: List<Int>,
    ) : StandaloneDose

    /** Po formuli plana (% od baze). */
    @Serializable
    @SerialName("formula")
    data object Formula : StandaloneDose
}

/** Zamena po formuli (% iz plana od baze x faktor), u kombinacijama i semama. */
@Serializable
data class FormulaReplacement(
    val exercise: ExerciseCode,
    val base: TestCode,
    val pctFactor: Double,
)

/** Zamena za samostalne serije propadanja. */
@Serializable
data class StandaloneReplacement(
    val exercise: ExerciseCode,
    val dose: StandaloneDose,
    val rest: RestSpec?,
    val note: String?,
)

/** Parametri jedne P faze (red tabele Sistema 13.6). */
@Serializable
data class DipsPhaseParams(
    val phase: DipsPhase,
    val title: String,
    /** Samostalne serije propadanja -> pred-vezba faze. */
    val standalone: StandaloneReplacement,
    /** Propadanje u supersetu, kompleksu, EMOM-u, talasu, piramidi, lestvici... */
    val combined: FormulaReplacement,
    /** Plafon za propadanje sa gumom (P3) / povratak propadanja (P4, po nedelji; posle toga L pravila). */
    val cap: List<Pct>?,
    /** Faktor pauze samostalnog bloka propadanja (P3 x1.25). */
    val restFactor: Double,
)

/** P0-P2 kad nema maxa P (D5 / PRD F2.6): od S x 0.8. */
val NARROW_INCLINE: FormulaReplacement =
    FormulaReplacement(ExerciseCode.USKI_INCLINE_SKLEK, TestCode.S, 0.8)

val NARROW_PUSHUP: FormulaReplacement =
    FormulaReplacement(ExerciseCode.USKI_SKLEK, TestCode.S, 0.8)

/** Sistem 13.6 (tabela "Tok za propadanje"). */
val DIPS_PHASE_TABLE: Map<DipsPhase, DipsPhaseParams> =
    listOf(
        DipsPhaseParams(
            phase = DipsPhase.P0,
            title = "bez propadanja",
            standalone =
                StandaloneReplacement(
                    exercise = ExerciseCode.ZADRZAJ_GORE_PROPADANJE,
                    dose = StandaloneDose.Sec(listOf(20, 30)),
                    rest = RestSpec.Fiksna(sec = 60, maxSec = 90),
                    note = "uz to: ekstenzija tricepsa sa gumom 3 × 15–20, lagano",
                ),
            combined = NARROW_INCLINE,
            cap = null,
            restFactor = 1.0,
        ),
        DipsPhaseParams(
            phase = DipsPhase.P1,
            title = "izometrija pod uglom",
            standalone =
                StandaloneReplacement(
                    exercise = ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE,
                    dose = StandaloneDose.Sec(listOf(10, 20)),
                    rest = RestSpec.Fiksna(sec = 90),
                    note = "lakat ~30–45° pregiba; uz to zadržaj gore 30–45s",
                ),
            combined = NARROW_PUSHUP,
            cap = null,
            restFactor = 1.0,
        ),
        DipsPhaseParams(
            phase = DipsPhase.P2,
            title = "negativi, kratak opseg",
            standalone =
                StandaloneReplacement(
                    exercise = ExerciseCode.NEGATIV_PROPADANJE,
                    dose = StandaloneDose.Reps(listOf(3, 4, 5)),
                    rest = RestSpec.Fiksna(sec = 120),
                    note = "spuštanje 3–4s do ~60–90° u laktu, gore uz pomoć nogu/gume",
                ),
            combined = NARROW_PUSHUP,
            cap = null,
            restFactor = 1.0,
        ),
        DipsPhaseParams(
            phase = DipsPhase.P3,
            title = "pun pokret sa gumom",
            standalone =
                StandaloneReplacement(
                    exercise = ExerciseCode.PROPADANJE_GUMA,
                    dose = StandaloneDose.Formula,
                    rest = null,
                    note = "tempo 30X0, do 90° u laktu",
                ),
            combined = FormulaReplacement(ExerciseCode.PROPADANJE_GUMA, TestCode.P_GUMA, 1.0),
            cap = listOf(0.5),
            restFactor = 1.25,
        ),
        DipsPhaseParams(
            phase = DipsPhase.P4,
            title = "propadanje bez gume",
            standalone =
                StandaloneReplacement(
                    exercise = ExerciseCode.PROPADANJE,
                    dose = StandaloneDose.Formula,
                    rest = null,
                    note = null,
                ),
            combined = FormulaReplacement(ExerciseCode.PROPADANJE, TestCode.P, 1.0),
            // 60 -> 70 -> 80% -> pun plan po L pravilima (plafon skleka).
            cap = listOf(0.6, 0.7, 0.8),
            restFactor = 1.0,
        ),
    ).associateBy { it.phase }

fun dipsParams(phase: DipsPhase): DipsPhaseParams = DIPS_PHASE_TABLE.getValue(phase)

/** Bench dips i propadanje na sipci se vracaju tek kad je P4 stabilan 2 nedelje. */
fun fullDipsAllowed(
    phase: DipsPhase,
    weekInPhase: Int,
): Boolean = phase == DipsPhase.P4 && weekInPhase >= PHASE_MIN_WEEKS

fun elbowIndex(phase: ElbowPhase): Int = phase.ordinal

fun dipsIndex(phase: DipsPhase): Int = phase.ordinal
