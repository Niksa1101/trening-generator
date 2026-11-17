package dev.trening.engine.blocks

import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.EffectiveMax
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import dev.trening.engine.model.TemplateId
import dev.trening.engine.model.TestCode
import dev.trening.engine.model.blockKind
import dev.trening.engine.schedule.SlotCaps
import dev.trening.engine.schedule.composeModifiers
import dev.trening.engine.schedule.slotModifiers
import dev.trening.engine.testing.Fixtures
import dev.trening.engine.testing.JsonParity
import dev.trening.engine.testing.Parity
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestFactory

/**
 * Vektori iz `parity/blocks.json` (TS 1.1.0): `expandBlock` po vrsti bloka, sa i bez modifikatora, i `expandBlocks`.
 * `ctx.modifiers` je opis koji se prevodi: `none` (nista), `slot` -> `slotModifiers`, `compose` -> `composeModifiers`,
 * `elbow` -> `elbowBlockModifiers` (T022; dok ga nema, takvi vektori se preskacu, vidi [elbowModifiers]).
 * Slozene vrste (T037) se ne porede nego se proverava da bacaju `NotImplementedError` (`BlocksDispatcherTest`).
 */
@Parity
class BlocksParityTest {
    private val root: JsonObject = Fixtures.jsonObject("parity/blocks.json")

    private val maxSets: Map<String, MaxTable> =
        root.getValue("maxSets").jsonObject.mapValues { (_, v) ->
            EngineJson.decodeFromJsonElement(MapSerializer(TestCode.serializer(), EffectiveMax.serializer()), v)
        }

    private fun JsonObject.name(): String = getValue("name").jsonPrimitive.content

    private fun maxesOf(name: String): MaxTable = checkNotNull(maxSets[name]) { "Nema maxSets.$name" }

    /** `ModDesc` iz fixture-a -> modifikatori; `null` kad opis zahteva jos neportovan deo (lakat, T022). */
    private fun modifiersOf(
        desc: JsonObject,
        maxes: MaxTable,
    ): PartialModifiers? =
        when (val kind = desc.getValue("kind").jsonPrimitive.content) {
            "none" -> PartialModifiers.NONE
            "slot" ->
                slotModifiers(
                    SlotCaps(
                        heavyCap = desc.getValue("heavyCap").jsonPrimitive.booleanOrNull == true,
                        preHeavy = desc.getValue("preHeavy").jsonPrimitive.booleanOrNull == true,
                    ),
                )
            "elbow" -> elbowModifiers(desc, maxes)
            "compose" -> {
                val parts = desc.getValue("parts").jsonArray.map { modifiersOf(it.jsonObject, maxes) }
                if (parts.any { it == null }) null else parts.filterNotNull().reduce(::composeModifiers)
            }
            else -> error("Nepoznat opis modifikatora: $kind")
        }

    private fun contextOf(
        ctx: JsonObject,
        mods: PartialModifiers,
    ): ExpandContext =
        ExpandContext(
            template = ctx["template"]?.jsonPrimitive?.content?.let(::templateOf),
            position = ctx["position"]?.jsonPrimitive?.content?.toInt(),
            modifiers = mods,
        )

    private fun templateOf(code: String): TemplateId =
        checkNotNull(TemplateId.entries.firstOrNull { it.code == code }) { "Nepoznat sablon: $code" }

    private fun specOf(e: JsonElement): BlockSpec = EngineJson.decodeFromJsonElement(BlockSpec.serializer(), e)

    private fun encode(b: GeneratedBlock): JsonElement = EngineJson.encodeToJsonElement(GeneratedBlock.serializer(), b)

    @TestFactory
    fun expandBlockVectors(): List<DynamicTest> {
        val cases = root.getValue("cases").jsonArray.map { it.jsonObject }
        assertTrue(cases.size > 1000, "Ocekivano > 1000 vektora, ima ${cases.size}")
        return cases
            .filter { specOf(it.getValue("spec")).blockKind !in PENDING_KINDS }
            .mapIndexed { i, case ->
                DynamicTest.dynamicTest("#$i ${case.name()}") {
                    val maxes = maxesOf(case.getValue("maxes").jsonPrimitive.content)
                    val mods =
                        modifiersOf(
                            case
                                .getValue("ctx")
                                .jsonObject
                                .getValue("modifiers")
                                .jsonObject,
                            maxes,
                        )
                    assumeTrue(mods != null, "lakat modifikatori (T022) jos nisu portovani")
                    val ctx = contextOf(case.getValue("ctx").jsonObject, checkNotNull(mods))
                    val actual = encode(expandBlock(specOf(case.getValue("spec")), maxes, ctx))
                    JsonParity.assertEqual(case.name(), case.getValue("output"), actual)
                }
            }
    }

    @Test
    fun `svaka jednostavna vrsta ima vektore i sa slot modifikatorima`() {
        val withSlot =
            root
                .getValue("cases")
                .jsonArray
                .map { it.jsonObject }
                .filter { modKind(it) == "slot" }
                .map { specOf(it.getValue("spec")).blockKind }
                .toSet()
        val simple = BlockKind.entries.filter { it !in PENDING_KINDS }
        assertEquals(emptyList<BlockKind>(), simple.filter { it !in withSlot })
    }

    private fun modKind(case: JsonObject): String =
        case
            .getValue("ctx")
            .jsonObject
            .getValue("modifiers")
            .jsonObject
            .getValue("kind")
            .jsonPrimitive.content

    @TestFactory
    fun expandBlocksVectors(): List<DynamicTest> =
        root.getValue("expandBlocks").jsonArray.map { it.jsonObject }.map { case ->
            DynamicTest.dynamicTest(case.name()) {
                val input = case.getValue("input").jsonObject
                val maxes = maxesOf(input.getValue("maxes").jsonPrimitive.content)
                val ctx = contextOf(input.getValue("ctx").jsonObject, PartialModifiers.NONE)
                val specs =
                    EngineJson.decodeFromJsonElement(
                        ListSerializer(BlockSpec.serializer()),
                        input.getValue("specs"),
                    )
                val blocks = expandBlocks(specs, maxes, ctx)
                val actual = EngineJson.encodeToJsonElement(ListSerializer(GeneratedBlock.serializer()), blocks)
                JsonParity.assertEqual(case.name(), case.getValue("output"), actual)
            }
        }

    companion object {
        /** Slozene vrste blokova koje popunjava T037; kad se port zavrsi, skup postaje prazan. */
        val PENDING_KINDS: Set<BlockKind> =
            setOf(
                BlockKind.SUPERSET,
                BlockKind.KOMPLEKS,
                BlockKind.EMOM,
                BlockKind.KRUZNI,
                BlockKind.ACTIVE_REST,
                BlockKind.TH_BH,
                BlockKind.PENALTY,
                BlockKind.ABS,
                BlockKind.HIIT,
            )
    }
}
