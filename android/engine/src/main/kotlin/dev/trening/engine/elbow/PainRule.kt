package dev.trening.engine.elbow

import dev.trening.engine.model.PhaseHistoryEntry

/**
 * Predlozi promene L i P faze (Sistem 13.4, TS `proposePhase`): prozor od poslednje potvrdjene promene, >= 14 dana
 * i >= 3 treninga, odlucuju gori lakat i gora strana. `today` je ISO datum procene. STUB: implementira T022.
 */
fun proposePhase(
    painLogs: List<PainLogEntry>,
    history: List<PhaseHistoryEntry>,
    today: String,
    options: ProposeOptions,
): List<PhaseProposal> = TODO("T022")
