package dev.trening.engine.model

import kotlinx.serialization.json.Json

/**
 * Zajednicka JSON konfiguracija modela (TECH 4.3):
 * - diskriminator unije je `"kind"` (isti kao TS);
 * - `null` se ne upisuje (`explicitNulls = false`), a izostavljeno polje se cita kao `null`,
 *   pa hes legacy ulaza ostaje isti kao u TS-u;
 * - podrazumevane vrednosti se upisuju (izlazni snapshot je uvek potpun);
 * - nepoznata polja su greska (fixture ne sme da "promakne" polje koje model ne pokriva).
 */
val EngineJson: Json =
    Json {
        classDiscriminator = "kind"
        explicitNulls = false
        encodeDefaults = true
        ignoreUnknownKeys = false
        prettyPrint = false
    }
