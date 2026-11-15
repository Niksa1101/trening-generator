package dev.trening.engine.model

/**
 * Greska u ulazu engine-a (sablon, maxevi, datum, raspored) sa masinski citljivim kodom.
 * Kotlin ekvivalent TS `EngineError`; parity fixture-i porede `code`, ne tekst poruke.
 * Neispravni argumenti formula (TS `RangeError`) bacaju `IllegalArgumentException`.
 */
class EngineException(
    val code: String,
    message: String,
) : RuntimeException(message)
