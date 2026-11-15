package dev.trening.engine.model

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.Test

class BlockMetaTest {
    @Test
    @Tag("parity")
    fun `tipizovani kljucevi meta iz fixture-a se citaju i vracaju u isti JSON`() {
        val seen = mutableMapOf<String, Int>()
        val files =
            listOf("zimski", "beast", "letnji").flatMap { t ->
                listOf("normal", "elbow-L2P1").map { m -> "parity/cycle-$t-$m-default-golden.json" }
            }
        for (f in files) {
            val out = ModelFixtureSupport.load(f).jsonObject.getValue("output")
            if (out is JsonNull) continue
            val plan = EngineJson.decodeFromJsonElement<GeneratedPlan>(out)
            for (block in plan.days.flatMap { it.blocks }) {
                val meta = block.meta
                track(seen, meta, MetaKeys.DESCENDING, meta.descending)
                track(seen, meta, MetaKeys.PEAK, meta.peak)
                track(seen, meta, MetaKeys.HOLDS, meta.holds)
                track(seen, meta, MetaKeys.PENALTY, meta.penalty)
                track(seen, meta, MetaKeys.SET_FORMULAS, meta.setFormulas)
            }
        }
        // `penalty` meta se ne pojavljuje u fixture-ima (pokriva ga test dekodiranja ispod).
        assertEquals(setOf("descending", "peak", "holds", "setFormulas"), seen.keys)
    }

    /** Belezi da je kljuc vidjen i proverava da tipizovana vrednost daje isti JSON kao fixture. */
    private inline fun <reified T> track(
        seen: MutableMap<String, Int>,
        meta: BlockMeta,
        key: String,
        value: T?,
    ) {
        if (value == null) return
        seen.merge(key, 1, Int::plus)
        assertNull(ModelFixtureSupport.firstDifference(meta.getValue(key), EngineJson.encodeToJsonElement(value)), key)
    }

    @Test
    fun `pomocnici za citanje i gradnju meta objekta`() {
        val meta = metaOf(MetaKeys.REST_MAX_SEC to JsonPrimitive(150), MetaKeys.TEMPO to JsonPrimitive("30X0"))
        assertEquals(150, meta.intOrNull(MetaKeys.REST_MAX_SEC))
        assertNull(meta.intOrNull("nema"))
        assertEquals("30X0", meta.stringOrNull(MetaKeys.TEMPO))
        assertNull(meta.stringOrNull("nema"))
        assertFalse(meta.isPlaceholder)
        val with = meta.with(MetaKeys.PLACEHOLDER, JsonPrimitive(true))
        assertTrue(with.isPlaceholder)
        assertEquals(setOf("restMaxSec", "tempo", "placeholder"), with.keys)
        assertEquals(setOf("restMaxSec", "tempo"), meta.keys)
        assertNull(meta.descending)
        assertNull(meta.holds)
        assertNull(meta.penalty)
        assertNull(meta.peak)
        assertNull(meta.setFormulas)
    }

    @Test
    fun `peak, holds i penalty se dekodiraju po TS obliku`() {
        val meta =
            EngineJson
                .parseToJsonElement(
                    """{"peak":{"source":"volumeX","target":157.5,"value":13,"shape":"puna","repeatPeak":true},
                       "holds":{"code":"TH","position":"gore","sec":5},
                       "penalty":{"position":2,"trigger":"secenje"},
                       "descending":{"pBottom":0.3,"pTop":0.5,"stepPct":0.05,"stepReps":2,"capReps":9},
                       "setFormulas":{"0":[{"base":"S","baseValue":83,"pct":0.16,"plannedPct":0.16}]}}""",
                ).jsonObject
        assertEquals(
            PeakMeta(13, PeakSource.VOLUME_X, target = 157.5, repeatPeak = true, shape = PyramidKind.PUNA),
            meta.peak,
        )
        assertEquals(HoldsMeta(HoldCode.TH, 5, HoldPosition.GORE), meta.holds)
        assertEquals(PenaltyMeta(2, "secenje"), meta.penalty)
        assertEquals(DescendingMeta(0.5, 0.3, 0.05, 2, capReps = 9), meta.descending)
        assertEquals(listOf(SetFormula(TestCode.S, 83, 0.16, 0.16)), meta.setFormulas?.get("0"))
        assertEquals(
            listOf("pct", "volumeX", "sumPct", "fixed", "toFailure"),
            PeakSource.entries.map { EngineJson.encodeToString(PeakSource.serializer(), it).trim('"') },
        )
    }
}
