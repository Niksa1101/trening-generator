package dev.trening.engine.model

import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonContentPolymorphicSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// Sabloni i maxevi (types.ts, TECH 4.3). Sabloni su podaci; racunica je u `blocks/`.
// Unije su `sealed interface` sa diskriminatorom "kind", osim PeakSpec/LadderTarget/RestExtra
// koje u TS-u nemaju oznaku (biraju se po prisutnom polju).

/** Procenat maxa kao razlomak: 0.05 ... 1.05 (korak 0.05, osim izvedenih). */
typealias Pct = Double

/**
 * Jedna vezba u bloku. Doziranje je tacno jedno od: `pct`, `max`, `fixedReps`, `durationSec`.
 * Izuzetak: u piramidama, lestvicama i JR/ladder blokovima sema dolazi iz vrha bloka.
 */
@Serializable
data class ItemSpec(
    val exercise: ExerciseCode,
    /** Override baze (npr. Zs za top seriju, Z za N u Beast-u). */
    val base: TestCode? = null,
    /** pct x MAX, ceil. */
    val pct: Pct? = null,
    /** "x MAX": cilj je trenutni max baze (pct = 1). */
    val max: Boolean? = null,
    val fixedReps: Int? = null,
    /** Vreme (wall sit, zadrzaji, plank). */
    val durationSec: Int? = null,
    /** "/n" = po nozi; podrazumevano iz kataloga. */
    val perLeg: Boolean? = null,
    /** Samo za seme: mnozi svaki stepenik, ceil (Sir. N = pola skleka). */
    val schemeFactor: Double? = null,
    val note: String? = null,
    /** Lakat zamena (Sistem 13.5, 13.6): originalna vezba. */
    val substitutedFrom: ExerciseCode? = null,
    /** Lakat zamena: mnozi procenat stavke (P0: % x 0.8 od S). */
    val pctFactor: Double? = null,
)

/** Pauza u sablonu. `sec`-`maxSec` je opseg ("120-150s"); `Auto` = pravilo iz Sistema 5. */
@Serializable
sealed interface RestSpec {
    @Serializable
    @SerialName("fiksna")
    data class Fiksna(
        val sec: Int,
        val maxSec: Int? = null,
    ) : RestSpec

    /** "Do Xs" (TS kind `do`). */
    @Serializable
    @SerialName("do")
    data class Do(
        val sec: Int,
        val maxSec: Int? = null,
    ) : RestSpec

    @Serializable
    @SerialName("minimalna")
    data object Minimalna : RestSpec

    @Serializable
    @SerialName("emom")
    data object Emom : RestSpec

    @Serializable
    @SerialName("po_ponavljanju")
    data class PoPonavljanju(
        val perRepSec: Int,
        val extraSec: Int? = null,
    ) : RestSpec

    @Serializable
    @SerialName("active_rest")
    data class ActiveRest(
        val sec: Int? = null,
        val text: String? = null,
    ) : RestSpec

    @Serializable
    @SerialName("nema")
    data object Nema : RestSpec

    @Serializable
    @SerialName("auto")
    data object Auto : RestSpec
}

/**
 * Cilj lestvice: vrh (`PeakSpec`) ili "do otkaza" (`ToFailure`: AZ 1, 2, 3... dok ne stanes).
 * Bez oznake u JSON-u: `ToFailure` ima polje `toFailure`, a `PeakSpec` jedno od `pct`/`volumeX`/`sumPct`/`fixed`.
 */
@Serializable(with = LadderTargetSerializer::class)
sealed interface LadderTarget

/** Lestvica "do otkaza". */
@Serializable
data class ToFailure(
    val toFailure: Boolean,
) : LadderTarget

/**
 * Vrh piramide, lestvice ili JR/ladder serije (Sistem 4D, 4G; PRD 3.2):
 * `PctPeak`: vrh = ceil(pct x MAX); `VolumePeak`: ukupni zbir ~ volumeX x MAX; `SumPctPeak`: najveci n
 * za koji je zbir <= ceil(sumPct x MAX); `FixedPeak`: zadat vrh. `plus` = dodatni stepenici na vrhu,
 * `repeatPeak` = vrh 2x (puna piramida, "pola koraka"). `base` je podrazumevano baza prve stavke bloka.
 */
@Serializable(with = PeakSpecSerializer::class)
sealed interface PeakSpec : LadderTarget {
    val plus: Int?
    val repeatPeak: Boolean?
}

@Serializable
data class PctPeak(
    val pct: Pct,
    val base: TestCode? = null,
    override val plus: Int? = null,
    override val repeatPeak: Boolean? = null,
) : PeakSpec

@Serializable
data class VolumePeak(
    val volumeX: Double,
    val base: TestCode? = null,
    override val plus: Int? = null,
    override val repeatPeak: Boolean? = null,
) : PeakSpec

@Serializable
data class SumPctPeak(
    val sumPct: Pct,
    val base: TestCode? = null,
    override val plus: Int? = null,
    override val repeatPeak: Boolean? = null,
) : PeakSpec

@Serializable
data class FixedPeak(
    val fixed: Int,
    override val plus: Int? = null,
    override val repeatPeak: Boolean? = null,
) : PeakSpec

/** Bira `PeakSpec` podtip po polju koje postoji u JSON objektu. */
object PeakSpecSerializer : JsonContentPolymorphicSerializer<PeakSpec>(PeakSpec::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<PeakSpec> {
        val keys = element.jsonObject.keys
        return when {
            "pct" in keys -> PctPeak.serializer()
            "volumeX" in keys -> VolumePeak.serializer()
            "sumPct" in keys -> SumPctPeak.serializer()
            "fixed" in keys -> FixedPeak.serializer()
            else -> throw IllegalArgumentException("PeakSpec bez pct/volumeX/sumPct/fixed: $keys")
        }
    }
}

/** Bira `LadderTarget` podtip: `toFailure` ili neki `PeakSpec`. */
object LadderTargetSerializer : JsonContentPolymorphicSerializer<LadderTarget>(LadderTarget::class) {
    override fun selectDeserializer(element: JsonElement): DeserializationStrategy<LadderTarget> =
        if ("toFailure" in element.jsonObject.keys) ToFailure.serializer() else PeakSpecSerializer
}

/** Dodatak na pauzu talasa (sekunde): jedan broj ili niz po grupi (TS `number | number[]`). */
@Serializable(with = RestExtraSerializer::class)
sealed interface RestExtra {
    data class One(
        val sec: Int,
    ) : RestExtra

    data class PerGroup(
        val sec: List<Int>,
    ) : RestExtra
}

object RestExtraSerializer : KSerializer<RestExtra> {
    override val descriptor: SerialDescriptor = JsonElement.serializer().descriptor

    override fun deserialize(decoder: Decoder): RestExtra =
        when (val e = decoder.decodeSerializableValue(JsonElement.serializer())) {
            is JsonPrimitive -> RestExtra.One(e.int)
            is JsonArray -> RestExtra.PerGroup(e.map { it.jsonPrimitive.int })
            is JsonObject -> throw IllegalArgumentException("extraSec mora biti broj ili niz")
        }

    override fun serialize(
        encoder: Encoder,
        value: RestExtra,
    ) {
        val e: JsonElement =
            when (value) {
                is RestExtra.One -> JsonPrimitive(value.sec)
                is RestExtra.PerGroup -> JsonArray(value.sec.map { JsonPrimitive(it) })
            }
        encoder.encodeSerializableValue(JsonElement.serializer(), e)
    }
}

/** Pauza talasa: s po ponavljanju + dodatak (po grupi). */
@Serializable
data class TalasRest(
    val perRepSec: Int,
    val extraSec: RestExtra? = null,
)

/** ABS/HIIT blokovi imaju isti oblik; razlikuju se po vrsti (`BlockSpec.Abs`, `BlockSpec.Hiit`). */
interface AbsHiitSpec {
    val level: Int
    val rounds: Int
    val items: List<ItemSpec>
    val workSec: Int?
    val restSec: Int?
    val rest: RestSpec?
}

/**
 * Specifikacija bloka u sablonu (BlockSpec iz TS). Svaka vrsta bloka je jedan podtip;
 * `@SerialName` je TS `kind` (= `BlockKind.code`). `label` i `meta` su zajednicki (`meta` se
 * prepisuje u `plan_block.meta`, ostaje JSON jer sadrzi i kljuceve koje samo odredjeni sablon koristi).
 */
@Serializable
sealed interface BlockSpec {
    /** Natpis za prikaz; podrazumevano se pravi iz tipa bloka. */
    val label: String?
    val meta: JsonObject?

    @Serializable
    @SerialName("ravne")
    data class Ravne(
        val sets: Int,
        val item: ItemSpec,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("top_backoff")
    data class TopBackoff(
        val top: ItemSpec,
        val backoff: List<Pct>,
        /** Baza back-off serija; podrazumevano baza vezbe iz kataloga. */
        val backoffBase: TestCode? = null,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("superset")
    data class Superset(
        val sets: Int,
        val items: List<ItemSpec>,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("kompleks")
    data class Kompleks(
        val sets: Int,
        val items: List<ItemSpec>,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("silazne")
    data class Silazne(
        /** Gornji (nominalni) procenat. */
        val from: Pct,
        /** Donji procenat: od njega se gradi (Sistem 1.3). */
        val to: Pct,
        /** Korak u procentima; podrazumevano 0.05. */
        val stepPct: Pct? = null,
        /** Broj serija; podrazumevano (from - to) / step + 1. */
        val sets: Int? = null,
        val item: ItemSpec,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("piramida_silazna")
    data class PiramidaSilazna(
        val peak: PeakSpec,
        val items: List<ItemSpec>,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("piramida_puna")
    data class PiramidaPuna(
        val peak: PeakSpec,
        val items: List<ItemSpec>,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("lestvica")
    data class Lestvica(
        val target: LadderTarget,
        /** 1 ili 2. */
        val step: Int? = null,
        val items: List<ItemSpec>,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("emom")
    data class Emom(
        val intervalSec: Int,
        val rounds: Int,
        val items: List<ItemSpec>,
        /** Opadajuca ponavljanja po krugovima: pomeraj procenta stavke po krugu, duzina = `rounds`. */
        val roundOffsets: List<Pct>? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("talas")
    data class Talas(
        /** Broj serija po grupi, npr. [5, 4, 3, 2, 1]. */
        val groups: List<Int>,
        /** Procenat po grupi, npr. [0.2, 0.3, 0.4, 0.5, 0.6]. */
        val pcts: List<Pct>,
        /** Stavke bez doziranja dobijaju procenat grupe; fiksne (AZ 1) ostaju. */
        val items: List<ItemSpec>,
        val rest: TalasRest,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("tempo")
    data class Tempo(
        val tempo: TempoCode,
        val sets: Int,
        val item: ItemSpec,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("myo")
    data class Myo(
        val pcts: List<Pct>,
        val tail: List<Int>,
        val item: ItemSpec,
        /** Pauza posle myo serije; podrazumevano Sistem 5 (`Auto`). */
        val rest: RestSpec? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("jr")
    data class Jr(
        val sets: Int,
        val peak: PeakSpec,
        val item: ItemSpec,
        val rest: RestSpec,
        /** Podrazumevano lestvica; piramida = 1...n...1. */
        val shape: SeriesShape? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("ladder")
    data class Ladder(
        val sets: Int,
        val peak: PeakSpec,
        val item: ItemSpec,
        val rest: RestSpec,
        val shape: SeriesShape? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("kruzni")
    data class Kruzni(
        val rounds: Int,
        val items: List<ItemSpec>,
        val rest: RestSpec? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    @Serializable
    @SerialName("active_rest")
    data class ActiveRest(
        val text: String,
        val exercise: ExerciseCode? = null,
        val scheme: List<Int>? = null,
        val windowSec: Int? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    /** ABS blok; placeholder (`meta.placeholder == true`, `items` prazno) popunjava biblioteka (D17-engine). */
    @Serializable
    @SerialName("abs")
    data class Abs(
        override val level: Int,
        override val rounds: Int,
        override val items: List<ItemSpec>,
        override val workSec: Int? = null,
        override val restSec: Int? = null,
        override val rest: RestSpec? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec,
        AbsHiitSpec

    @Serializable
    @SerialName("hiit")
    data class Hiit(
        override val level: Int,
        override val rounds: Int,
        override val items: List<ItemSpec>,
        override val workSec: Int? = null,
        override val restSec: Int? = null,
        override val rest: RestSpec? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec,
        AbsHiitSpec

    @Serializable
    @SerialName("tekst")
    data class Tekst(
        val text: String,
        val exercise: ExerciseCode? = null,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    /** Serija iz delova sa izdrzajem izmedju (Zimski MAXXING `4 + 5s TH + 3 + 5s TH + 2`), grade se odozdo. */
    @Serializable
    @SerialName("th_bh")
    data class ThBh(
        val sets: Int,
        val hold: HoldCode,
        val holdSec: Int,
        val from: Pct,
        val to: Pct,
        val stepPct: Pct? = null,
        /** Broj delova; podrazumevano (from - to) / step + 1. */
        val parts: Int? = null,
        val item: ItemSpec,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    /** Penalty serije (Zimski MAXXING): silazne iznad maxa; svako secenje = jedna kaznena serija. */
    @Serializable
    @SerialName("penalty")
    data class Penalty(
        val from: Pct,
        val to: Pct,
        val stepPct: Pct? = null,
        val sets: Int? = null,
        val item: ItemSpec,
        val penalty: ItemSpec,
        val rest: RestSpec,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec

    /** Jedan test test nedelje / retesta (Sistem 2; D18-engine): blok bez stavki. */
    @Serializable
    @SerialName("test")
    data class Test(
        val test: TestCode,
        val exercise: ExerciseCode,
        val protocol: TestProtocol,
        /** Beep: interval EMOM-a (Z 60s, S 30s, P 45s). */
        val intervalSec: Int? = null,
        /** Sa zastajanjem (Zs, Ns, Ps). */
        val paused: Boolean? = null,
        val perLeg: Boolean? = null,
        /** Lakat: do tehnickog otkaza sa `rir` ponavljanja u rezervi. */
        val rir: Int? = null,
        /** Uputstvo (PRD F2.1). */
        val text: String,
        override val label: String? = null,
        override val meta: JsonObject? = null,
    ) : BlockSpec
}

/** `BlockKind` bloka (isti kod kao TS `kind`). */
val BlockSpec.blockKind: BlockKind
    get() =
        when (this) {
            is BlockSpec.Ravne -> BlockKind.RAVNE
            is BlockSpec.TopBackoff -> BlockKind.TOP_BACKOFF
            is BlockSpec.Superset -> BlockKind.SUPERSET
            is BlockSpec.Kompleks -> BlockKind.KOMPLEKS
            is BlockSpec.Silazne -> BlockKind.SILAZNE
            is BlockSpec.PiramidaSilazna -> BlockKind.PIRAMIDA_SILAZNA
            is BlockSpec.PiramidaPuna -> BlockKind.PIRAMIDA_PUNA
            is BlockSpec.Lestvica -> BlockKind.LESTVICA
            is BlockSpec.Emom -> BlockKind.EMOM
            is BlockSpec.Talas -> BlockKind.TALAS
            is BlockSpec.Tempo -> BlockKind.TEMPO
            is BlockSpec.Myo -> BlockKind.MYO
            is BlockSpec.Jr -> BlockKind.JR
            is BlockSpec.Ladder -> BlockKind.LADDER
            is BlockSpec.Kruzni -> BlockKind.KRUZNI
            is BlockSpec.ActiveRest -> BlockKind.ACTIVE_REST
            is BlockSpec.Abs -> BlockKind.ABS
            is BlockSpec.Hiit -> BlockKind.HIIT
            is BlockSpec.Tekst -> BlockKind.TEKST
            is BlockSpec.Test -> BlockKind.TEST
            is BlockSpec.ThBh -> BlockKind.TH_BH
            is BlockSpec.Penalty -> BlockKind.PENALTY
        }

/** Sablonski dan (TS `TemplateDay`). */
@Serializable
data class TemplateDay(
    val role: DayRole,
    /** Redosled vaznosti upper dana pri mapiranju na raspored (PRD F3.4). */
    val priority: Int,
    /** Dan sa najtezim hvatom (AZ, top >= 80%, MAX, myo) ide samo na slot 1. */
    val heavyGrip: Boolean,
    /** Redni broj dana u nedelji sablona (1-6). */
    val day: Int,
    val title: String,
    val blocks: List<BlockSpec>,
)

/** Nedelja sablona (TS `TemplateWeek`); zaokruzivanje je uvek `ceil` (PRD D4). */
@Serializable
data class TemplateWeek(
    val index: Int,
    val phase: String,
    val rounding: String = "ceil",
    val days: List<TemplateDay>,
)

/** Dan test nedelje ili retesta (Sistem 2.2, 9.5; PRD F2.1, F2.6). */
@Serializable
data class TestDaySpec(
    /** 1-7 (normalna varijanta: dan test nedelje; lakat varijanta: pon = 1 ... ned = 7). */
    val day: Int,
    /** Samo lakat varijanta: dan rasporeda na koji je test vezan. */
    val weekday: ScheduleDay? = null,
    val dayType: DayType,
    val title: String,
    val tests: List<TestCode>,
    /** Jedan `test` blok po testu; dan odmora ima jedan `tekst` blok ili nijedan. */
    val blocks: List<BlockSpec>,
)

/** Efektivni max baze (TS `EffectiveMax`). */
@Serializable
data class EffectiveMax(
    val code: TestCode,
    val value: Int,
    val source: MaxSource,
    /** Upisani rezultat (`null` ako je izveden). */
    val raw: Int? = null,
    /** Oznaka gume (PRD F2.4), nasledjuje se i na izvedene baze. */
    val band: String? = null,
    /** Za izvedene: iz koje baze i kojim faktorom. */
    val derivedFrom: TestCode? = null,
    val factor: Double? = null,
)

/** Efektivni maxevi po bazi (TS `Partial<Record<TestCode, EffectiveMax>>`). */
typealias MaxTable = Map<TestCode, EffectiveMax>

/** Raspored nedelje (TS `Schedule`): slot za svaki dan, redosled prati `ScheduleDay.entries`. */
typealias Schedule = Map<ScheduleDay, ScheduleSlot>
