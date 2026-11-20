package dev.trening.engine.blocks.kinds

import dev.trening.engine.blocks.ExpandEnv
import dev.trening.engine.model.BlockKind
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.GeneratedBlock

/** Ladder serija: kao JR, ali "4s gore" (bez spustanja). Tok je u `expandJrLadder` (Jr.kt). */
internal fun expandLadder(
    env: ExpandEnv,
    spec: BlockSpec.Ladder,
): GeneratedBlock = env.expandJrLadder(BlockKind.LADDER, spec.sets, spec.peak, spec.item, spec.rest, spec.shape)
