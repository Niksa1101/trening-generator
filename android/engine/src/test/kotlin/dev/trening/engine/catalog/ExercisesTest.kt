package dev.trening.engine.catalog

import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.Pattern
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.fromCode
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonComparator
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Port `exercises.test.ts` + paritet sa `parity/catalog.json` (TS 1.1.0).
 * Paritet poredi samo legacy polja i legacy vezbe; v2 dodaci (T026) imaju svoj test (`ExerciseCatalogV2Test`).
 */
class ExercisesTest {
    private val fixture: JsonObject = Fixtures.jsonObject("parity/catalog.json")

    /** Vezbe koje TS katalog nema (v2), posle TS vezbi u redosledu enum-a. */
    private val v2Codes = listOf(ExerciseCode.ODRUCENJE_BUCICAMA)

    private val legacyKeys: Set<String> =
        fixture
            .getValue("exercises")
            .jsonArray
            .flatMap { it.jsonObject.keys }
            .toSet()

    private fun codes(name: String): List<String> = fixture.getValue(name).jsonArray.map { it.jsonPrimitive.content }

    private fun base(vararg codes: ExerciseCode): List<TestCode?> = codes.map { getExercise(it).defaultBase }

    private fun names(codes: List<ExerciseCode>): List<String> = codes.map { it.code }

    // --- paritet

    @Test
    @Parity
    fun `serijalizovan katalog je isti kao parity catalog json`() {
        val legacy = EXERCISES.values.filter { it.code !in v2Codes }
        val encoded = EngineJson.encodeToJsonElement(ListSerializer(Exercise.serializer()), legacy).jsonArray
        val actual = JsonArray(encoded.map { e -> JsonObject(e.jsonObject.filterKeys { it in legacyKeys }) })
        val diff = JsonComparator.firstDifference(fixture.getValue("exercises"), actual)
        assertNull(diff, diff.toString())
    }

    @Test
    @Parity
    fun `redosled kataloga je redosled TS-a i redosled enum-a`() {
        val expected = codes("exerciseOrder") + v2Codes.map { it.code }
        assertEquals(expected, names(EXERCISES.keys.toList()))
        assertEquals(expected, ExerciseCode.entries.map { it.code })
        val enumCodes =
            fixture
                .getValue("enums")
                .jsonObject
                .getValue("EXERCISE_CODES")
                .jsonArray
        assertEquals(codes("exerciseOrder"), enumCodes.map { it.jsonPrimitive.content })
        assertEquals(codes("exerciseOrder").size + v2Codes.size, EXERCISES.size)
    }

    @Test
    @Parity
    fun `porodice, obrasci i porodica propadanja kao u TS-u`() {
        val byFamily = fixture.getValue("byFamily").jsonObject
        val legacyFamilies = ExerciseFamily.entries.filter { it != ExerciseFamily.AKCESORIJA }
        assertEquals(legacyFamilies.map { it.code }.sorted(), byFamily.keys.sorted())
        for (family in legacyFamilies) {
            val expected = byFamily.getValue(family.code).jsonArray.map { it.jsonPrimitive.content }
            assertEquals(expected, names(exercisesByFamily(family)), family.code)
        }
        assertEquals(listOf("odrucenje_bucicama"), names(exercisesByFamily(ExerciseFamily.AKCESORIJA)))
        val byPattern = fixture.getValue("byPattern").jsonObject
        assertEquals(Pattern.entries.map { it.code }.sorted(), byPattern.keys.sorted())
        for (pattern in Pattern.entries) {
            val expected =
                byPattern.getValue(pattern.code).jsonArray.map { it.jsonPrimitive.content } +
                    v2Codes.filter { getExercise(it).pattern == pattern }.map { it.code }
            assertEquals(expected, names(exercisesByPattern(pattern)), pattern.code)
        }
        val dips = codes("dipsFamily")
        assertEquals(dips, names(ExerciseCode.entries.filter(::isDipsFamily)))
    }

    @Test
    @Parity
    fun `isExerciseCode vektori`() {
        val vectors: JsonArray = fixture.getValue("isExerciseCode").jsonArray
        assertTrue(vectors.size > ExerciseCode.entries.size)
        for (v in vectors) {
            val code =
                v.jsonObject
                    .getValue("code")
                    .jsonPrimitive.content
            val expected =
                v.jsonObject
                    .getValue("result")
                    .jsonPrimitive.content
                    .toBoolean()
            assertEquals(expected, isExerciseCode(code), "isExerciseCode($code)")
        }
    }

    // --- port exercises.test.ts

    @Test
    fun `svaki kod ima definiciju, ascii snake_case, naziv i ispravnu bazu`() {
        assertEquals(ExerciseCode.entries.map { it.code }.sorted(), names(EXERCISES.keys.toList()).sorted())
        val snake = Regex("^[a-z0-9]+(_[a-z0-9]+)*$")
        for (code in ExerciseCode.entries) {
            val d = EXERCISES.getValue(code)
            assertEquals(code, d.code)
            assertTrue(snake.matches(code.code), code.code)
            assertTrue(d.name.isNotEmpty(), code.code)
            assertTrue(d.defaultBase == null || d.defaultBase in TestCode.entries, code.code)
        }
    }

    @Test
    fun `baze po Sistemu 3`() {
        val z = TestCode.Z
        val n = TestCode.N
        assertEquals(
            listOf(z, n, n, n),
            base(
                ExerciseCode.ZGIB,
                ExerciseCode.NEUTRALNI_ZGIB,
                ExerciseCode.SIROKI_NEUTRALNI_ZGIB,
                ExerciseCode.CHIN_UP,
            ),
        )
        assertEquals(
            listOf(TestCode.AZ, TestCode.A, TestCode.A),
            base(ExerciseCode.APSOLUTNI_ZGIB, ExerciseCode.AUSTRALIJSKI_ZGIB, ExerciseCode.AUSTRALIJSKI_CHIN_UP),
        )
        assertEquals(
            listOf(TestCode.P, TestCode.P, TestCode.P, TestCode.S),
            base(
                ExerciseCode.PROPADANJE,
                ExerciseCode.PROPADANJE_NA_SIPCI,
                ExerciseCode.SKULLCRUSHER,
                ExerciseCode.BENCH_DIPS,
            ),
        )
        assertEquals(
            listOf(TestCode.S, TestCode.S, TestCode.S),
            base(ExerciseCode.INCLINE_SKLEK, ExerciseCode.DECLINE_SKLEK, ExerciseCode.PIKE_SKLEK),
        )
        assertEquals(
            listOf(TestCode.BUR, TestCode.BUR, TestCode.BUR),
            base(ExerciseCode.BURPI, ExerciseCode.POLU_BURPI, ExerciseCode.BURPI_SA_SKLEKOM),
        )
        assertEquals(
            listOf(TestCode.B, TestCode.B, TestCode.B, null),
            base(
                ExerciseCode.BUGARSKI_CUCANJ,
                ExerciseCode.GLUTE_LEVER,
                ExerciseCode.HAMSTRING_LEVER_1N,
                ExerciseCode.WALL_SIT,
            ),
        )
        assertEquals(listOf<TestCode?>(TestCode.P_GUMA), base(ExerciseCode.PROPADANJE_GUMA))
    }

    @Test
    fun `porodica propadanja (13_6), obrasci (12_1), hvat (13_5), vis (F8_4)`() {
        assertEquals(
            listOf("bench_dips", "propadanje", "propadanje_na_sipci", "skullcrusher"),
            names(exercisesByFamily(ExerciseFamily.PROPADANJE)).sorted(),
        )
        assertTrue(isDipsFamily(ExerciseCode.BENCH_DIPS))
        assertFalse(isDipsFamily(ExerciseCode.SKLEK))
        assertTrue(ExerciseCode.AUSTRALIJSKI_CHIN_UP in exercisesByPattern(Pattern.VUCA))
        assertTrue(ExerciseCode.BENCH_DIPS in exercisesByPattern(Pattern.POTISAK))
        assertTrue(ExerciseCode.WALL_SIT in exercisesByPattern(Pattern.NOGE))
        assertEquals("chin", getExercise(ExerciseCode.CHIN_UP).grip?.code)
        assertEquals("siroki", getExercise(ExerciseCode.SIROKI_NEUTRALNI_ZGIB).grip?.code)
        assertTrue(getExercise(ExerciseCode.PODIZANJE_NOGU_VIS).hang)
        val dipsBar = getExercise(ExerciseCode.PROPADANJE_NA_SIPCI)
        assertTrue(dipsBar.bar)
        assertFalse(dipsBar.hang)
        val rehab = getExercise(ExerciseCode.REHAB_PODLAKTICE)
        assertNull(rehab.pattern)
        assertEquals("tekst", rehab.unit.code)
        assertTrue(getExercise(ExerciseCode.BUGARSKI_CUCANJ).perLeg)
    }

    @Test
    fun `isExerciseCode i nepoznat kod`() {
        assertTrue(isExerciseCode("zgib"))
        assertFalse(isExerciseCode("toString"))
        assertFalse(isExerciseCode(""))
        assertNull(fromCode<ExerciseCode>("nema"))
    }
}
