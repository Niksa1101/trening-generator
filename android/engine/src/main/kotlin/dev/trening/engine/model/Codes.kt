package dev.trening.engine.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Enum-i iz types.ts (DB 2.1, D100). `code` je isti string kao TS, golden fixture-i i TEXT u bazi;
// poklapanje sa @SerialName proverava CodesTest.

/** Enum sa stabilnim string kodom (TS / DB). */
interface Coded {
    val code: String
}

/** Pronalazi vrednost enum-a po kodu; null ako kod ne postoji. */
inline fun <reified E> fromCode(code: String): E? where E : Enum<E>, E : Coded =
    enumValues<E>().firstOrNull { it.code == code }

/** Kod testa / baze (Sistem 2, DB test_code). */
@Serializable
enum class TestCode(
    override val code: String,
) : Coded {
    @SerialName("AZ")
    AZ("AZ"),

    @SerialName("Z")
    Z("Z"),

    @SerialName("Zs")
    Zs("Zs"),

    @SerialName("N")
    N("N"),

    @SerialName("Ns")
    Ns("Ns"),

    @SerialName("A")
    A("A"),

    @SerialName("P")
    P("P"),

    @SerialName("Ps")
    Ps("Ps"),

    @SerialName("S")
    S("S"),

    @SerialName("B")
    B("B"),

    @SerialName("BUR")
    BUR("BUR"),

    @SerialName("BEEP_Z")
    BEEP_Z("BEEP_Z"),

    @SerialName("BEEP_S")
    BEEP_S("BEEP_S"),

    @SerialName("BEEP_P")
    BEEP_P("BEEP_P"),

    @SerialName("P_GUMA")
    P_GUMA("P_GUMA"),
}

/** Cilj ciklusa (PRD 3). */
@Serializable
enum class Goal(
    override val code: String,
) : Coded {
    @SerialName("max")
    MAX("max"),

    @SerialName("izdrzljivost")
    IZDRZLJIVOST("izdrzljivost"),

    @SerialName("izgled")
    IZGLED("izgled"),
}

/** Sablon (PRD 3); verzija sablona je zaseban string (`Templates`). */
@Serializable
enum class TemplateId(
    override val code: String,
) : Coded {
    @SerialName("zimski")
    ZIMSKI("zimski"),

    @SerialName("beast")
    BEAST("beast"),

    @SerialName("letnji")
    LETNJI("letnji"),
}

/** Poreklo efektivnog maxa (Sistem 2.4). */
@Serializable
enum class MaxSource(
    override val code: String,
) : Coded {
    @SerialName("testirano")
    TESTIRANO("testirano"),

    @SerialName("izvedeno")
    IZVEDENO("izvedeno"),

    @SerialName("rir_korigovano")
    RIR_KORIGOVANO("rir_korigovano"),

    @SerialName("prenet")
    PRENET("prenet"),
}

/** Lakat faza (Sistem 13.2). */
@Serializable
enum class ElbowPhase(
    override val code: String,
) : Coded {
    @SerialName("L0")
    L0("L0"),

    @SerialName("L1")
    L1("L1"),

    @SerialName("L2")
    L2("L2"),

    @SerialName("L3")
    L3("L3"),

    @SerialName("L4")
    L4("L4"),
}

/** Faza propadanja (Sistem 13.6). */
@Serializable
enum class DipsPhase(
    override val code: String,
) : Coded {
    @SerialName("P0")
    P0("P0"),

    @SerialName("P1")
    P1("P1"),

    @SerialName("P2")
    P2("P2"),

    @SerialName("P3")
    P3("P3"),

    @SerialName("P4")
    P4("P4"),
}

/** Vrsta bloka (Zimski MAXXING: `th_bh`, `penalty`, D69). */
@Serializable
enum class BlockKind(
    override val code: String,
) : Coded {
    @SerialName("ravne")
    RAVNE("ravne"),

    @SerialName("top_backoff")
    TOP_BACKOFF("top_backoff"),

    @SerialName("superset")
    SUPERSET("superset"),

    @SerialName("kompleks")
    KOMPLEKS("kompleks"),

    @SerialName("silazne")
    SILAZNE("silazne"),

    @SerialName("piramida_silazna")
    PIRAMIDA_SILAZNA("piramida_silazna"),

    @SerialName("piramida_puna")
    PIRAMIDA_PUNA("piramida_puna"),

    @SerialName("lestvica")
    LESTVICA("lestvica"),

    @SerialName("emom")
    EMOM("emom"),

    @SerialName("talas")
    TALAS("talas"),

    @SerialName("tempo")
    TEMPO("tempo"),

    @SerialName("myo")
    MYO("myo"),

    @SerialName("jr")
    JR("jr"),

    @SerialName("ladder")
    LADDER("ladder"),

    @SerialName("kruzni")
    KRUZNI("kruzni"),

    @SerialName("active_rest")
    ACTIVE_REST("active_rest"),

    @SerialName("abs")
    ABS("abs"),

    @SerialName("hiit")
    HIIT("hiit"),

    @SerialName("tekst")
    TEKST("tekst"),

    @SerialName("test")
    TEST("test"),

    @SerialName("th_bh")
    TH_BH("th_bh"),

    @SerialName("penalty")
    PENALTY("penalty"),
}

/** Vrsta pauze. */
@Serializable
enum class RestKind(
    override val code: String,
) : Coded {
    @SerialName("fiksna")
    FIKSNA("fiksna"),

    @SerialName("do")
    DO("do"),

    @SerialName("minimalna")
    MINIMALNA("minimalna"),

    @SerialName("emom")
    EMOM("emom"),

    @SerialName("po_ponavljanju")
    PO_PONAVLJANJU("po_ponavljanju"),

    @SerialName("active_rest")
    ACTIVE_REST("active_rest"),

    @SerialName("nema")
    NEMA("nema"),
}

/** Vrsta nedelje (DB 2.1 `week_kind`). Prvih pet su v1 (TS), ostale su prelazne faze PRD F18 (T009, D100). */
@Serializable
enum class WeekKind(
    override val code: String,
) : Coded {
    @SerialName("test")
    TEST("test"),

    @SerialName("trening")
    TRENING("trening"),

    @SerialName("lakat_deload")
    LAKAT_DELOAD("lakat_deload"),

    @SerialName("deload")
    DELOAD("deload"),

    @SerialName("retest")
    RETEST("retest"),

    @SerialName("taper")
    TAPER("taper"),

    @SerialName("reaktivni_deload")
    REAKTIVNI_DELOAD("reaktivni_deload"),

    @SerialName("bridge")
    BRIDGE("bridge"),

    @SerialName("pauza")
    PAUZA("pauza"),

    @SerialName("kalibracija")
    KALIBRACIJA("kalibracija"),
}

/** Tip dana. */
@Serializable
enum class DayType(
    override val code: String,
) : Coded {
    @SerialName("upper")
    UPPER("upper"),

    @SerialName("noge")
    NOGE("noge"),

    @SerialName("odmor")
    ODMOR("odmor"),

    @SerialName("test")
    TEST("test"),
}

/** Uloga sablonskog dana. */
@Serializable
enum class DayRole(
    override val code: String,
) : Coded {
    @SerialName("upper")
    UPPER("upper"),

    @SerialName("noge")
    NOGE("noge"),
}

/** Obrazac pokreta (Sistem 12.1); `core` = stomak, HIIT i burpi. */
@Serializable
enum class Pattern(
    override val code: String,
) : Coded {
    @SerialName("vuca")
    VUCA("vuca"),

    @SerialName("potisak")
    POTISAK("potisak"),

    @SerialName("noge")
    NOGE("noge"),

    @SerialName("core")
    CORE("core"),
}

/** Dan rasporeda; redosled je kao TS `SCHEDULE_DAYS` (ponedeljak prvi). */
@Serializable
enum class ScheduleDay(
    override val code: String,
) : Coded {
    @SerialName("pon")
    PON("pon"),

    @SerialName("uto")
    UTO("uto"),

    @SerialName("sre")
    SRE("sre"),

    @SerialName("cet")
    CET("cet"),

    @SerialName("pet")
    PET("pet"),

    @SerialName("sub")
    SUB("sub"),

    @SerialName("ned")
    NED("ned"),
}

/** Slot rasporeda. */
@Serializable
enum class ScheduleSlot(
    override val code: String,
) : Coded {
    @SerialName("upper")
    UPPER("upper"),

    @SerialName("noge")
    NOGE("noge"),

    @SerialName("odmor")
    ODMOR("odmor"),
}

/**
 * Protokol testa (DB 2.1 `test_method`, Sistem 2.1, 2.3). Prva tri su v1 (TS); `submaks_rir` (F17, F19.2)
 * i `kalibracija` (Izgled, accessories) dodaje T009.
 */
@Serializable
enum class TestProtocol(
    override val code: String,
) : Coded {
    @SerialName("max")
    MAX("max"),

    @SerialName("max_60s")
    MAX_60S("max_60s"),

    @SerialName("beep")
    BEEP("beep"),

    @SerialName("submaks_rir")
    SUBMAKS_RIR("submaks_rir"),

    @SerialName("kalibracija")
    KALIBRACIJA("kalibracija"),
}

/** Tempo bloka. */
@Serializable
enum class TempoCode(
    override val code: String,
) : Coded {
    @SerialName("30X0")
    T30X0("30X0"),

    @SerialName("20X0")
    T20X0("20X0"),
}

/** Izdrzaj izmedju delova serije: TH = top hold (gore), BH = bottom hold (dole). */
@Serializable
enum class HoldCode(
    override val code: String,
) : Coded {
    @SerialName("TH")
    TH("TH"),

    @SerialName("BH")
    BH("BH"),
}

/** Oblik serije JR/ladder bloka. */
@Serializable
enum class SeriesShape(
    override val code: String,
) : Coded {
    @SerialName("lestvica")
    LESTVICA("lestvica"),

    @SerialName("piramida")
    PIRAMIDA("piramida"),
}

/** Oblik piramide/lestvice (formula `pyramidScheme`, `BlockMeta.peak.shape`). */
@Serializable
enum class PyramidKind(
    override val code: String,
) : Coded {
    @SerialName("silazna")
    SILAZNA("silazna"),

    @SerialName("puna")
    PUNA("puna"),

    @SerialName("lestvica")
    LESTVICA("lestvica"),
}
