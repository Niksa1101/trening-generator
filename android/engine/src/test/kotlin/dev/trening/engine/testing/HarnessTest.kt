package dev.trening.engine.testing

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.opentest4j.AssertionFailedError

class HarnessTest {
    private fun json(text: String): JsonElement = Json.parseToJsonElement(text)

    private fun first(
        expected: String,
        actual: String,
        ignored: List<String> = emptyList(),
    ) = JsonComparator.firstDifference(json(expected), json(actual), ignored)

    // --- komparator

    @Test
    fun `null i izostavljen kljuc su jednaki`() {
        assertNull(first("""{"a":1,"b":null}""", """{"a":1}"""))
        assertNull(first("""{"a":1}""", """{"a":1,"b":null}"""))
        assertNull(first("""{"a":[{"x":null}]}""", """{"a":[{}]}"""))
    }

    @Test
    fun `broj naspram teksta i null naspram vrednosti nisu jednaki`() {
        assertEquals("$.a", first("""{"a":null}""", """{"a":0}""")?.path.toString())
        assertEquals("$.a", first("""{"a":1}""", """{"a":null}""")?.path.toString())
        assertEquals("$.a", first("""{"a":1}""", """{"a":"1"}""")?.path.toString())
        assertEquals("$.a", first("""{"a":true}""", """{"a":"true"}""")?.path.toString())
        assertEquals("$", first("""[]""", """{}""")?.path.toString())
    }

    @Test
    fun `1 i 1_0 su jednaki, brojevi se porede numericki`() {
        assertNull(first("""{"a":1}""", """{"a":1.0}"""))
        assertNull(first("""{"a":100}""", """{"a":1e2}"""))
        assertNull(first("""[0]""", """[-0]"""))
        assertNull(first("""{"a":0.1}""", """{"a":0.10}"""))
        assertEquals("$.a", first("""{"a":1}""", """{"a":1.0000001}""")?.path.toString())
    }

    @Test
    fun `booleani i tekst se porede tacno`() {
        assertNull(first("""{"a":true,"b":"x"}""", """{"b":"x","a":true}"""))
        assertEquals("$.a", first("""{"a":true}""", """{"a":false}""")?.path.toString())
        assertEquals("$.b", first("""{"a":true,"b":"x"}""", """{"a":true,"b":"y"}""")?.path.toString())
    }

    @Test
    fun `ignorisana putanja se preskace sa potomcima`() {
        val e = """{"engineVersion":"1.1.0","a":{"b":1}}"""
        val a = """{"engineVersion":"2.0.0","a":{"b":1}}"""
        assertNull(first(e, a, listOf("$.engineVersion")))
        assertNull(JsonComparator.firstDifference(json(e), json(a))) // podrazumevano ignorise engineVersion
        assertEquals("$.engineVersion", first(e, a)?.path.toString())
        assertNull(first("""{"a":{"b":1,"c":2}}""", """{"a":{"b":9,"c":8}}""", listOf("$.a")))
        assertNull(first("""{"d":[{"t":1},{"t":2}]}""", """{"d":[{"t":9},{"t":8}]}""", listOf("$.d[*].t")))
        assertEquals(
            "$.d[1].u",
            first("""{"d":[{"t":1},{"u":2}]}""", """{"d":[{"t":9},{"u":3}]}""", listOf("$.d[*].t"))?.path.toString(),
        )
    }

    @Test
    fun `prava razlika se prijavljuje sa JSON putanjom`() {
        val d =
            first(
                """{"days":[{"date":"a"},{"blocks":[{"sets":[5,5]}]}]}""",
                """{"days":[{"date":"a"},{"blocks":[{"sets":[5,6]}]}]}""",
            )
        assertNotNull(d)
        assertEquals("$.days[1].blocks[0].sets[1]", d?.path.toString())
        assertEquals("5", d?.expected)
        assertEquals("6", d?.actual)
        assertTrue(d.toString().contains("$.days[1].blocks[0].sets[1]"))
    }

    @Test
    fun `razlicita duzina niza se prijavljuje na prvom visku`() {
        val d = first("""{"a":[1,2]}""", """{"a":[1,2,3]}""")
        assertEquals("$.a[2]", d?.path.toString())
        assertNull(d?.expected)
        assertEquals("3", d?.actual)
        assertEquals("$.a[1]", first("""{"a":[1,2]}""", """{"a":[1]}""")?.path.toString())
    }

    @Test
    fun `sve razlike se skupljaju redom, dugacke vrednosti se skracuju`() {
        val diffs = JsonComparator.differences(json("""{"b":1,"a":1}"""), json("""{"a":2,"b":2}"""), emptyList())
        assertEquals(listOf("$.a", "$.b"), diffs.map { it.path.toString() })
        val long = "x".repeat(500)
        val shortened = first("""{"a":"$long"}""", """{"a":"y"}""")
        assertTrue((shortened?.expected?.length ?: 0) < 200)
    }

    @Test
    fun `obrazac putanje odbija neispravan oblik`() {
        assertThrows<IllegalArgumentException> { JsonPath.pattern("a.b") }
        assertThrows<IllegalArgumentException> { JsonPath.pattern("$.") }
        assertThrows<IllegalArgumentException> { JsonPath.pattern("$[x]") }
        assertThrows<IllegalArgumentException> { JsonPath.pattern("$[1") }
        assertThrows<IllegalArgumentException> { JsonPath.pattern("$#") }
        assertEquals("$.a[*]", JsonPath.pattern("$.a[*]").toString())
        assertTrue(JsonPath.pattern("$").covers(JsonPath().key("x")))
        assertFalse(JsonPath.pattern("$.a").covers(JsonPath()))
        assertTrue(JsonPath.pattern("$.*").covers(JsonPath().key("q").index(1)))
        assertTrue(JsonPath.pattern("$[2]").covers(JsonPath().index(2)))
        assertFalse(JsonPath.pattern("$[2]").covers(JsonPath().index(3)))
        assertFalse(JsonPath.pattern("$.a").covers(JsonPath().index(0)))
        assertFalse(JsonPath.pattern("$[*]").covers(JsonPath().key("a")))
    }

    // --- izuzeci

    private fun exception(
        case: String = "c1",
        path: String = "$.days[2].rest",
        decision: String = "D120",
    ) = ParityException(case, path, "razlog", decision)

    @Test
    fun `izuzetak potiskuje samo svoj slucaj i svoju putanju`() {
        val expected = json("""{"days":[{"rest":60},{"rest":60},{"rest":60,"reps":5}]}""")
        val actual = json("""{"days":[{"rest":60},{"rest":60},{"rest":90,"reps":6}]}""")
        val exceptions = ParityExceptions(listOf(exception()))

        val ok = JsonParity.compare("c1", expected, actual, exceptions = exceptions)
        assertEquals(listOf("$.days[2].reps"), ok.failures.map { it.path.toString() }) // nelistirana razlika pada
        assertEquals(listOf("$.days[2].rest"), ok.suppressed.map { it.path.toString() })

        val otherCase = JsonParity.compare("c2", expected, actual, exceptions = exceptions)
        assertEquals(2, otherCase.failures.size) // drugi slucaj nije pokriven

        val otherPath =
            JsonParity.compare(
                "c1",
                json("""{"days":[{"rest":1}]}"""),
                json("""{"days":[{"rest":2}]}"""),
                exceptions = exceptions,
            )
        assertEquals(1, otherPath.failures.size) // druga putanja nije pokrivena
    }

    @Test
    fun `izuzetak bez reference na odluku ne potiskuje nista`() {
        val expected = json("""{"a":1}""")
        val actual = json("""{"a":2}""")
        for (decision in listOf("", "  ", "D", "D7", "odluka", "D12x", "D??")) {
            val e = ParityExceptions(listOf(exception(path = "$.a", decision = decision)))
            assertFalse(e.entries.single().isValid, decision)
            assertFalse(JsonParity.compare("c1", expected, actual, exceptions = e).isEqual, decision)
            assertEquals(1, e.invalid().size)
        }
        val valid = ParityExceptions(listOf(exception(path = "$.a")))
        assertTrue(JsonParity.compare("c1", expected, actual, exceptions = valid).isEqual)
        assertTrue(valid.invalid().isEmpty())
    }

    @Test
    fun `izuzetak sa praznim razlogom, slucajem ili lose putanjom nije ispravan`() {
        assertFalse(ParityException("c", "$.a", " ", "D12").isValid)
        assertFalse(ParityException("", "$.a", "r", "D12").isValid)
        assertFalse(ParityException("c", "a", "r", "D12").isValid)
        assertTrue(ParityException("c", "$.a", "r", "D12").isValid)
    }

    @Test
    fun `nekoriscen izuzetak se prijavljuje kao zastareo`() {
        val e = ParityExceptions(listOf(exception(path = "$.a"), exception(case = "c9", path = "$.z")))
        JsonParity.compare("c1", json("""{"a":1}"""), json("""{"a":2}"""), exceptions = e)
        assertEquals(listOf("c9"), e.unused().map { it.case })
    }

    @Test
    fun `assertEqual pada sa putanjom prve razlike i prolazi kad je sve potisnuto`() {
        val error =
            assertThrows<AssertionFailedError> {
                JsonParity.assertEqual("slucaj", json("""{"a":{"b":1},"c":1}"""), json("""{"a":{"b":2},"c":2}"""))
            }
        val message = error.message.orEmpty()
        assertTrue(
            message.contains("[slucaj]") && message.contains("$.a.b") && message.contains("jos 1 razlika"),
            message,
        )
        JsonParity.assertEqual("slucaj", json("""{"a":1}"""), json("""{"a":1,"engineVersion":"x"}"""))
        val e = ParityExceptions(listOf(exception(case = "slucaj", path = "$.a")))
        JsonParity.assertEqual("slucaj", json("""{"a":1}"""), json("""{"a":2}"""), exceptions = e)
    }

    @Test
    fun `parse cita niz i objekat sa poljem exceptions, a neispravno odbija`() {
        val entry = """{"case":"c","path":"$.a","reason":"r","decision":"D120"}"""
        assertEquals(1, ParityExceptions.parse(json("[$entry]")).entries.size)
        assertEquals(1, ParityExceptions.parse(json("""{"exceptions":[$entry]}""")).entries.size)
        assertEquals(0, ParityExceptions.parse(json("[]")).entries.size)
        assertThrows<IllegalStateException> { ParityExceptions.parse(json("""{"x":1}""")) }
        assertThrows<IllegalStateException> { ParityExceptions.parse(json("""[1]""")) }
        assertThrows<IllegalStateException> {
            ParityExceptions.parse(
                json("""[{"case":"c","path":"$.a","reason":"r"}]"""),
            )
        }
        assertThrows<IllegalStateException> {
            ParityExceptions.parse(json("""[{"case":"c","path":"$.a","reason":"r","decision":"nema"}]"""))
        }
    }

    @Test
    fun `load vraca prazno kad parity-exceptions json ne postoji`() {
        // fajl se pojavljuje tek kad neki port tiket dokumentuje odstupanje; do tada je lista prazna
        val loaded = ParityExceptions.load()
        assertTrue(loaded.invalid().isEmpty())
    }

    // --- loader i tagovi

    @Test
    fun `loader cita fixture i nabraja fajlove sortirano`() {
        assertTrue(Fixtures.text("parity/canonical.json").startsWith("{"))
        assertTrue(Fixtures.jsonObject("parity/canonical.json").containsKey("canonical"))
        assertEquals(138, Fixtures.list("parity", "cycle-").size)
        assertEquals(Fixtures.list("parity", "cycle-").sorted(), Fixtures.list("parity", "cycle-"))
        assertNull(Fixtures.textOrNull("parity/nema-ovog-fajla.json"))
        assertThrows<IllegalStateException> { Fixtures.text("parity/nema-ovog-fajla.json") }
        assertThrows<IllegalStateException> { Fixtures.list("nema-foldera") }
        assertThrows<IllegalStateException> { Fixtures.jsonObject("parity/nema.json") }
    }

    @Test
    fun `tag anotacije nose imena iz TECH 10_1`() {
        val tags =
            listOf(Golden::class, Parity::class, Property::class, V2::class, Slow::class).map { annotation ->
                annotation.java.getAnnotation(Tag::class.java).value
            }
        assertEquals(listOf("golden", "parity", "property", "v2", "slow"), tags)
        assertEquals(tags, listOf(Tags.GOLDEN, Tags.PARITY, Tags.PROPERTY, Tags.V2, Tags.SLOW))
    }
}
