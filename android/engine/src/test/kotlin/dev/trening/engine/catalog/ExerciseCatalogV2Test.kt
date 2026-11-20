package dev.trening.engine.catalog

import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import dev.trening.engine.model.EngineException
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TestCode
import kotlinx.serialization.builtins.ListSerializer
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v2 podaci kataloga (T026): tagovi, oprema, tkivo, dozvole faza, accessory (PRD F17, F20). */
class ExerciseCatalogV2Test {
    private fun ex(code: ExerciseCode) = getExercise(code)

    private fun elbow(code: ExerciseCode) = ex(code).allowedElbowPhases

    private fun dips(code: ExerciseCode) = ex(code).allowedDipsPhases

    // --- potpunost

    @Test
    fun `svaka vezba ima misicne tagove, tkivo i definisanu opremu`() {
        for (e in EXERCISES.values) {
            if (e.code != ExerciseCode.MOBILNOST) {
                assertTrue(e.directMuscles.isNotEmpty(), "${e.code.code}: direktni misici")
            }
            assertTrue(e.tissues.isNotEmpty(), "${e.code.code}: tkivo")
            assertEquals(e.directMuscles.distinct(), e.directMuscles, "${e.code.code}: duplikati")
            assertTrue(
                e.directMuscles.intersect(e.indirectMuscles.toSet()).isEmpty(),
                "${e.code.code}: direktni != indirektni",
            )
            assertEquals(e.tissues.map { it.tissue }.distinct(), e.tissues.map { it.tissue }, "${e.code.code}: tkivo")
            assertEquals(e.equipment.distinct(), e.equipment, "${e.code.code}: oprema")
        }
    }

    @Test
    fun `oprema prati sipku, pregradu i tezinu`() {
        for (e in EXERCISES.values) {
            // `bar` (sipka) i `hang` (vis) iz legacy polja moraju da se slazu sa opremom
            val needsBar = e.bar
            val hasBarEquipment = EquipmentKind.PULLUP_BAR in e.equipment || EquipmentKind.LOW_BAR in e.equipment
            if (needsBar) assertTrue(hasBarEquipment, "${e.code.code}: sipka")
            if (e.hang) assertTrue(EquipmentKind.PULLUP_BAR in e.equipment, "${e.code.code}: vis")
        }
        assertEquals(listOf(EquipmentKind.DIP_BARS), ex(ExerciseCode.PROPADANJE).equipment)
        assertEquals(listOf(EquipmentKind.DUMBBELL), ex(ExerciseCode.ODRUCENJE_BUCICAMA).equipment)
        assertEquals(listOf(EquipmentKind.SUPPORT), ex(ExerciseCode.DECLINE_SKLEK).equipment)
        assertEquals(listOf(EquipmentKind.LOW_BAR), ex(ExerciseCode.AUSTRALIJSKI_ZGIB).equipment)
        assertTrue(ex(ExerciseCode.SKLEK).equipment.isEmpty())
        assertTrue(EquipmentKind.BAND in ex(ExerciseCode.PROPADANJE_GUMA).equipment)
    }

    @Test
    fun `misicni tagovi za specijalizaciju (F20)`() {
        // gornji deo grudi i srednji deltoid su ciljevi podrazumevanog profila (F20.1)
        assertTrue(MuscleGroup.CHEST_UPPER in ex(ExerciseCode.DECLINE_SKLEK).directMuscles)
        assertEquals(listOf(MuscleGroup.DELT_SIDE), ex(ExerciseCode.ODRUCENJE_BUCICAMA).directMuscles)
        assertTrue(MuscleGroup.CHEST_UPPER !in ex(ExerciseCode.INCLINE_SKLEK).directMuscles)
        assertTrue(MuscleGroup.LATS in ex(ExerciseCode.ZGIB).directMuscles)
        assertTrue(MuscleGroup.QUADS in ex(ExerciseCode.CUCANJ).directMuscles)
        val pushUps = ExerciseFamily.SKLEK
        assertTrue(exercisesByFamily(pushUps).all { MuscleGroup.TRICEPS in ex(it).directMuscles })
    }

    @Test
    fun `tkivo - hvat, propadanje i decline (F17)`() {
        fun level(
            code: ExerciseCode,
            tissue: Tissue,
        ) = ex(code).tissues.firstOrNull { it.tissue == tissue }?.level
        assertEquals(LoadLevel.HIGH, level(ExerciseCode.CHIN_UP, Tissue.ELBOW_INNER))
        assertEquals(LoadLevel.HIGH, level(ExerciseCode.ZGIB, Tissue.ELBOW_OUTER))
        for (c in exercisesByFamily(ExerciseFamily.PROPADANJE)) {
            assertEquals(LoadLevel.HIGH, level(c, Tissue.ELBOW_POSTERIOR), c.code)
        }
        assertEquals(LoadLevel.HIGH, level(ExerciseCode.DECLINE_SKLEK, Tissue.SHOULDER))
        // odrucenje ne pretpostavlja da ne opterecuje lakat (F20.3)
        assertNotNull(level(ExerciseCode.ODRUCENJE_BUCICAMA, Tissue.ELBOW_OUTER))
        assertNotNull(level(ExerciseCode.ODRUCENJE_BUCICAMA, Tissue.WRIST_GRIP))
        assertNull(level(ExerciseCode.CUCANJ, Tissue.ELBOW_OUTER))
    }

    // --- accessory (F20.1, F20.3)

    @Test
    fun `odrucenje bucicama - gramovi po bucici, bez baze i max testa`() {
        val e = ex(ExerciseCode.ODRUCENJE_BUCICAMA)
        assertEquals("Odručenje bučicama", e.name)
        assertNull(e.defaultBase)
        assertEquals(LoadParam.EXTERNAL_G, e.loadParam)
        assertFalse(e.percentOfMax)
        assertEquals(ExerciseFamily.AKCESORIJA, e.family)
        assertEquals(Pattern.POTISAK, e.pattern)
        assertTrue(e.requiresTolerance)
        assertFalse(e.hang || e.bar || e.perLeg)
    }

    @Test
    fun `racunanje odrucenja iz MAX S ili bilo kog maxa pada`() {
        val noBase = assertThrows(EngineException::class.java) { percentBase(ExerciseCode.ODRUCENJE_BUCICAMA) }
        assertEquals("no_max_base", noBase.code)
        for (base in TestCode.entries) {
            val ex = assertThrows(EngineException::class.java) { percentBase(ExerciseCode.ODRUCENJE_BUCICAMA, base) }
            assertEquals("no_max_base", ex.code, base.code)
        }
        // nijedna vezba bez baze i bez override-a ne daje bazu
        for (e in EXERCISES.values.filter { it.defaultBase == null }) {
            assertThrows(EngineException::class.java) { percentBase(e.code) }
        }
    }

    @Test
    fun `percentBase za obicne vezbe prati bazu ili override`() {
        assertEquals(TestCode.Z, percentBase(ExerciseCode.ZGIB))
        assertEquals(TestCode.Zs, percentBase(ExerciseCode.ZGIB, TestCode.Zs))
        assertEquals(TestCode.S, percentBase(ExerciseCode.DECLINE_SKLEK))
        // vezba bez baze ali sa overrideom (npr. pred-vezba) i dalje radi: override je namerna baza stavke
        assertEquals(TestCode.S, percentBase(ExerciseCode.USKI_SKLEK))
        assertEquals(TestCode.S, percentBase(ExerciseCode.ZADRZAJ_GORE_PROPADANJE, TestCode.S))
    }

    @Test
    fun `samo odrucenje nema procenat od maxa medju vezbama sa spoljnim parametrom`() {
        assertEquals(
            listOf(ExerciseCode.ODRUCENJE_BUCICAMA),
            EXERCISES.values.filter { it.loadParam == LoadParam.EXTERNAL_G }.map { it.code },
        )
        assertEquals(
            listOf(ExerciseCode.DECLINE_SKLEK),
            EXERCISES.values.filter { it.loadParam == LoadParam.SUPPORT_HEIGHT_CM }.map { it.code },
        )
    }

    @Test
    fun `decline sklek - visina oslonca u cm i varijanta`() {
        val e = ex(ExerciseCode.DECLINE_SKLEK)
        assertEquals(LoadParam.SUPPORT_HEIGHT_CM, e.loadParam)
        assertTrue(e.hasVariant)
        assertTrue(e.requiresTolerance)
        assertFalse(e.rehabSubstitute)
        assertEquals(TestCode.S, e.defaultBase) // legacy (Letnji); v2 doza se kalibrise visinom (T049)
        assertEquals(1, EXERCISES.values.count { it.hasVariant })
    }

    @Test
    fun `incline vezbe su zamena u rehabilitaciji`() {
        assertEquals(
            listOf(ExerciseCode.INCLINE_SKLEK, ExerciseCode.USKI_INCLINE_SKLEK),
            EXERCISES.values.filter { it.rehabSubstitute }.map { it.code },
        )
        assertTrue(ExerciseCode.DECLINE_SKLEK !in EXERCISES.values.filter { it.rehabSubstitute }.map { it.code })
    }

    // --- dozvole faza (Sistem 13.2, 13.5, 13.6, PRD F8.4)

    @Test
    fun `AZ tek u L4, skullcrusher i hvatovi od L3`() {
        assertEquals(listOf(ElbowPhase.L4), elbow(ExerciseCode.APSOLUTNI_ZGIB))
        val l3 = listOf(ElbowPhase.L3, ElbowPhase.L4)
        for (c in listOf(
            ExerciseCode.SKULLCRUSHER,
            ExerciseCode.CHIN_UP,
            ExerciseCode.SIROKI_NEUTRALNI_ZGIB,
            ExerciseCode.AUSTRALIJSKI_CHIN_UP,
        )) {
            assertEquals(l3, elbow(c), c.code)
        }
        // neutralni zgib, australijski i zgib su zamene i radni pokreti vec u L0
        for (c in listOf(ExerciseCode.NEUTRALNI_ZGIB, ExerciseCode.AUSTRALIJSKI_ZGIB, ExerciseCode.ZGIB)) {
            assertEquals(ElbowPhase.entries, elbow(c), c.code)
        }
        assertEquals(2, ex(ExerciseCode.APSOLUTNI_ZGIB).entryStableWeeks)
    }

    @Test
    fun `porodica propadanja tek u P4, pred-vezbe od svoje faze`() {
        for (c in exercisesByFamily(ExerciseFamily.PROPADANJE)) {
            assertEquals(listOf(DipsPhase.P4), dips(c), c.code)
            // L faze propadanje ne zabranjuju (tok P je nezavisan, 13.2)
            assertTrue(DipsPhase.P3 !in dips(c))
        }
        assertEquals(listOf(DipsPhase.P4), dips(ExerciseCode.BENCH_DIPS))
        assertEquals(2, ex(ExerciseCode.BENCH_DIPS).entryStableWeeks)
        assertEquals(2, ex(ExerciseCode.PROPADANJE_NA_SIPCI).entryStableWeeks)
        assertEquals(0, ex(ExerciseCode.PROPADANJE).entryStableWeeks)
        assertEquals(DipsPhase.entries, dips(ExerciseCode.ZADRZAJ_GORE_PROPADANJE))
        assertEquals(DipsPhase.entries, dips(ExerciseCode.EKSTENZIJA_TRICEPSA_GUMA))
        assertEquals(DipsPhase.entries.drop(1), dips(ExerciseCode.ZADRZAJ_POLA_PUTA_PROPADANJE))
        assertEquals(DipsPhase.entries.drop(2), dips(ExerciseCode.NEGATIV_PROPADANJE))
        assertEquals(DipsPhase.entries.drop(3), dips(ExerciseCode.PROPADANJE_GUMA))
        // sklek i uski sklek nisu u porodici propadanja: dozvoljeni u svim P fazama
        assertEquals(DipsPhase.entries, dips(ExerciseCode.SKLEK))
        assertEquals(DipsPhase.entries, dips(ExerciseCode.USKI_INCLINE_SKLEK))
    }

    @Test
    fun `burpi od L2, vis u ABS od L3`() {
        for (c in listOf(ExerciseCode.BURPI, ExerciseCode.BURPI_SA_SKLEKOM, ExerciseCode.POLU_BURPI)) {
            assertEquals(ElbowPhase.entries.drop(2), elbow(c), c.code)
        }
        assertEquals(ElbowPhase.entries, elbow(ExerciseCode.POLU_BURPI_BEZ_SKLEKA))
        for (c in listOf(ExerciseCode.PODIZANJE_NOGU_VIS, ExerciseCode.TOES_TO_BAR)) {
            assertEquals(ElbowPhase.entries.drop(3), elbow(c), c.code)
        }
        assertEquals(ElbowPhase.entries, elbow(ExerciseCode.PODIZANJE_NOGU_LEZECI))
    }

    @Test
    fun `isAllowedIn kombinuje L i P fazu`() {
        val dipsEx = ex(ExerciseCode.PROPADANJE)
        assertTrue(dipsEx.isAllowedIn(null, null))
        assertTrue(dipsEx.isAllowedIn(ElbowPhase.L0, DipsPhase.P4))
        assertFalse(dipsEx.isAllowedIn(ElbowPhase.L4, DipsPhase.P3))
        assertFalse(dipsEx.isAllowedIn(null, DipsPhase.P0))
        val az = ex(ExerciseCode.APSOLUTNI_ZGIB)
        assertFalse(az.isAllowedIn(ElbowPhase.L3, DipsPhase.P0))
        assertTrue(az.isAllowedIn(ElbowPhase.L4, DipsPhase.P0))
        assertTrue(az.isAllowedIn(ElbowPhase.L4, null))
    }

    /** Zabranjene vezbe iz Sistem 13.2 / 13.5 po L fazi, prepisane iz dokumenta (nezavisno od koda). */
    @Test
    fun `dozvole prate tabelu zabranjenih vezbi po L fazama`() {
        val forbidden: Map<ElbowPhase, Set<ExerciseCode>> =
            mapOf(
                ElbowPhase.L0 to setOf(ExerciseCode.APSOLUTNI_ZGIB, ExerciseCode.CHIN_UP, ExerciseCode.SKULLCRUSHER),
                ElbowPhase.L1 to setOf(ExerciseCode.APSOLUTNI_ZGIB, ExerciseCode.CHIN_UP, ExerciseCode.SKULLCRUSHER),
                ElbowPhase.L2 to setOf(ExerciseCode.APSOLUTNI_ZGIB, ExerciseCode.CHIN_UP, ExerciseCode.SKULLCRUSHER),
                ElbowPhase.L3 to setOf(ExerciseCode.APSOLUTNI_ZGIB),
                ElbowPhase.L4 to emptySet(),
            )
        for ((phase, codes) in forbidden) {
            for (c in codes) assertFalse(phase in elbow(c), "${c.code} u ${phase.code}")
        }
        // 13.5: zamene L0-L2 (hvat) i propadanja po P tabeli
        for (phase in listOf(ElbowPhase.L0, ElbowPhase.L1, ElbowPhase.L2)) {
            for (c in listOf(ExerciseCode.SIROKI_NEUTRALNI_ZGIB, ExerciseCode.AUSTRALIJSKI_CHIN_UP)) {
                assertFalse(phase in elbow(c), "${c.code} u ${phase.code}")
            }
        }
        // nista vise nije zabranjeno van popisa: sve ostalo je dozvoljeno u svakoj L fazi (osim burpi / vis F8.4)
        val tableControlled =
            forbidden.values.flatten().toSet() +
                setOf(
                    ExerciseCode.SIROKI_NEUTRALNI_ZGIB,
                    ExerciseCode.AUSTRALIJSKI_CHIN_UP,
                    ExerciseCode.BURPI,
                    ExerciseCode.BURPI_SA_SKLEKOM,
                    ExerciseCode.POLU_BURPI,
                    ExerciseCode.PODIZANJE_NOGU_VIS,
                    ExerciseCode.TOES_TO_BAR,
                )
        for (e in EXERCISES.values.filter { it.code !in tableControlled }) {
            assertEquals(ElbowPhase.entries, e.allowedElbowPhases, e.code.code)
        }
    }

    @Test
    fun `svaka vezba je dozvoljena u L4 i P4 (nista nije trajno zabranjeno)`() {
        for (e in EXERCISES.values) {
            assertTrue(e.isAllowedIn(ElbowPhase.L4, DipsPhase.P4), e.code.code)
            assertTrue(e.allowedElbowPhases.isNotEmpty() && e.allowedDipsPhases.isNotEmpty())
            // dozvola raste sa fazom: nema rupa u nizu
            assertEquals(
                e.allowedElbowPhases,
                ElbowPhase.entries.drop(ElbowPhase.entries.size - e.allowedElbowPhases.size),
            )
            assertEquals(e.allowedDipsPhases, DipsPhase.entries.drop(DipsPhase.entries.size - e.allowedDipsPhases.size))
        }
    }

    @Test
    fun `serijalizacija v2 polja prolazi kroz JSON`() {
        val list = EXERCISES.values.toList()
        val serializer = ListSerializer(Exercise.serializer())
        val json = EngineJson.encodeToString(serializer, list)
        assertEquals(list, EngineJson.decodeFromString(serializer, json))
        assertTrue(json.contains("\"external_g\"") && json.contains("\"support_height_cm\""))
        assertTrue(json.contains("\"delt_side\"") && json.contains("\"elbow_posterior\""))
    }

    @Test
    fun `tkivo i nivo imaju stabilne kodove`() {
        assertEquals(
            listOf(
                "elbow_outer",
                "elbow_inner",
                "elbow_posterior",
                "shoulder",
                "wrist_grip",
                "knee",
                "hip",
                "lower_back",
                "ankle_foot",
            ),
            Tissue.entries.map { it.code },
        )
        assertEquals(listOf("low", "moderate", "high"), LoadLevel.entries.map { it.code })
        assertEquals(listOf("none", "external_g", "support_height_cm"), LoadParam.entries.map { it.code })
    }
}
