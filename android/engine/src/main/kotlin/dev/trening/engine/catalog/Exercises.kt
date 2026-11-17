package dev.trening.engine.catalog

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.DoseUnit
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Grip
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.fromCode
import kotlinx.serialization.Serializable

// Katalog vezbi: Sistem 3 (baze), 4, 7, 9, 12.1 (obrasci), 13.5-13.6 (zamene), PRD F8 (ABS/HIIT).
// Port `exercises.ts`. Redosled definicija je redosled TS kataloga (parity/catalog.json -> exerciseOrder).
// v2 polja (misicne grupe, oprema, tkivo, dozvole faza; T026) su u `Exercise` sa podrazumevanim vrednostima;
// podaci su u `ExerciseTags.kt`, a `EXERCISES` ih spaja pri inicijalizaciji (parity poredi samo legacy polja).

/** Definicija vezbe iz kataloga. Imena polja i vrednosti su isti kao u TS `ExerciseDef` (parity/catalog.json). */
@Serializable
data class Exercise(
    val code: ExerciseCode,
    /** Naziv za UI (sr, latinica). */
    val name: String,
    /** Obrazac (Sistem 12.1); `null` za tekstualne stavke. */
    val pattern: Pattern?,
    val family: ExerciseFamily,
    /** Podrazumevana baza (Sistem 3); `null` = fiksno / vreme / tekst. */
    val defaultBase: TestCode?,
    /** Hvat, gde je bitan za zamene 13.5. */
    val grip: Grip?,
    /** Vis na sipci (PRD F8.4: bez visa pre L3). */
    val hang: Boolean,
    /** Koristi sipku (vis, australijski, propadanje na sipci). */
    val bar: Boolean,
    /** "/n" podrazumevano (Sistem 7: bugarski, zakorak, iskorak...). */
    val perLeg: Boolean,
    val unit: DoseUnit,
    /** v2 (T026): misici koje vezba direktno radi (`muscle_group`). Prazno samo za `mobilnost`. */
    val directMuscles: List<MuscleGroup> = emptyList(),
    /** Misici koji rade kao pomocni (sinergisti, stabilizatori). */
    val indirectMuscles: List<MuscleGroup> = emptyList(),
    /** Potrebna oprema (sve navedeno); prazno = telesna tezina, bez opreme (`equipment_kind`). */
    val equipment: List<EquipmentKind> = emptyList(),
    /** Klasifikacija tkiva koje vezba opterecuje (PRD F17). */
    val tissues: List<TissueLoad> = emptyList(),
    /** L faze u kojima je vezba dozvoljena kao takva (izvedeno iz tabela lakat rezima). */
    val allowedElbowPhases: List<ElbowPhase> = ElbowPhase.entries,
    /** P faze u kojima je vezba dozvoljena (porodica propadanja tek P4, pred-vezbe od svoje faze). */
    val allowedDipsPhases: List<DipsPhase> = DipsPhase.entries,
    /** Nedelje stabilnosti u prvoj dozvoljenoj fazi pre nego sto vezba sme (13.6, 13.2); 0 = bez uslova. */
    val entryStableWeeks: Int = 0,
    /** Kako se doza odredjuje mimo % od maxa baze (gramovi po bucici, visina oslonca u cm). */
    val loadParam: LoadParam = LoadParam.NONE,
    /** Vezba ima varijantu (`variant_code`), npr. decline sklek uz visinu oslonca. */
    val hasVariant: Boolean = false,
    /** Incline varijante: smeju kao zamena za zabranjen potisak u P fazi (PRD F20.2 `rehab_substitution`). */
    val rehabSubstitute: Boolean = false,
    /** Nema obavezu u L/P tabelama, ali ulazi tek kad je individualno tolerisana (PRD F20.1-F20.3). */
    val requiresTolerance: Boolean = false,
) {
    /** `true` ako se doza racuna kao % od maxa baze (accessory sa spoljnom tezinom nema max test). */
    val percentOfMax: Boolean get() = defaultBase != null && loadParam != LoadParam.EXTERNAL_G

    /** Dozvoljena u datoj kombinaciji faza; `null` = taj lakat/propadanje rezim nije aktivan. */
    fun isAllowedIn(
        elbow: ElbowPhase?,
        dips: DipsPhase?,
    ): Boolean = (elbow == null || elbow in allowedElbowPhases) && (dips == null || dips in allowedDipsPhases)
}

private fun pull(
    code: ExerciseCode,
    name: String,
    base: TestCode,
    grip: Grip,
    hang: Boolean = true,
) = Exercise(
    code = code,
    name = name,
    pattern = Pattern.VUCA,
    family = if (hang) ExerciseFamily.ZGIB else ExerciseFamily.AUSTRALIJSKI,
    defaultBase = base,
    grip = grip,
    hang = hang,
    bar = true,
    perLeg = false,
    unit = DoseUnit.REPS,
)

private fun push(
    code: ExerciseCode,
    name: String,
    base: TestCode?,
    family: ExerciseFamily,
    unit: DoseUnit = DoseUnit.REPS,
    bar: Boolean = false,
) = Exercise(
    code = code,
    name = name,
    pattern = Pattern.POTISAK,
    family = family,
    defaultBase = base,
    grip = null,
    hang = false,
    bar = bar,
    perLeg = false,
    unit = unit,
)

private fun legs(
    code: ExerciseCode,
    name: String,
    perLeg: Boolean = false,
    base: TestCode? = TestCode.B,
    unit: DoseUnit = DoseUnit.REPS,
) = Exercise(
    code = code,
    name = name,
    pattern = Pattern.NOGE,
    family = ExerciseFamily.NOGE,
    defaultBase = base,
    grip = null,
    hang = false,
    bar = false,
    perLeg = perLeg,
    unit = unit,
)

private fun core(
    code: ExerciseCode,
    name: String,
    family: ExerciseFamily,
    unit: DoseUnit = DoseUnit.REPS,
    base: TestCode? = null,
    hang: Boolean = false,
) = Exercise(
    code = code,
    name = name,
    pattern = Pattern.CORE,
    family = family,
    defaultBase = base,
    grip = null,
    hang = hang,
    bar = hang,
    perLeg = false,
    unit = unit,
)

private fun text(
    code: ExerciseCode,
    name: String,
) = Exercise(
    code = code,
    name = name,
    pattern = null,
    family = ExerciseFamily.TEKST,
    defaultBase = null,
    grip = null,
    hang = false,
    bar = false,
    perLeg = false,
    unit = DoseUnit.TEKST,
)

private val DEFINITIONS: List<Exercise> =
    listOf(
        // vuca
        pull(ExerciseCode.ZGIB, "Zgib", TestCode.Z, Grip.PRONACIJA),
        pull(ExerciseCode.NEUTRALNI_ZGIB, "Neutralni zgib", TestCode.N, Grip.NEUTRALNI),
        pull(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, "Široki neutralni zgib", TestCode.N, Grip.SIROKI),
        pull(ExerciseCode.CHIN_UP, "Chin-up (podhvat)", TestCode.N, Grip.CHIN),
        pull(ExerciseCode.APSOLUTNI_ZGIB, "Apsolutni zgib", TestCode.AZ, Grip.PRONACIJA),
        pull(ExerciseCode.AUSTRALIJSKI_ZGIB, "Australijski zgib", TestCode.A, Grip.PRONACIJA, hang = false),
        pull(ExerciseCode.AUSTRALIJSKI_CHIN_UP, "Australijski chin-up", TestCode.A, Grip.CHIN, hang = false),
        // porodica propadanja (13.6)
        push(ExerciseCode.PROPADANJE, "Propadanje", TestCode.P, ExerciseFamily.PROPADANJE),
        push(
            ExerciseCode.PROPADANJE_NA_SIPCI,
            "Propadanje na šipci",
            TestCode.P,
            ExerciseFamily.PROPADANJE,
            bar = true,
        ),
        push(ExerciseCode.BENCH_DIPS, "Bench dips (propadanje na klupi)", TestCode.S, ExerciseFamily.PROPADANJE),
        push(ExerciseCode.SKULLCRUSHER, "Skullcrusher", TestCode.P, ExerciseFamily.PROPADANJE),
        // sklek varijante
        push(ExerciseCode.SKLEK, "Sklek", TestCode.S, ExerciseFamily.SKLEK),
        push(ExerciseCode.INCLINE_SKLEK, "Incline sklek", TestCode.S, ExerciseFamily.SKLEK),
        push(ExerciseCode.DECLINE_SKLEK, "Decline sklek", TestCode.S, ExerciseFamily.SKLEK),
        push(ExerciseCode.PIKE_SKLEK, "Pike sklek", TestCode.S, ExerciseFamily.SKLEK),
        push(ExerciseCode.USKI_SKLEK, "Uski sklek", TestCode.S, ExerciseFamily.SKLEK),
        push(ExerciseCode.USKI_INCLINE_SKLEK, "Uski incline sklek", TestCode.S, ExerciseFamily.SKLEK),
        // pred-vezbe P0-P3
        push(
            ExerciseCode.ZADRZAJ_GORE_PROPADANJE,
            "Zadržaj u gornjoj poziciji propadanja",
            null,
            ExerciseFamily.P_PREVEZBA,
            DoseUnit.SEC,
        ),
        push(
            ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE,
            "Zadržaj na pola puta (propadanje)",
            null,
            ExerciseFamily.P_PREVEZBA,
            DoseUnit.SEC,
        ),
        push(ExerciseCode.EKSTENZIJA_TRICEPSA_GUMA, "Ekstenzija tricepsa sa gumom", null, ExerciseFamily.P_PREVEZBA),
        push(
            ExerciseCode.NEGATIV_PROPADANJE,
            "Negativno propadanje (sporo spuštanje)",
            null,
            ExerciseFamily.P_PREVEZBA,
        ),
        push(ExerciseCode.PROPADANJE_GUMA, "Propadanje sa gumom", TestCode.P_GUMA, ExerciseFamily.P_PREVEZBA),
        // burpi
        core(ExerciseCode.BURPI, "Burpi", ExerciseFamily.BURPI, base = TestCode.BUR),
        core(ExerciseCode.BURPI_SA_SKLEKOM, "Burpi sa sklekom", ExerciseFamily.BURPI, base = TestCode.BUR),
        core(ExerciseCode.POLU_BURPI, "Polu-burpi", ExerciseFamily.BURPI, base = TestCode.BUR),
        core(
            ExerciseCode.POLU_BURPI_BEZ_SKLEKA,
            "Polu-burpi bez skleka",
            ExerciseFamily.BURPI,
            base = TestCode.BUR,
        ),
        // noge
        legs(ExerciseCode.BUGARSKI_CUCANJ, "Bugarski čučanj", perLeg = true),
        legs(ExerciseCode.CUCANJ, "Čučanj"),
        legs(ExerciseCode.SKOK_CUCANJ, "Skok čučanj"),
        legs(ExerciseCode.ZAKORAK, "Zakorak", perLeg = true),
        legs(ExerciseCode.ISKORAK, "Iskorak", perLeg = true),
        legs(ExerciseCode.SKOK_ISKORAK, "Skok iskorak", perLeg = true),
        legs(ExerciseCode.GLUTE_BRIDGE, "Glute bridge"),
        legs(ExerciseCode.GLUTE_BRIDGE_1N, "Jednonožni glute bridge", perLeg = true),
        legs(ExerciseCode.GLUTE_LEVER, "Glute lever"),
        legs(ExerciseCode.HAMSTRING_LEVER, "Hamstring lever"),
        legs(ExerciseCode.HAMSTRING_LEVER_1N, "Jednonožni hamstring lever", perLeg = true),
        legs(ExerciseCode.WALL_SIT, "Wall sit", base = null, unit = DoseUnit.SEC),
        // ABS
        core(ExerciseCode.CRUNCH, "Crunch", ExerciseFamily.ABS),
        core(ExerciseCode.REVERSE_CRUNCH, "Reverse crunch", ExerciseFamily.ABS),
        core(ExerciseCode.PLANK_PODLAKTICE, "Plank na podlakticama", ExerciseFamily.ABS, DoseUnit.SEC),
        core(ExerciseCode.BOCNI_PLANK, "Bočni plank", ExerciseFamily.ABS, DoseUnit.SEC),
        core(ExerciseCode.DEAD_BUG, "Dead bug", ExerciseFamily.ABS),
        core(ExerciseCode.HOLLOW_HOLD, "Hollow hold", ExerciseFamily.ABS, DoseUnit.SEC),
        core(ExerciseCode.RUSSIAN_TWIST, "Russian twist", ExerciseFamily.ABS),
        core(ExerciseCode.PODIZANJE_NOGU_LEZECI, "Podizanje nogu (ležeći)", ExerciseFamily.ABS),
        core(ExerciseCode.PODIZANJE_NOGU_VIS, "Podizanje nogu u visu", ExerciseFamily.ABS, hang = true),
        core(ExerciseCode.TOES_TO_BAR, "Toes-to-bar", ExerciseFamily.ABS, hang = true),
        // HIIT
        core(ExerciseCode.JUMPING_JACKS, "Jumping jacks", ExerciseFamily.HIIT, DoseUnit.SEC),
        core(ExerciseCode.HIGH_KNEES, "High knees", ExerciseFamily.HIIT, DoseUnit.SEC),
        core(ExerciseCode.MOUNTAIN_CLIMBERS, "Mountain climbers", ExerciseFamily.HIIT, DoseUnit.SEC),
        core(ExerciseCode.SKATER, "Skater", ExerciseFamily.HIIT, DoseUnit.SEC),
        // tekst
        text(ExerciseCode.REHAB_PODLAKTICE, "Rehab podlaktice"),
        text(ExerciseCode.PREHAB_RAMENA, "Prehab ramena"),
        text(ExerciseCode.MOBILNOST, "Mobilnost"),
        // v2 accessory (PRD F20.1 `db_lateral_raise`, D95): gramovi po bucici, bez max testa i bez % od maxa
        Exercise(
            code = ExerciseCode.ODRUCENJE_BUCICAMA,
            name = "Odručenje bučicama",
            pattern = Pattern.POTISAK,
            family = ExerciseFamily.AKCESORIJA,
            defaultBase = null,
            grip = null,
            hang = false,
            bar = false,
            perLeg = false,
            unit = DoseUnit.REPS,
        ),
    )

/** Dopune v2 podataka: decline (visina oslonca i varijanta), incline (rehab zamena), accessory (gramovi). */
private fun Exercise.withV2(): Exercise {
    val tags = tagsFor(code)
    val base =
        copy(
            directMuscles = tags.direct,
            indirectMuscles = tags.indirect,
            equipment = tags.equipment,
            tissues = tags.tissues,
        )
    val phased =
        base.copy(
            allowedElbowPhases = allowedElbowPhases(base),
            allowedDipsPhases = allowedDipsPhases(base),
            entryStableWeeks = entryStableWeeks(code),
        )
    return when (code) {
        ExerciseCode.DECLINE_SKLEK ->
            phased.copy(
                loadParam = LoadParam.SUPPORT_HEIGHT_CM,
                hasVariant = true,
                requiresTolerance = true,
            )
        ExerciseCode.ODRUCENJE_BUCICAMA ->
            phased.copy(loadParam = LoadParam.EXTERNAL_G, requiresTolerance = true)
        ExerciseCode.INCLINE_SKLEK, ExerciseCode.USKI_INCLINE_SKLEK -> phased.copy(rehabSubstitute = true)
        else -> phased
    }
}

/** Ceo katalog po kodu; iteracija prati redosled TS kataloga. */
val EXERCISES: Map<ExerciseCode, Exercise> =
    LinkedHashMap<ExerciseCode, Exercise>().also { map ->
        for (definition in DEFINITIONS.map { it.withV2() }) {
            check(map.put(definition.code, definition) == null) {
                "Duplirana vezba u katalogu: ${definition.code.code}"
            }
        }
        val missing = ExerciseCode.entries.filter { it !in map }
        check(missing.isEmpty()) { "Vezbe bez definicije: ${missing.joinToString { it.code }}" }
    }

/** `true` ako je [value] kod vezbe iz kataloga (TS `isExerciseCode`; nepoznat string je `false`). */
fun isExerciseCode(value: String): Boolean = fromCode<ExerciseCode>(value) != null

fun getExercise(code: ExerciseCode): Exercise = EXERCISES.getValue(code)

/** Porodica propadanja (Sistem 13.6): propadanje, na sipci, bench dips, skullcrusher. */
fun isDipsFamily(code: ExerciseCode): Boolean = getExercise(code).family == ExerciseFamily.PROPADANJE

fun exercisesByFamily(family: ExerciseFamily): List<ExerciseCode> =
    EXERCISES.values.filter { it.family == family }.map { it.code }

fun exercisesByPattern(pattern: Pattern): List<ExerciseCode> =
    EXERCISES.values.filter { it.pattern == pattern }.map { it.code }

/**
 * Baza za racunanje doze kao % od maxa: [override] (baza stavke) ili podrazumevana baza vezbe.
 * Baca `EngineException("no_max_base")` za vezbu bez %-od-maxa doze (odrucenje bucicama: gramovi po bucici,
 * bez max testa) i kad nema ni jedne baze; nikad ne vraca MAX[S] za accessory (PRD F20.1, F20.3).
 */
fun percentBase(
    code: ExerciseCode,
    override: TestCode? = null,
): TestCode {
    val exercise = getExercise(code)
    if (exercise.loadParam == LoadParam.EXTERNAL_G) {
        throw EngineException("no_max_base", "Vezba ${code.code} se ne racuna kao % od maxa (doza je u gramima)")
    }
    return override ?: exercise.defaultBase
        ?: throw EngineException("no_max_base", "Vezba ${code.code} nema bazu za % od maxa")
}
