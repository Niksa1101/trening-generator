package dev.trening.engine.blocks

import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.PartialModifiers
import kotlinx.serialization.json.JsonObject

/**
 * Lakat modifikatori za parity vektore (`kind: "elbow"` u `parity/blocks.json`: `elbow`, `dips`, `elbowWeek`,
 * `dipsWeek`, `factor`, `tolerated`, `maxes`). Tu treba da se poveze `elbowBlockModifiers` kad ga T058 porta;
 * do tada vraca `null`, pa se takvi vektori (i `compose` sa njima) u `BlocksParityTest` preskacu.
 */
@Suppress("UNUSED_PARAMETER")
internal fun elbowModifiers(
    desc: JsonObject,
    maxes: MaxTable,
): PartialModifiers? = null
