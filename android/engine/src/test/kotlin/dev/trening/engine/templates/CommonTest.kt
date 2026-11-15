package dev.trening.engine.templates

import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExerciseCode
import dev.trening.engine.model.ItemSpec
import dev.trening.engine.model.MetaKeys
import dev.trening.engine.model.RestSpec
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.metaOf
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Port `templates/common.ts`: pauze, stavke i ABS/HIIT placeholderi (D17-engine). */
class CommonTest {
    @Test
    fun `pauze i stavke`() {
        assertEquals(RestSpec.Fiksna(90), sec(90))
        assertEquals(RestSpec.Fiksna(120, 150), sec(120, 150))
        assertEquals(RestSpec.Do(60), upTo(60))
        assertEquals(RestSpec.Minimalna, MIN_REST)
        assertEquals(ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.6), at(ExerciseCode.ZGIB, 0.6))
        assertEquals(
            ItemSpec(exercise = ExerciseCode.ZGIB, pct = 0.9, base = TestCode.Zs),
            at(ExerciseCode.ZGIB, 0.9, TestCode.Zs),
        )
    }

    @Test
    fun `ABS placeholder nivoa 3 ima sourceLevel i nista drugo`() {
        val b = absPlaceholder(3)
        assertTrue(b is BlockSpec.Abs)
        assertEquals(0, (b as BlockSpec.Abs).rounds)
        assertEquals(emptyList<ItemSpec>(), b.items)
        assertEquals(
            metaOf(MetaKeys.PLACEHOLDER to JsonPrimitive(true), MetaKeys.SOURCE_LEVEL to JsonPrimitive(3)),
            b.meta,
        )
        assertTrue(isPlaceholder(b))
    }

    @Test
    fun `nivo 0 nema sourceLevel, dodatni podaci se prepisuju`() {
        val b = hiitPlaceholder(0, PlaceholderMeta(template = "beast", templateWeek = 4))
        assertTrue(b is BlockSpec.Hiit)
        assertEquals(
            metaOf(
                MetaKeys.PLACEHOLDER to JsonPrimitive(true),
                "template" to JsonPrimitive("beast"),
                "templateWeek" to JsonPrimitive(4),
            ),
            b.meta,
        )
        assertNull(b.meta?.get(MetaKeys.SOURCE_LEVEL))
    }

    @Test
    fun `svi dodatni podaci placeholdera`() {
        val extra =
            PlaceholderMeta(
                template = "deload",
                templateWeek = 1,
                intensity = PlaceholderIntensity.POLA,
                combo = true,
                circuits = 2,
                circuitRestSec = 120,
                circuitRestMaxSec = 180,
            )
        val meta = checkNotNull(hiitPlaceholder(2, extra).meta)
        assertEquals(
            setOf(
                "placeholder",
                "sourceLevel",
                "template",
                "templateWeek",
                "intensity",
                "combo",
                "circuits",
                "circuitRestSec",
                "circuitRestMaxSec",
            ),
            meta.keys,
        )
        assertEquals(JsonPrimitive("pola"), meta["intensity"])
        assertEquals(
            JsonPrimitive("lagano"),
            absPlaceholder(1, PlaceholderMeta(intensity = PlaceholderIntensity.LAGANO)).meta?.get("intensity"),
        )
    }

    @Test
    fun `isPlaceholder - samo prazan ABS ili HIIT sa meta placeholder`() {
        assertFalse(
            isPlaceholder(
                BlockSpec.Abs(1, 2, listOf(ItemSpec(exercise = ExerciseCode.CRUNCH)), meta = absPlaceholder(1).meta),
            ),
        )
        assertFalse(isPlaceholder(BlockSpec.Hiit(1, 0, emptyList())))
        assertFalse(
            isPlaceholder(
                BlockSpec.Abs(
                    1,
                    0,
                    emptyList(),
                    meta =
                        metaOf(MetaKeys.PLACEHOLDER to JsonPrimitive(false)),
                ),
            ),
        )
        assertFalse(isPlaceholder(BlockSpec.Tekst("x")))
    }
}
