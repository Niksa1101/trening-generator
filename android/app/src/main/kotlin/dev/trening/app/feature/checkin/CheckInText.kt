package dev.trening.app.feature.checkin

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.format.Labels
import dev.trening.data.repo.PainSpec
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.ReadinessStatus
import dev.trening.engine.model.SafetySymptom

// Tekstovi provere spremnosti: status, simptomi i pitanja o bolu. Značenje uvek nosi reč, nikad samo boja (PRD F22.2).

@StringRes
internal fun symptomText(symptom: SafetySymptom): Int =
    when (symptom) {
        SafetySymptom.SHARP_PAIN -> R.string.checkin_symptom_sharp_pain
        SafetySymptom.TINGLING -> R.string.checkin_symptom_tingling
        SafetySymptom.NUMBNESS -> R.string.checkin_symptom_numbness
        SafetySymptom.NEW_SWELLING -> R.string.checkin_symptom_new_swelling
        SafetySymptom.SUDDEN_WEAKNESS -> R.string.checkin_symptom_sudden_weakness
        SafetySymptom.PROGRESSIVE_PAIN -> R.string.checkin_symptom_progressive_pain
        SafetySymptom.NIGHT_PAIN -> R.string.checkin_symptom_night_pain
        SafetySymptom.CHEST_PAIN -> R.string.checkin_symptom_chest_pain
        SafetySymptom.FAINTING -> R.string.checkin_symptom_fainting
        SafetySymptom.SEVERE_DYSPNEA -> R.string.checkin_symptom_severe_dyspnea
        SafetySymptom.PALPITATIONS -> R.string.checkin_symptom_palpitations
        SafetySymptom.ACUTE_ILLNESS -> R.string.checkin_symptom_acute_illness
    }

@StringRes
internal fun missingText(missing: Missing): Int =
    when (missing) {
        Missing.SLEEP -> R.string.checkin_missing_sleep
        Missing.SLEEP_QUALITY -> R.string.checkin_missing_sleep_quality
        Missing.ENERGY -> R.string.checkin_missing_energy
        Missing.FATIGUE -> R.string.checkin_missing_fatigue
        Missing.STRESS -> R.string.checkin_missing_stress
        Missing.PAIN -> R.string.checkin_missing_pain
        Missing.SYMPTOMS -> R.string.checkin_missing_symptoms
    }

/** Jedna reč uz status; "žuto" bez izmene doze znači samo oprez (jedan signal ne menja plan, F16.2). */
@Composable
internal fun statusText(
    status: ReadinessStatus,
    hasChanges: Boolean,
): String =
    stringResource(
        when (status) {
            ReadinessStatus.GREEN -> R.string.checkin_status_green
            ReadinessStatus.YELLOW ->
                if (hasChanges) R.string.checkin_status_yellow_changed else R.string.checkin_status_yellow
            ReadinessStatus.RED -> R.string.checkin_status_red
            ReadinessStatus.MISSING -> R.string.checkin_status_missing
        },
    )

/** Pitanje o bolu: lakat se pita po lokaciji, ostalo po regiji. */
@Composable
internal fun painLabel(spec: PainSpec): String = painLabel(spec.region, spec.location)

@Composable
internal fun painLabel(
    region: BodyRegion,
    location: PainLocation,
): String =
    when {
        region == BodyRegion.ELBOW && location == PainLocation.UNUTRA ->
            stringResource(R.string.checkin_pain_region, stringResource(R.string.checkin_pain_elbow_inner))
        region == BodyRegion.ELBOW ->
            stringResource(R.string.checkin_pain_region, stringResource(R.string.checkin_pain_elbow_outer))
        else -> stringResource(R.string.checkin_pain_region, Labels.region(region))
    }
