@file:UseSerializers(LocalDateIso::class)

package dev.trening.engine.trainingmax

import dev.trening.engine.bases.BandRequirement
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineStamp
import dev.trening.engine.model.Goal
import dev.trening.engine.model.LocalDateIso
import dev.trening.engine.model.Modification
import dev.trening.engine.model.ReasonCode
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.TestComparability
import dev.trening.engine.model.TestProtocol
import dev.trening.engine.model.TestResultStatus
import dev.trening.engine.model.TmReason
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import java.time.LocalDate

// Ugovor `resolveTests` (PRD F19). Implementacija: ResolveTests.kt (T028).

/** Zakljucan test zapis (`test_observation`). Beep je nivo (`observedLevel`, ceo broj), ne ponavljanja. */
@Serializable
data class TestRecord(
    val testCode: TestCode,
    val protocol: TestProtocol,
    val status: TestResultStatus,
    val date: LocalDate,
    val observedReps: Int? = null,
    val reportedRir: Int? = null,
    val observedLevel: Int? = null,
    /** Kljuc uporedivosti: pokret, hvat, tehnika, tempo, guma, visina oslonca, protokol (F19.1). */
    val conditionsKey: String? = null,
    /** Guma (F2.4): rezultat ispod minimuma bez gume trazi ponovni test sa gumom. */
    val bandLabel: String? = null,
)

@Serializable
data class TestResolutionInput(
    val goal: Goal,
    val nextGoal: Goal? = null,
    val elbowMode: Boolean,
    val elbowPhase: ElbowPhase? = null,
    val dipsPhase: DipsPhase? = null,
    /** Prethodni zakljucani rezultati (npr. retest prethodnog ciklusa). */
    val previous: List<TestRecord> = emptyList(),
    /** Rezultati tekuce baterije. */
    val current: List<TestRecord> = emptyList(),
    /** Dodatno zabranjeni testovi (npr. korisnicka ogranicenja); ne testiraju se i ne traze se. */
    val forbiddenTests: List<TestCode> = emptyList(),
    /** Uslovi novog testa po kodu (kljuc uporedivosti); prethodni rezultat sa drugim kljucem se ne koristi ponovo. */
    val intendedConditions: Map<TestCode, String> = emptyMap(),
    /** Zaključana baterija prethodnog ciklusa. Prenose se samo prethodno potvrđene baze. */
    val retestContinuation: RetestContinuation? = null,
)

@Serializable
data class RetestContinuation(
    val previousMaxes: Map<TestCode, ConfirmedTrainingMax>,
)

@Serializable
data class ConfirmedTrainingMax(
    val value: Int,
    val bandLabel: String? = null,
)

/**
 * Test koji baterija trazi (ili ne trazi, uz razlog). `status == null`: test treba uraditi.
 * `OBSERVED`: vrednost vec postoji (tekuca baterija, ili [reusedFrom] iz prethodnog retesta) i test se ne ponavlja.
 * `DEFERRED` / `NOT_TESTED`: test se ne radi ([reason]); baza i dalje može doći iz drugog dozvoljenog izvora.
 */
@Serializable
data class RequiredTest(
    val testCode: TestCode,
    val protocol: TestProtocol,
    val status: TestResultStatus? = null,
    val reason: ReasonCode? = null,
    /** Ciljani RIR submaksimalnog testa (lakat, F2.6); null za ostale protokole. */
    val targetRir: Int? = null,
    /** Obavezna baza bez upotrebljive vrednosti ili dozvoljene zamene, bez obzira na status testa. */
    val blocking: Boolean = false,
    /** Rezultat je preuzet iz prethodnog retesta sa ovog datuma (F19.3 PK). */
    val reusedFrom: LocalDate? = null,
    /** Ako test izostane, baza se izvodi iz ove baze (Sistem 3, F2.5) i oznacena je kao izvedena. */
    val derivedFrom: TestCode? = null,
)

/** Predlog `training_max_revision` (F19.2): observed, estimated i konzervativni TM su odvojeni. */
@Serializable
data class TrainingMaxProposal(
    val baseCode: TestCode,
    val observed: Int? = null,
    val estimated: Int? = null,
    val trainingMax: Int,
    val reason: TmReason,
    val reasonCode: ReasonCode,
    val comparability: TestComparability,
    /** `observed` je beep nivo, ne ponavljanja: nema RIR-a ni procene. */
    val isLevel: Boolean = false,
    /** Procena nije PR (F19.2): uvek `false`, polje postoji da UI nikad ne prikaze rekord. */
    val pr: Boolean = false,
    /** Izvedena baza (F2.5): izvor i faktor u bazisnim poenima (8000 = 0.8). */
    val derivedFrom: TestCode? = null,
    val factorBp: Int? = null,
    /** Dodatni konzervativni faktor u bazisnim poenima (DB `conservative_factor_bp`), samo kad je < 10000. */
    val conservativeFactorBp: Int? = null,
    val protocol: TestProtocol? = null,
    val bandLabel: String? = null,
)

@Serializable
data class TestResolution(
    val tests: List<RequiredTest>,
    val trainingMaxes: List<TrainingMaxProposal> = emptyList(),
    val modifications: List<Modification> = emptyList(),
    val stamp: EngineStamp,
    /** Kodovi testova sa `blocking = true`, redom kojim su navedeni u `tests`. */
    val missing: List<TestCode> = emptyList(),
    /** Baze ispod minimuma bez gume: traze ponovni test sa gumom (F2.4). */
    val bandRetest: List<BandRequirement> = emptyList(),
    /** Plan "bez apsolutnog zgiba" (AZ < 5, prazno ili lakat). */
    val bezAZ: Boolean = false,
    /** Plan bez P trening maxa koristi dozvoljene zamene od S (F2.6). */
    val noDipsMax: Boolean = false,
    /** Uneti rezultati zabranjenih ili odlozenih testova, ne koriste se. */
    val ignored: List<TestCode> = emptyList(),
) {
    /** Sve obavezne baze imaju vrednost ili dozvoljeni bezbedni put. */
    val canBuildPlan: Boolean get() = missing.isEmpty()
}
