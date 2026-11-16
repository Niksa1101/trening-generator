package dev.trening.engine.validation

import dev.trening.engine.model.Coded
import dev.trening.engine.model.ItemRef
import dev.trening.engine.model.Modification
import dev.trening.engine.model.PlanDraft
import dev.trening.engine.model.ReasonCode
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Ugovor `validatePlan` (PRD F21.1, TECH 4.6). Stub (T009); T039 ga implementira i sme da doda polja.

/** Ishod stavke bez validnog bezbednog resenja (F21.1: `skip / rest / assessment_required`). */
@Serializable
enum class ValidatorVerdict(
    override val code: String,
) : Coded {
    @SerialName("skip")
    SKIP("skip"),

    @SerialName("rest")
    REST("rest"),

    @SerialName("assessment_required")
    ASSESSMENT_REQUIRED("assessment_required"),
}

@Serializable
data class ItemVerdict(
    val target: ItemRef,
    val verdict: ValidatorVerdict,
    val reason: ReasonCode,
)

/** Ispravljen plan (nikad sa prekrsenim ogranicenjem) i izmene validatora/zaokruzivanja, redom. */
@Serializable
data class ValidationOutcome(
    val draft: PlanDraft,
    val verdicts: List<ItemVerdict> = emptyList(),
    val modifications: List<Modification> = emptyList(),
)
