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

/**
 * Blaga varijanta za čitanje onoga što je aplikacija ranije sačuvala (snapshot-i u bazi, restore backupa, D121):
 * ista konfiguracija, ali nepoznata polja se preskaču, pa novija verzija modela (ili stariji backup sa
 * viškom polja) ne ruši otvaranje podataka. Pisanje je identično [EngineJson]. Engine izlaz i parity testovi
 * ostaju na strogom [EngineJson].
 */
val EngineStorageJson: Json =
    Json(EngineJson) {
        ignoreUnknownKeys = true
    }
