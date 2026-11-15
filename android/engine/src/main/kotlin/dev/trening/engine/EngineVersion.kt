package dev.trening.engine

/** Verzija engine-a; upisuje se u pecat svakog izlaza (nezavisna od verzije app-a, TECH 11.3). */
const val ENGINE_VERSION: String = "2.0.0"

/** Verzija legacy pravila (Sistem v1.1) koje engine i dalje sadrzi kao korak 3 pipeline-a. */
const val LEGACY_RULES_VERSION: String = "1.1.0"

/** Pecat verzija koji engine dodaje svom izlazu. */
object EngineVersion {
    const val ENGINE: String = ENGINE_VERSION
    const val LEGACY_RULES: String = LEGACY_RULES_VERSION

    fun stamp(): String = "engine=$ENGINE legacy=$LEGACY_RULES"
}
