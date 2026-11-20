package dev.trening.engine.state

import dev.trening.engine.model.ReasonCode

/**
 * Ciste tabele prelaza i guard-ovi (TECH 5.3, DB 5.9). Cisto: bez I/O-a, sata i slucajnosti.
 * Izvrsavanje u Room transakciji sa idempotencijom i auditom je `TransitionRunner` (T051).
 *
 * Nepoznato stanje ili dogadjaj, i dogadjaj bez pravila u stanju, daju `TRANSITION_NOT_ALLOWED`
 * (zatvorena sesija i zakljucana baterija imaju svoj razlog). Guard kaze koji uslov fali.
 */
fun transition(
    machine: Machine,
    state: State,
    event: Event,
    guards: GuardContext,
): TransitionResult {
    val spec = TransitionTables.spec(machine)
    if (state.code !in spec.states) return TransitionResult.Rejected(ReasonCode.TRANSITION_NOT_ALLOWED)
    val rule =
        spec.rules.firstOrNull { it.event == event && state.code in it.from }
            ?: return TransitionResult.Rejected(spec.closed[state.code] ?: ReasonCode.TRANSITION_NOT_ALLOWED)
    rule.guard?.invoke(guards)?.let { return TransitionResult.Rejected(it) }
    return TransitionResult.Allowed(State(rule.to ?: state.code), rule.effects)
}
