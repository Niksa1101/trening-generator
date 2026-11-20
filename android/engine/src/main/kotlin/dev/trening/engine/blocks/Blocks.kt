package dev.trening.engine.blocks

import dev.trening.engine.blocks.kinds.expandAbs
import dev.trening.engine.blocks.kinds.expandActiveRest
import dev.trening.engine.blocks.kinds.expandEmom
import dev.trening.engine.blocks.kinds.expandHiit
import dev.trening.engine.blocks.kinds.expandJr
import dev.trening.engine.blocks.kinds.expandKompleks
import dev.trening.engine.blocks.kinds.expandKruzni
import dev.trening.engine.blocks.kinds.expandLadder
import dev.trening.engine.blocks.kinds.expandLestvica
import dev.trening.engine.blocks.kinds.expandMyo
import dev.trening.engine.blocks.kinds.expandPenalty
import dev.trening.engine.blocks.kinds.expandPiramidaPuna
import dev.trening.engine.blocks.kinds.expandPiramidaSilazna
import dev.trening.engine.blocks.kinds.expandRavne
import dev.trening.engine.blocks.kinds.expandSilazne
import dev.trening.engine.blocks.kinds.expandSuperset
import dev.trening.engine.blocks.kinds.expandTalas
import dev.trening.engine.blocks.kinds.expandTekst
import dev.trening.engine.blocks.kinds.expandTempo
import dev.trening.engine.blocks.kinds.expandTest
import dev.trening.engine.blocks.kinds.expandThBh
import dev.trening.engine.blocks.kinds.expandTopBackoff
import dev.trening.engine.model.BlockSpec
import dev.trening.engine.model.ExpandContext
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.MaxTable
import dev.trening.engine.model.blockKind

// BlockSpec -> GeneratedBlock (Sistem 4A-4I, 5). Port `blocks.ts`: ovaj fajl je dispatcher i javni ulaz,
// zajednicka osnova je u `ExpandSupport.kt` i `SchemeSupport.kt`, a svaka vrsta bloka ima svoj fajl u `kinds/`.
// Zaokruzivanje je legacy `ceil` (PRD D4); v2 floor i plafoni pripadaju validatoru (T039).

/** Pretvara `BlockSpec` u konkretne serije (Sistem 4A-4I). Slozene vrste (T037) jos bacaju `NotImplementedError`. */
fun expandBlock(
    spec: BlockSpec,
    maxes: MaxTable,
    ctx: ExpandContext = ExpandContext(),
): GeneratedBlock {
    val env =
        ExpandEnv(
            maxes = maxes,
            mods = ctx.modifiers.resolve(),
            kind = spec.blockKind,
            template = ctx.template,
            position = ctx.position ?: 0,
            specLabel = spec.label,
            specMeta = spec.meta,
        )
    return when (spec) {
        is BlockSpec.Ravne -> expandRavne(env, spec)
        is BlockSpec.Tempo -> expandTempo(env, spec)
        is BlockSpec.Superset -> expandSuperset(env, spec)
        is BlockSpec.Kompleks -> expandKompleks(env, spec)
        is BlockSpec.TopBackoff -> expandTopBackoff(env, spec)
        is BlockSpec.Silazne -> expandSilazne(env, spec)
        is BlockSpec.ThBh -> expandThBh(env, spec)
        is BlockSpec.Penalty -> expandPenalty(env, spec)
        is BlockSpec.PiramidaSilazna -> expandPiramidaSilazna(env, spec)
        is BlockSpec.PiramidaPuna -> expandPiramidaPuna(env, spec)
        is BlockSpec.Lestvica -> expandLestvica(env, spec)
        is BlockSpec.Jr -> expandJr(env, spec)
        is BlockSpec.Ladder -> expandLadder(env, spec)
        is BlockSpec.Emom -> expandEmom(env, spec)
        is BlockSpec.Talas -> expandTalas(env, spec)
        is BlockSpec.Myo -> expandMyo(env, spec)
        is BlockSpec.Kruzni -> expandKruzni(env, spec)
        is BlockSpec.Abs -> expandAbs(env, spec)
        is BlockSpec.Hiit -> expandHiit(env, spec)
        is BlockSpec.ActiveRest -> expandActiveRest(env, spec)
        is BlockSpec.Tekst -> expandTekst(env, spec)
        is BlockSpec.Test -> expandTest(env, spec)
    }
}

/** Vise blokova jednog dana, sa pozicijama 0...n-1 (`ctx.position` se ignorise). */
fun expandBlocks(
    specs: List<BlockSpec>,
    maxes: MaxTable,
    ctx: ExpandContext = ExpandContext(),
): List<GeneratedBlock> = specs.mapIndexed { i, s -> expandBlock(s, maxes, ctx.copy(position = i)) }
