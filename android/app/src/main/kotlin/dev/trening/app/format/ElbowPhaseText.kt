package dev.trening.app.format

import dev.trening.engine.elbow.StandaloneDose
import dev.trening.engine.elbow.TopBan
import dev.trening.engine.elbow.byWeek
import dev.trening.engine.elbow.dipsParams
import dev.trening.engine.elbow.elbowParams
import dev.trening.engine.elbow.pullCapFor
import dev.trening.engine.formula.jsRound
import dev.trening.engine.model.DipsPhase
import dev.trening.engine.model.ElbowPhase
import java.util.Locale

// Opis L i P faza za ekran lakta (Sistem 13.2 / 13.6, PRD F7.3-F7.6) iz tabela engine-a. Port `elbow-phases.ts`.
// Samo ispisuje tabele; za plan se nista ne racuna.

data class PhaseInfo(
    val phase: String,
    val title: String,
    val lines: List<String>,
)

object ElbowPhaseText {
    private fun pct(p: Double): String = "${jsRound(p * 100).toLong()}%"

    private fun factor(f: Double): String = "× ${numLabel(f).replace('.', ',')}"

    /** Sta znaci L faza: V, plafon (za nedelju u fazi), F, pauze i zabrane. */
    fun elbow(
        phase: ElbowPhase,
        weekInPhase: Int = 0,
    ): PhaseInfo {
        val p = elbowParams(phase)
        val lines = mutableListOf<String>()
        lines +=
            "Volumen (V): vuča ${pct(p.volume.vuca)}, sklek ${pct(p.volume.potisak)}, noge ${pct(p.volume.noge)} plana."
        val caps = if (p.pullCap.size > 1) " (${p.pullCap.joinToString(" → ") { pct(it) }} po nedelji)" else ""
        lines += "Plafon (I): vuča ${pct(pullCapFor(phase, weekInPhase))}$caps, sklek ${pct(p.pushCap)}."
        lines += "Vuča najviše ${p.maxPullDays} dana nedeljno, nikad dva dana zaredom."
        if (p.restFactor != 1.0) lines += "Pauze ${factor(p.restFactor)}."
        val f = p.forbidden
        val banned = mutableListOf<String>()
        if (f.az) banned += if (phase == ElbowPhase.L4) "AZ dok L4 ne prođe" else "apsolutni zgib"
        if (f.max) banned += "MAX i lestvice do otkaza"
        if (f.top == TopBan.SVE) banned += "top serije"
        if (f.top == TopBan.OD_90) banned += "top serije ≥ 90%"
        if (f.myo) banned += "myo"
        if (f.chinUp) banned += "chin-up"
        if (f.skullcrusher) banned += "skullcrusher"
        if (banned.isNotEmpty()) lines += "Bez: ${banned.joinToString(", ")}."
        if (f.emomUnder60) lines += "EMOM interval najmanje 60s."
        if (p.substitutions) {
            lines += "Zamene: chin-up i široki hvat → neutralni, skullcrusher → incline sklek, zgib < 8 → sa gumom."
        }
        p.reserve?.let { lines += "Bez otkaza: $it." }
        return PhaseInfo(phase.code, p.title, lines)
    }

    /** Sta znaci P faza: zamena samostalnih serija, zamena u kombinacijama, plafon. */
    fun dips(
        phase: DipsPhase,
        weekInPhase: Int = 0,
    ): PhaseInfo {
        val p = dipsParams(phase)
        val lines = mutableListOf<String>()
        val doseText =
            when (val dose = p.standalone.dose) {
                is StandaloneDose.Sec -> "${dose.values.joinToString("–")}s"
                is StandaloneDose.Reps -> "${dose.values.joinToString("–")} pon."
                StandaloneDose.Formula -> "po formuli iz plana"
            }
        val isP4 = phase == DipsPhase.P4
        if (isP4) {
            lines += "Propadanje se vraća u plan."
        } else {
            val name = Labels.exercise(p.standalone.exercise).lowercase(Locale.ROOT)
            lines += "Samostalne serije propadanja → $name ($doseText)."
        }
        p.standalone.note?.let { lines += "Uz to: ${it.removePrefix("uz to: ")}." }
        if (!isP4) {
            val name = Labels.exercise(p.combined.exercise).lowercase(Locale.ROOT)
            val share = if (p.combined.pctFactor != 1.0) " (${pct(p.combined.pctFactor)} od skleka)" else ""
            lines += "U supersetu, EMOM-u i šemama → $name$share."
        }
        p.cap?.let { cap ->
            val weekly = if (cap.size > 1) " (${cap.joinToString(" → ") { pct(it) }} po nedelji)" else ""
            lines += "Plafon propadanja ${pct(byWeek(cap, weekInPhase))}$weekly."
        }
        if (p.restFactor != 1.0) lines += "Pauze ${factor(p.restFactor)}."
        lines +=
            if (isP4) {
                "Bench dips i propadanje na šipci tek kad je P4 stabilan 2 nedelje."
            } else {
                "Skullcrusher se vraća u P4."
            }
        return PhaseInfo(phase.code, p.title, lines)
    }
}
