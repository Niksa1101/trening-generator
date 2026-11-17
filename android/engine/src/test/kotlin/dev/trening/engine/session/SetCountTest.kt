package dev.trening.engine.session

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockMeta
import dev.trening.engine.model.metaOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port `web/tests/plan/set-count.test.ts` + brojanje po D44 (PRD F5.3). */
class SetCountTest {
    private fun item(
        position: Int,
        reps: Int? = null,
        scheme: List<Int>? = null,
        durationSec: Int? = null,
        cancelledFromSet: Int? = null,
    ) = SessionItem(position, reps, scheme, durationSec, cancelledFromSet)

    private fun block(
        kind: BlockKind,
        sets: Int?,
        meta: BlockMeta = JsonObject(emptyMap()),
        items: List<SessionItem> = emptyList(),
    ) = SessionBlock(position = 0, kind = kind, sets = sets, meta = meta, items = items)

    private val rotate = "rotate" to JsonPrimitive(true)

    @Test
    fun `ravne i superset - plan_block sets po stavci`() {
        val items = listOf(item(0, reps = 10), item(1, reps = 8))
        val b = block(BlockKind.SUPERSET, 4, items = items)
        assertEquals(4, itemSetCount(b, items[0], 2))
        assertEquals(8, blockSetCount(b))
    }

    @Test
    fun `sets null se racuna kao jedna serija`() {
        assertEquals(1, itemSetCount(block(BlockKind.RAVNE, null), item(0, reps = 5), 1))
    }

    @Test
    fun `sema piramida top backoff myo - stepenik je serija, cilj iz seme`() {
        val b = block(BlockKind.PIRAMIDA_PUNA, 9)
        val it = item(0, scheme = listOf(2, 4, 6, 4, 2))
        assertEquals(5, itemSetCount(b, it, 1))
        assertEquals(SetTarget(6, null), setTarget(it, 2))
    }

    @Test
    fun `JR i ladder - lestvice x stepenici`() {
        val it = item(0, scheme = listOf(1, 2, 3, 4))
        assertEquals(12, itemSetCount(block(BlockKind.JR, 3), it, 1))
        assertEquals(12, itemSetCount(block(BlockKind.LADDER, 3), it, 1))
        assertEquals(SetTarget(2, null), setTarget(it, 5))
    }

    @Test
    fun `lestvica i silazne nisu ponovljive - broj serija je duzina seme`() {
        val it = item(0, scheme = listOf(1, 2, 3))
        assertEquals(3, itemSetCount(block(BlockKind.LESTVICA, 3), it, 1))
        assertEquals(3, itemSetCount(block(BlockKind.SILAZNE, 5), it, 1))
    }

    @Test
    fun `EMOM - runde po stavci, ukupno runde x stavke`() {
        val items = (0..2).map { item(it, reps = 5) }
        val b = block(BlockKind.EMOM, 6, metaOf(rotate), items)
        assertEquals(18, blockSetCount(b))
        assertEquals(6, itemSetCount(b, items[0]))
    }

    @Test
    fun `HIIT - intervali se smenjuju po vezbama i krugovi`() {
        val items = (0..2).map { item(it, durationSec = 40) }
        val b = block(BlockKind.HIIT, 8, metaOf(rotate), items)
        assertEquals(listOf(3, 3, 2), items.map { itemSetCount(b, it, 3) })
        assertEquals(8, blockSetCount(b))
        val twice = b.copy(meta = metaOf(rotate, "circuits" to JsonPrimitive(2)))
        assertEquals(16, blockSetCount(twice))
        assertEquals(SetTarget(null, 40), setTarget(items[0], 0))
    }

    @Test
    fun `HIIT - stavka van intervala dobija 0, circuits mora biti ceo broj veci od 1`() {
        val items = (0..4).map { item(it, durationSec = 30) }
        val b = block(BlockKind.HIIT, 3, metaOf(rotate), items)
        assertEquals(listOf(1, 1, 1, 0, 0), items.map { itemSetCount(b, it, 5) })
        val one = b.copy(meta = metaOf(rotate, "circuits" to JsonPrimitive(1)))
        val text = b.copy(meta = metaOf(rotate, "circuits" to JsonPrimitive("2")))
        assertEquals(3, blockSetCount(one))
        assertEquals(3, blockSetCount(text))
    }

    @Test
    fun `HIIT bez rotacije broji kao ravne`() {
        val it = item(0, durationSec = 40)
        assertEquals(4, itemSetCount(block(BlockKind.HIIT, 4), it, 3))
        // rotate kao string ne vazi
        val str = block(BlockKind.HIIT, 4, metaOf("rotate" to JsonPrimitive("true")))
        assertEquals(4, itemSetCount(str, it, 3))
        // rotacija bez stavki (itemCount 0) pada na podrazumevano
        assertEquals(4, itemSetCount(block(BlockKind.HIIT, 4, metaOf(rotate)), it, 0))
    }

    @Test
    fun `tekst i test se ne cekiraju`() {
        assertEquals(0, itemSetCount(block(BlockKind.TEKST, null), item(0, reps = 1), 1))
        assertEquals(0, itemSetCount(block(BlockKind.TEST, 1), item(0, reps = 1), 1))
    }

    @Test
    fun `TH BH - serije x delovi, cilj je deo`() {
        val it0 = item(0, scheme = listOf(4, 3, 2))
        val b = block(BlockKind.TH_BH, 3, items = listOf(it0))
        assertEquals(9, itemSetCount(b, it0, 1))
        assertEquals(9, blockSetCount(b))
        assertEquals(listOf(4, 3, 2, 4, 2), listOf(0, 1, 2, 3, 8).map { setTarget(it0, it).reps })
        assertEquals(
            listOf(listOf(0, 1, 2), listOf(3, 4, 5), listOf(6, 7, 8)),
            setGroups(BlockKind.TH_BH, 9, listOf(4, 3, 2)),
        )
        assertEquals("Serija 2, deo 2", setSquareLabel(BlockKind.TH_BH, 4, 3))
        assertEquals("Serija 2, stepenik 2", setSquareLabel(BlockKind.JR, 7, 6))
        assertEquals("Serija 3", setSquareLabel(BlockKind.RAVNE, 2, null))
    }

    @Test
    fun `grupe samo kad se sema ponavlja`() {
        val all8 = listOf((0..7).toList())
        assertEquals(all8, setGroups(BlockKind.PIRAMIDA_SILAZNA, 8, listOf(8, 7, 6, 5, 4, 3, 2, 1)))
        assertEquals(listOf(listOf(0, 1, 2)), setGroups(BlockKind.LADDER, 3, listOf(1, 2, 3)))
        assertEquals(2, setGroups(BlockKind.LADDER, 20, listOf(1, 2, 3, 4, 5, 5, 4, 3, 2, 1)).size)
        // sema od jednog dela i bez seme: jedna grupa
        assertEquals(listOf(listOf(0, 1, 2, 3)), setGroups(BlockKind.JR, 4, listOf(5)))
        assertEquals(listOf(listOf(0, 1)), setGroups(BlockKind.JR, 2, null))
    }

    @Test
    fun `penalty stavka - sets mesta za upis, ali ne ulazi u status dana`() {
        val main = item(0, scheme = listOf(27, 23, 19, 15))
        val extra = item(1, reps = 24)
        val penalty = JsonObject(mapOf("position" to JsonPrimitive(1), "trigger" to JsonPrimitive("secenje")))
        val b = block(BlockKind.PENALTY, 4, metaOf("penalty" to penalty), listOf(main, extra))
        assertFalse(isOptionalItem(b, main))
        assertTrue(isOptionalItem(b, extra))
        assertEquals(4, itemSetCount(b, extra, 2))
        assertEquals(0, statusSetCount(b, extra, 2))
        assertEquals(4, statusSetCount(b, main, 2))
        assertEquals(4, blockSetCount(b))
        assertEquals(4, daySetCount(SessionDay(listOf(b))))
        // Bez `meta.penalty` (ili neispravnog) nijedna stavka nije opciona.
        assertFalse(isOptionalItem(block(BlockKind.PENALTY, 4, items = listOf(main, extra)), extra))
        val bad = metaOf("penalty" to JsonObject(mapOf("position" to JsonPrimitive("1"))))
        assertFalse(isOptionalItem(block(BlockKind.PENALTY, 4, bad), extra))
        assertFalse(isOptionalItem(block(BlockKind.PENALTY, 4, metaOf("penalty" to JsonPrimitive(1))), extra))
    }

    @Test
    fun `EMOM po krugovima - duzina seme je broj krugova, cilj kruga r je sema r`() {
        val b = block(BlockKind.EMOM, 5, metaOf("circuit" to JsonPrimitive(true)))
        val z = item(0, scheme = listOf(9, 8, 8, 7, 6))
        assertEquals(5, itemSetCount(b, z, 8))
        assertEquals(SetTarget(7, null), setTarget(z, 3))
    }

    @Test
    fun `cilj - sema, trajanje, ponavljanja, van opsega`() {
        assertEquals(SetTarget(10, null), setTarget(item(0, reps = 10), 3))
        assertEquals(SetTarget(null, 45), setTarget(item(0, durationSec = 45), 0))
        assertEquals(SetTarget(null, null), setTarget(item(0), 0))
        // prazna sema se tretira kao bez seme
        assertEquals(SetTarget(7, null), setTarget(item(0, reps = 7, scheme = emptyList()), 1))
        // negativan indeks nema cilj iz seme
        assertEquals(SetTarget(null, null), setTarget(item(0, scheme = listOf(1, 2)), -1))
    }

    @Test
    fun `dan sa vise blokova sabira serije`() {
        val ravne = block(BlockKind.RAVNE, 3, items = listOf(item(0, reps = 8)))
        val tekst = block(BlockKind.TEKST, null)
        val test = block(BlockKind.TEST, 1, items = listOf(item(0, reps = 1)))
        assertEquals(3, daySetCount(SessionDay(listOf(ravne, tekst, test))))
        assertEquals(0, daySetCount(SessionDay(emptyList())))
    }
}
