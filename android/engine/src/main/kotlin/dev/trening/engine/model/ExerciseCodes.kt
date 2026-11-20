package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Kodovi vezbi, porodice i hvatovi iz types.ts. Definicije vezbi (katalog) su u `catalog/` (T010).

/** Kod vezbe iz kataloga (Sistem 3, 12.1; PRD F8.1, F9). */
@Serializable
enum class ExerciseCode(
    override val code: String,
) : Coded {
    @SerialName("zgib")
    ZGIB("zgib"),

    @SerialName("neutralni_zgib")
    NEUTRALNI_ZGIB("neutralni_zgib"),

    @SerialName("siroki_neutralni_zgib")
    SIROKI_NEUTRALNI_ZGIB("siroki_neutralni_zgib"),

    @SerialName("chin_up")
    CHIN_UP("chin_up"),

    @SerialName("apsolutni_zgib")
    APSOLUTNI_ZGIB("apsolutni_zgib"),

    @SerialName("australijski_zgib")
    AUSTRALIJSKI_ZGIB("australijski_zgib"),

    @SerialName("australijski_chin_up")
    AUSTRALIJSKI_CHIN_UP("australijski_chin_up"),

    @SerialName("propadanje")
    PROPADANJE("propadanje"),

    @SerialName("propadanje_na_sipci")
    PROPADANJE_NA_SIPCI("propadanje_na_sipci"),

    @SerialName("bench_dips")
    BENCH_DIPS("bench_dips"),

    @SerialName("skullcrusher")
    SKULLCRUSHER("skullcrusher"),

    @SerialName("sklek")
    SKLEK("sklek"),

    @SerialName("incline_sklek")
    INCLINE_SKLEK("incline_sklek"),

    @SerialName("decline_sklek")
    DECLINE_SKLEK("decline_sklek"),

    @SerialName("pike_sklek")
    PIKE_SKLEK("pike_sklek"),

    @SerialName("uski_sklek")
    USKI_SKLEK("uski_sklek"),

    @SerialName("uski_incline_sklek")
    USKI_INCLINE_SKLEK("uski_incline_sklek"),

    @SerialName("zadrzaj_gore_propadanje")
    ZADRZAJ_GORE_PROPADANJE("zadrzaj_gore_propadanje"),

    @SerialName("zadrzaj_pola_puta_propadanje")
    ZADRZAJ_POLA_PUTA_PROPADANJE("zadrzaj_pola_puta_propadanje"),

    @SerialName("ekstenzija_tricepsa_guma")
    EKSTENZIJA_TRICEPSA_GUMA("ekstenzija_tricepsa_guma"),

    @SerialName("negativ_propadanje")
    NEGATIV_PROPADANJE("negativ_propadanje"),

    @SerialName("propadanje_guma")
    PROPADANJE_GUMA("propadanje_guma"),

    @SerialName("burpi")
    BURPI("burpi"),

    @SerialName("burpi_sa_sklekom")
    BURPI_SA_SKLEKOM("burpi_sa_sklekom"),

    @SerialName("polu_burpi")
    POLU_BURPI("polu_burpi"),

    @SerialName("polu_burpi_bez_skleka")
    POLU_BURPI_BEZ_SKLEKA("polu_burpi_bez_skleka"),

    @SerialName("bugarski_cucanj")
    BUGARSKI_CUCANJ("bugarski_cucanj"),

    @SerialName("cucanj")
    CUCANJ("cucanj"),

    @SerialName("skok_cucanj")
    SKOK_CUCANJ("skok_cucanj"),

    @SerialName("zakorak")
    ZAKORAK("zakorak"),

    @SerialName("iskorak")
    ISKORAK("iskorak"),

    @SerialName("skok_iskorak")
    SKOK_ISKORAK("skok_iskorak"),

    @SerialName("glute_bridge")
    GLUTE_BRIDGE("glute_bridge"),

    @SerialName("glute_bridge_1n")
    GLUTE_BRIDGE_1N("glute_bridge_1n"),

    @SerialName("glute_lever")
    GLUTE_LEVER("glute_lever"),

    @SerialName("hamstring_lever")
    HAMSTRING_LEVER("hamstring_lever"),

    @SerialName("hamstring_lever_1n")
    HAMSTRING_LEVER_1N("hamstring_lever_1n"),

    @SerialName("wall_sit")
    WALL_SIT("wall_sit"),

    @SerialName("crunch")
    CRUNCH("crunch"),

    @SerialName("reverse_crunch")
    REVERSE_CRUNCH("reverse_crunch"),

    @SerialName("plank_podlaktice")
    PLANK_PODLAKTICE("plank_podlaktice"),

    @SerialName("bocni_plank")
    BOCNI_PLANK("bocni_plank"),

    @SerialName("dead_bug")
    DEAD_BUG("dead_bug"),

    @SerialName("hollow_hold")
    HOLLOW_HOLD("hollow_hold"),

    @SerialName("russian_twist")
    RUSSIAN_TWIST("russian_twist"),

    @SerialName("podizanje_nogu_lezeci")
    PODIZANJE_NOGU_LEZECI("podizanje_nogu_lezeci"),

    @SerialName("podizanje_nogu_vis")
    PODIZANJE_NOGU_VIS("podizanje_nogu_vis"),

    @SerialName("toes_to_bar")
    TOES_TO_BAR("toes_to_bar"),

    @SerialName("jumping_jacks")
    JUMPING_JACKS("jumping_jacks"),

    @SerialName("high_knees")
    HIGH_KNEES("high_knees"),

    @SerialName("mountain_climbers")
    MOUNTAIN_CLIMBERS("mountain_climbers"),

    @SerialName("skater")
    SKATER("skater"),

    @SerialName("rehab_podlaktice")
    REHAB_PODLAKTICE("rehab_podlaktice"),

    @SerialName("prehab_ramena")
    PREHAB_RAMENA("prehab_ramena"),

    @SerialName("mobilnost")
    MOBILNOST("mobilnost"),

    // v2 (T026, D95): accessory za srednji deltoid; nema u TS katalogu, pa je posle TS kodova.
    @SerialName("odrucenje_bucicama")
    ODRUCENJE_BUCICAMA("odrucenje_bucicama"),
}

/** Porodica vezbi: grupe na koje deluju zamene (Sistem 13.5, 13.6). */
@Serializable
enum class ExerciseFamily(
    override val code: String,
) : Coded {
    @SerialName("zgib")
    ZGIB("zgib"),

    @SerialName("australijski")
    AUSTRALIJSKI("australijski"),

    @SerialName("propadanje")
    PROPADANJE("propadanje"),

    @SerialName("sklek")
    SKLEK("sklek"),

    @SerialName("p_prevezba")
    P_PREVEZBA("p_prevezba"),

    @SerialName("burpi")
    BURPI("burpi"),

    @SerialName("noge")
    NOGE("noge"),

    @SerialName("abs")
    ABS("abs"),

    @SerialName("hiit")
    HIIT("hiit"),

    @SerialName("tekst")
    TEKST("tekst"),

    // v2 (T026): accessory vezbe bez %-od-maxa baze (odrucenje bucicama); posle TS vrednosti.
    @SerialName("akcesorija")
    AKCESORIJA("akcesorija"),
}

/** Hvat (Sistem 13.5). */
@Serializable
enum class Grip(
    override val code: String,
) : Coded {
    @SerialName("chin")
    CHIN("chin"),

    @SerialName("pronacija")
    PRONACIJA("pronacija"),

    @SerialName("siroki")
    SIROKI("siroki"),

    @SerialName("neutralni")
    NEUTRALNI("neutralni"),
}

/** Podrazumevana jedinica doziranja vezbe. */
@Serializable
enum class DoseUnit(
    override val code: String,
) : Coded {
    @SerialName("reps")
    REPS("reps"),

    @SerialName("sec")
    SEC("sec"),

    @SerialName("tekst")
    TEKST("tekst"),
}
