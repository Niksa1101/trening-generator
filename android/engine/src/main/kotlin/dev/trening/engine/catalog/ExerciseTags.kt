package dev.trening.engine.catalog

import dev.trening.engine.model.Coded
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// v2 podaci kataloga (T026): misicni tagovi, oprema, klasifikacija tkiva (PRD F17, F20) i dozvole po L/P fazi.
// `tagsFor` je iscrpan `when` nad `ExerciseCode`: nova vezba se ne prevodi dok nema v2 podatke.
// Dozvole faza se izvode iz tabela lakat rezima (Sistem 13.2, 13.5, 13.6, PRD F8.4) u `allowedElbowPhases` /
// `allowedDipsPhases`; ovde nema broja iz tabela (V, I, pauze), samo pitanje "sme li vezba u fazu".

/** Tkivo koje vezba opterecuje (PRD F17: zamene, rehab, decline sklek, lateral raise se klasifikuju po tkivu). */
@Serializable
enum class Tissue(
    override val code: String,
) : Coded {
    /** Spoljna strana lakta: ekstenzori podlaktice (teniski lakat), nathvat i jak stisak. */
    @SerialName("elbow_outer")
    ELBOW_OUTER("elbow_outer"),

    /** Unutrasnja strana lakta: fleksori podlaktice (golferski lakat), podhvat. */
    @SerialName("elbow_inner")
    ELBOW_INNER("elbow_inner"),

    /** Zadnja strana lakta: triceps i olekranon, duboki pregib pod teretom (propadanje). */
    @SerialName("elbow_posterior")
    ELBOW_POSTERIOR("elbow_posterior"),

    @SerialName("shoulder")
    SHOULDER("shoulder"),

    /** Zglob saka i stisak (vis, oslonac na saci). */
    @SerialName("wrist_grip")
    WRIST_GRIP("wrist_grip"),

    @SerialName("knee")
    KNEE("knee"),

    @SerialName("hip")
    HIP("hip"),

    @SerialName("lower_back")
    LOWER_BACK("lower_back"),

    @SerialName("ankle_foot")
    ANKLE_FOOT("ankle_foot"),
}

/** Koliko vezba opterecuje tkivo (relativno, za validator i budzet; ne zamenjuje bol pravilo). */
@Serializable
enum class LoadLevel(
    override val code: String,
) : Coded {
    @SerialName("low")
    LOW("low"),

    @SerialName("moderate")
    MODERATE("moderate"),

    @SerialName("high")
    HIGH("high"),
}

/** Opterecenje jednog tkiva. */
@Serializable
data class TissueLoad(
    val tissue: Tissue,
    val level: LoadLevel,
)

/** Kako se doza vezbe odredjuje mimo % od maxa baze. */
@Serializable
enum class LoadParam(
    override val code: String,
) : Coded {
    /** Telesna tezina: doza iz % od baze (`defaultBase`) ili fiksna (vreme, tekst). */
    @SerialName("none")
    NONE("none"),

    /** Spoljna tezina u gramima po bucici (odrucenje bucicama); bez max testa i bez % od maxa. */
    @SerialName("external_g")
    EXTERNAL_G("external_g"),

    /** Visina oslonca u cm (decline sklek); uz identifikator varijante, kalibrise se, ne racuna iz S. */
    @SerialName("support_height_cm")
    SUPPORT_HEIGHT_CM("support_height_cm"),
}

/** v2 podaci jedne vezbe, spojeni u `Exercise` pri inicijalizaciji kataloga. */
internal data class ExerciseTags(
    val direct: List<MuscleGroup>,
    val indirect: List<MuscleGroup> = emptyList(),
    val equipment: List<EquipmentKind> = emptyList(),
    val tissues: List<TissueLoad>,
)

private typealias M = MuscleGroup
private typealias Eq = EquipmentKind
private typealias T = Tissue
private typealias L = LoadLevel

private infix fun Tissue.at(level: LoadLevel) = TissueLoad(this, level)

private fun tags(
    direct: List<M>,
    indirect: List<M>,
    equipment: List<Eq>,
    vararg tissues: TissueLoad,
) = ExerciseTags(direct, indirect, equipment, tissues.toList())

private val PULL_INDIRECT = listOf(M.UPPER_BACK, M.DELT_REAR, M.FOREARM, M.CORE)

/** Vuca u visu (hvat odredjuje koje tkivo nosi vise). */
private fun pullUp(
    outer: LoadLevel,
    inner: LoadLevel,
    shoulder: LoadLevel = L.MODERATE,
) = tags(
    listOf(M.LATS, M.BICEPS),
    PULL_INDIRECT,
    listOf(Eq.PULLUP_BAR),
    T.ELBOW_OUTER at outer,
    T.ELBOW_INNER at inner,
    T.SHOULDER at shoulder,
    T.WRIST_GRIP at L.HIGH,
)

/** Australijski zgib (niska sipka, manji deo telesne tezine). */
private fun rowTags(
    outer: LoadLevel,
    inner: LoadLevel,
) = tags(
    listOf(M.LATS, M.UPPER_BACK),
    listOf(M.BICEPS, M.DELT_REAR, M.FOREARM, M.CORE),
    listOf(Eq.LOW_BAR),
    T.ELBOW_OUTER at outer,
    T.ELBOW_INNER at inner,
    T.SHOULDER at L.LOW,
    T.WRIST_GRIP at L.MODERATE,
)

private fun hangCore(vararg direct: M) =
    tags(
        direct.toList(),
        listOf(M.FOREARM, M.LATS).filter { it !in direct },
        listOf(Eq.PULLUP_BAR),
        T.WRIST_GRIP at L.HIGH,
        T.SHOULDER at L.MODERATE,
        T.ELBOW_INNER at L.MODERATE,
        T.ELBOW_OUTER at L.MODERATE,
        T.LOWER_BACK at L.LOW,
    )

private fun floorCore(
    direct: List<M>,
    vararg tissues: TissueLoad,
) = tags(direct, listOf(M.CORE).filter { it !in direct }, emptyList(), *tissues)

/** v2 podaci svake vezbe iz kataloga (iscrpno). */
internal fun tagsFor(code: ExerciseCode): ExerciseTags =
    when (code) {
        // vuca
        ExerciseCode.ZGIB -> pullUp(outer = L.HIGH, inner = L.MODERATE)
        ExerciseCode.NEUTRALNI_ZGIB -> pullUp(outer = L.MODERATE, inner = L.MODERATE)
        ExerciseCode.SIROKI_NEUTRALNI_ZGIB -> pullUp(outer = L.HIGH, inner = L.MODERATE, shoulder = L.HIGH)
        ExerciseCode.CHIN_UP -> pullUp(outer = L.LOW, inner = L.HIGH)
        ExerciseCode.APSOLUTNI_ZGIB -> pullUp(outer = L.HIGH, inner = L.HIGH, shoulder = L.HIGH)
        ExerciseCode.AUSTRALIJSKI_ZGIB -> rowTags(outer = L.MODERATE, inner = L.LOW)
        ExerciseCode.AUSTRALIJSKI_CHIN_UP -> rowTags(outer = L.LOW, inner = L.MODERATE)
        // porodica propadanja
        ExerciseCode.PROPADANJE ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.DIP_BARS),
                T.ELBOW_POSTERIOR at L.HIGH,
                T.SHOULDER at L.HIGH,
                T.ELBOW_INNER at L.MODERATE,
            )
        ExerciseCode.PROPADANJE_NA_SIPCI ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.PULLUP_BAR),
                T.ELBOW_POSTERIOR at L.HIGH,
                T.SHOULDER at L.HIGH,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.BENCH_DIPS ->
            tags(
                listOf(M.TRICEPS),
                listOf(M.DELT_FRONT, M.CHEST),
                listOf(Eq.SUPPORT),
                T.ELBOW_POSTERIOR at L.HIGH,
                T.SHOULDER at L.HIGH,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.SKULLCRUSHER ->
            tags(
                listOf(M.TRICEPS),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.LOW_BAR),
                T.ELBOW_POSTERIOR at L.HIGH,
                T.ELBOW_INNER at L.HIGH,
                T.SHOULDER at L.MODERATE,
            )
        // sklek varijante
        ExerciseCode.SKLEK ->
            tags(
                listOf(M.CHEST, M.TRICEPS, M.DELT_FRONT),
                listOf(M.CORE),
                emptyList(),
                T.SHOULDER at L.MODERATE,
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.INCLINE_SKLEK ->
            tags(
                listOf(M.CHEST, M.TRICEPS),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.SUPPORT),
                T.SHOULDER at L.LOW,
                T.ELBOW_POSTERIOR at L.LOW,
                T.WRIST_GRIP at L.LOW,
            )
        ExerciseCode.DECLINE_SKLEK ->
            tags(
                listOf(M.CHEST_UPPER, M.DELT_FRONT, M.TRICEPS),
                listOf(M.CHEST, M.CORE),
                listOf(Eq.SUPPORT),
                T.SHOULDER at L.HIGH,
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.WRIST_GRIP at L.HIGH,
            )
        ExerciseCode.PIKE_SKLEK ->
            tags(
                listOf(M.DELT_FRONT, M.TRICEPS),
                listOf(M.CHEST_UPPER, M.CORE),
                emptyList(),
                T.SHOULDER at L.HIGH,
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.USKI_SKLEK ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                emptyList(),
                T.ELBOW_POSTERIOR at L.HIGH,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.USKI_INCLINE_SKLEK ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.SUPPORT),
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.SHOULDER at L.LOW,
                T.WRIST_GRIP at L.LOW,
            )
        // pred-vezbe P0-P3
        ExerciseCode.ZADRZAJ_GORE_PROPADANJE ->
            tags(
                listOf(M.TRICEPS, M.DELT_FRONT),
                listOf(M.CHEST, M.CORE),
                listOf(Eq.DIP_BARS),
                T.ELBOW_POSTERIOR at L.LOW,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.DIP_BARS),
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.EKSTENZIJA_TRICEPSA_GUMA ->
            tags(
                listOf(M.TRICEPS),
                emptyList(),
                listOf(Eq.BAND),
                T.ELBOW_POSTERIOR at L.LOW,
                T.WRIST_GRIP at L.LOW,
            )
        ExerciseCode.NEGATIV_PROPADANJE ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.DIP_BARS),
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        ExerciseCode.PROPADANJE_GUMA ->
            tags(
                listOf(M.TRICEPS, M.CHEST),
                listOf(M.DELT_FRONT, M.CORE),
                listOf(Eq.DIP_BARS, Eq.BAND),
                T.ELBOW_POSTERIOR at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
            )
        // burpi
        ExerciseCode.BURPI ->
            tags(
                listOf(M.QUADS, M.CHEST),
                listOf(M.TRICEPS, M.DELT_FRONT, M.CORE, M.GLUTES),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
                T.ELBOW_POSTERIOR at L.MODERATE,
            )
        ExerciseCode.BURPI_SA_SKLEKOM ->
            tags(
                listOf(M.QUADS, M.CHEST),
                listOf(M.TRICEPS, M.DELT_FRONT, M.CORE, M.GLUTES),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
                T.ELBOW_POSTERIOR at L.HIGH,
            )
        ExerciseCode.POLU_BURPI ->
            tags(
                listOf(M.QUADS, M.CORE),
                listOf(M.CHEST, M.TRICEPS, M.DELT_FRONT, M.GLUTES),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
                T.ELBOW_POSTERIOR at L.LOW,
            )
        ExerciseCode.POLU_BURPI_BEZ_SKLEKA ->
            tags(
                listOf(M.QUADS, M.CORE),
                listOf(M.GLUTES, M.DELT_FRONT),
                emptyList(),
                T.KNEE at L.LOW,
                T.WRIST_GRIP at L.LOW,
                T.SHOULDER at L.LOW,
            )
        // noge
        ExerciseCode.BUGARSKI_CUCANJ ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.HAMSTRINGS, M.CORE, M.CALVES),
                listOf(Eq.SUPPORT),
                T.KNEE at L.HIGH,
                T.HIP at L.MODERATE,
                T.ANKLE_FOOT at L.MODERATE,
            )
        ExerciseCode.CUCANJ ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.HAMSTRINGS, M.CORE, M.CALVES),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.HIP at L.MODERATE,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.SKOK_CUCANJ ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.CALVES, M.HAMSTRINGS, M.CORE),
                emptyList(),
                T.KNEE at L.HIGH,
                T.ANKLE_FOOT at L.HIGH,
                T.HIP at L.MODERATE,
            )
        ExerciseCode.ZAKORAK ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.HAMSTRINGS, M.CALVES, M.CORE),
                listOf(Eq.SUPPORT),
                T.KNEE at L.MODERATE,
                T.HIP at L.MODERATE,
            )
        ExerciseCode.ISKORAK ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.HAMSTRINGS, M.CALVES, M.CORE),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.HIP at L.MODERATE,
            )
        ExerciseCode.SKOK_ISKORAK ->
            tags(
                listOf(M.QUADS, M.GLUTES),
                listOf(M.HAMSTRINGS, M.CALVES, M.CORE),
                emptyList(),
                T.KNEE at L.HIGH,
                T.ANKLE_FOOT at L.HIGH,
                T.HIP at L.MODERATE,
            )
        ExerciseCode.GLUTE_BRIDGE ->
            tags(
                listOf(M.GLUTES),
                listOf(M.HAMSTRINGS, M.CORE),
                emptyList(),
                T.LOWER_BACK at L.LOW,
                T.HIP at L.LOW,
            )
        ExerciseCode.GLUTE_BRIDGE_1N ->
            tags(
                listOf(M.GLUTES),
                listOf(M.HAMSTRINGS, M.CORE),
                emptyList(),
                T.LOWER_BACK at L.LOW,
                T.HIP at L.MODERATE,
            )
        ExerciseCode.GLUTE_LEVER ->
            tags(
                listOf(M.GLUTES),
                listOf(M.HAMSTRINGS, M.CORE),
                emptyList(),
                T.HIP at L.MODERATE,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.HAMSTRING_LEVER ->
            tags(
                listOf(M.HAMSTRINGS),
                listOf(M.GLUTES, M.CALVES),
                emptyList(),
                T.HIP at L.MODERATE,
                T.KNEE at L.LOW,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.HAMSTRING_LEVER_1N ->
            tags(
                listOf(M.HAMSTRINGS),
                listOf(M.GLUTES, M.CALVES),
                emptyList(),
                T.HIP at L.MODERATE,
                T.KNEE at L.MODERATE,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.WALL_SIT ->
            tags(
                listOf(M.QUADS),
                listOf(M.GLUTES, M.CORE),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.HIP at L.LOW,
            )
        // ABS
        ExerciseCode.CRUNCH -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.LOW)
        ExerciseCode.REVERSE_CRUNCH -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.LOW, T.HIP at L.LOW)
        ExerciseCode.PLANK_PODLAKTICE ->
            tags(
                listOf(M.CORE),
                listOf(M.DELT_FRONT, M.GLUTES),
                emptyList(),
                T.SHOULDER at L.LOW,
                T.ELBOW_POSTERIOR at L.LOW,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.BOCNI_PLANK ->
            tags(
                listOf(M.CORE),
                listOf(M.DELT_SIDE, M.GLUTES),
                emptyList(),
                T.SHOULDER at L.MODERATE,
                T.ELBOW_POSTERIOR at L.LOW,
                T.LOWER_BACK at L.LOW,
            )
        ExerciseCode.DEAD_BUG -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.LOW, T.HIP at L.LOW)
        ExerciseCode.HOLLOW_HOLD -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.LOW, T.HIP at L.LOW)
        ExerciseCode.RUSSIAN_TWIST -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.MODERATE, T.HIP at L.LOW)
        ExerciseCode.PODIZANJE_NOGU_LEZECI -> floorCore(listOf(M.CORE), T.LOWER_BACK at L.MODERATE, T.HIP at L.LOW)
        ExerciseCode.PODIZANJE_NOGU_VIS -> hangCore(M.CORE)
        ExerciseCode.TOES_TO_BAR -> hangCore(M.CORE, M.LATS)
        // HIIT
        ExerciseCode.JUMPING_JACKS ->
            tags(
                listOf(M.CALVES, M.QUADS),
                listOf(M.DELT_SIDE, M.GLUTES),
                emptyList(),
                T.ANKLE_FOOT at L.MODERATE,
                T.KNEE at L.LOW,
            )
        ExerciseCode.HIGH_KNEES ->
            tags(
                listOf(M.QUADS, M.CALVES),
                listOf(M.CORE, M.GLUTES),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.ANKLE_FOOT at L.MODERATE,
                T.HIP at L.LOW,
            )
        ExerciseCode.MOUNTAIN_CLIMBERS ->
            tags(
                listOf(M.CORE, M.QUADS),
                listOf(M.DELT_FRONT, M.TRICEPS, M.CHEST),
                emptyList(),
                T.WRIST_GRIP at L.MODERATE,
                T.SHOULDER at L.LOW,
                T.ELBOW_POSTERIOR at L.LOW,
            )
        ExerciseCode.SKATER ->
            tags(
                listOf(M.GLUTES, M.QUADS),
                listOf(M.CALVES, M.CORE),
                emptyList(),
                T.KNEE at L.MODERATE,
                T.ANKLE_FOOT at L.MODERATE,
                T.HIP at L.MODERATE,
            )
        // tekst (rehab, prehab, mobilnost: nisko opterecenje, bez max testa)
        ExerciseCode.REHAB_PODLAKTICE ->
            tags(
                listOf(M.FOREARM),
                emptyList(),
                listOf(Eq.BAND),
                T.ELBOW_OUTER at L.LOW,
                T.ELBOW_INNER at L.LOW,
                T.WRIST_GRIP at L.LOW,
            )
        ExerciseCode.PREHAB_RAMENA ->
            tags(
                listOf(M.DELT_REAR, M.UPPER_BACK),
                emptyList(),
                listOf(Eq.BAND),
                T.SHOULDER at L.LOW,
            )
        ExerciseCode.MOBILNOST ->
            tags(
                emptyList(),
                emptyList(),
                emptyList(),
                T.SHOULDER at L.LOW,
                T.HIP at L.LOW,
            )
        // accessory (v2)
        ExerciseCode.ODRUCENJE_BUCICAMA ->
            tags(
                listOf(M.DELT_SIDE),
                listOf(M.DELT_FRONT, M.UPPER_BACK, M.FOREARM),
                listOf(Eq.DUMBBELL),
                T.SHOULDER at L.MODERATE,
                T.WRIST_GRIP at L.MODERATE,
                T.ELBOW_OUTER at L.LOW,
                T.ELBOW_INNER at L.LOW,
            )
    }

// --- dozvole po fazama (izvedene iz tabela lakat rezima)

/** Prva L faza u kojoj je vezba dozvoljena kao takva (u ranijim je zamenjena ili zabranjena). */
private val L3_FROM =
    setOf(
        ExerciseCode.SKULLCRUSHER, // 13.2 (L0-L1 zabranjen) + 13.5 (zamena L0-L2)
        ExerciseCode.CHIN_UP, // 13.2 (L0-L1) + 13.5 (L0-L2 neutralni zgib)
        ExerciseCode.SIROKI_NEUTRALNI_ZGIB, // 13.5 (L0-L2)
        ExerciseCode.AUSTRALIJSKI_CHIN_UP, // 13.5 (L0-L2)
    )

/**
 * L faze u kojima je vezba dozvoljena kao takva (inace je zabranjena ili je generator menja zamenom):
 * AZ tek u L4 (13.2, 13.5), skullcrusher / chin-up / siroki hvat od L3, burpi sa sklekom i pun burpi od L2
 * (PRD F8.4), vis u ABS/HIIT od L3 (PRD F8.4).
 */
internal fun allowedElbowPhases(exercise: Exercise): List<ElbowPhase> {
    val from =
        when {
            exercise.code == ExerciseCode.APSOLUTNI_ZGIB -> ElbowPhase.L4
            exercise.code in L3_FROM -> ElbowPhase.L3
            exercise.family == ExerciseFamily.BURPI && exercise.code != ExerciseCode.POLU_BURPI_BEZ_SKLEKA ->
                ElbowPhase.L2
            exercise.pattern == Pattern.CORE && exercise.hang -> ElbowPhase.L3
            else -> ElbowPhase.L0
        }
    return ElbowPhase.entries.filter { it >= from }
}

/**
 * P faze u kojima je vezba dozvoljena: porodica propadanja (13.6) tek u P4; pred-vezbe od faze u kojoj ih
 * tabela 13.6 uvodi (zadrzaj gore i guma P0, zadrzaj na pola puta P1, negativ P2, propadanje sa gumom P3).
 */
internal fun allowedDipsPhases(exercise: Exercise): List<DipsPhase> {
    val from =
        when {
            exercise.family == ExerciseFamily.PROPADANJE -> DipsPhase.P4
            exercise.code == ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE -> DipsPhase.P1
            exercise.code == ExerciseCode.NEGATIV_PROPADANJE -> DipsPhase.P2
            exercise.code == ExerciseCode.PROPADANJE_GUMA -> DipsPhase.P3
            else -> DipsPhase.P0
        }
    return DipsPhase.entries.filter { it >= from }
}

/** Nedelje stabilnosti u prvoj dozvoljenoj fazi pre nego sto vezba sme (13.6: bench dips i na sipci; 13.2: AZ u L4). */
internal fun entryStableWeeks(code: ExerciseCode): Int =
    when (code) {
        ExerciseCode.BENCH_DIPS, ExerciseCode.PROPADANJE_NA_SIPCI, ExerciseCode.APSOLUTNI_ZGIB -> ENTRY_STABLE_WEEKS
        else -> 0
    }

private const val ENTRY_STABLE_WEEKS = 2
