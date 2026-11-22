package dev.trening.app.feature.test

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import dev.trening.app.R
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgTextField

const val TEST_SHEET_VALUE_TAG = "test_sheet_value"
const val TEST_SHEET_BAND_TAG = "test_sheet_band"
const val TEST_SHEET_SAVE_TAG = "test_sheet_save"

private const val MAX_REPS = 500
private const val MAX_LEVEL = 100
private const val MAX_RIR = 5
private const val MAX_DIGITS = 3

/**
 * List za unos rezultata jednog testa (PRD F2.2, F2.3, F2.4, F19.2): `observed`, u submaksimalnom testu i
 * prijavljeni RIR (obavezan), oznaka gume kao tekst. Ispod minimuma bez gume list podseca na ponovni test sa gumom.
 * [fresh] = ponovni test sa gumom: polje rezultata je prazno (stara vrednost nije vazeci rezultat).
 */
@Composable
internal fun ResultSheet(
    card: TestCard,
    fresh: Boolean,
    onDismiss: () -> Unit,
    onSave: (ResultEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val existing = card.result?.takeIf { !fresh }
    val initial = (existing?.reps ?: existing?.level)?.toString().orEmpty()
    var text by rememberSaveable(card.code, fresh) { mutableStateOf(initial) }
    var rir by rememberSaveable(card.code, fresh) { mutableStateOf(existing?.rir) }
    var band by rememberSaveable(card.code, fresh) { mutableStateOf(card.result?.bandLabel.orEmpty()) }

    val limit = if (card.isBeep) MAX_LEVEL else MAX_REPS
    val value = text.toIntOrNull()?.takeIf { it in 0..limit }
    val valueError =
        if (text.isNotEmpty() &&
            value == null
        ) {
            stringResource(R.string.test_dan_field_error, limit)
        } else {
            null
        }
    val rirMissing = card.needsRir && rir == null
    val minimum = card.minimum
    val belowMinimum = minimum != null && value != null && value < minimum && band.isBlank()
    val canSave = value != null && !rirMissing

    TgSheet(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.test_dan_sheet_title, card.title),
        modifier = modifier,
    ) {
        TgTextField(
            value = text,
            onValueChange = { text = it.filter(Char::isDigit).take(MAX_DIGITS) },
            label =
                stringResource(if (card.isBeep) R.string.test_dan_field_level else R.string.test_dan_field_reps),
            errorText = valueError,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.testTag(TEST_SHEET_VALUE_TAG),
        )
        if (card.needsRir) {
            Text(
                text = stringResource(R.string.test_dan_rir_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.semantics { heading() },
            )
            TgScaleSelector(
                range = 0..MAX_RIR,
                selected = rir,
                onSelect = { rir = it },
                lowLabel = stringResource(R.string.test_dan_rir_low),
                highLabel = stringResource(R.string.test_dan_rir_high),
            )
            card.targetRir?.let {
                Text(
                    text = stringResource(R.string.test_dan_rir_hint, it),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (minimum != null) {
            TgTextField(
                value = band,
                onValueChange = { band = it.take(BAND_FIELD_MAX) },
                label = stringResource(R.string.test_dan_field_band),
                modifier = Modifier.testTag(TEST_SHEET_BAND_TAG),
            )
            if (belowMinimum) {
                Text(
                    text = stringResource(R.string.test_dan_band_hint, minimum),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        TgButton(
            text = stringResource(R.string.test_dan_save),
            onClick = {
                value?.let {
                    onSave(
                        ResultEntry(
                            reps = it.takeIf { !card.isBeep },
                            level = it.takeIf { card.isBeep },
                            rir = rir.takeIf { card.needsRir },
                            bandLabel = band.takeIf { minimum != null },
                        ),
                    )
                }
            },
            enabled = canSave,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth().testTag(TEST_SHEET_SAVE_TAG),
        )
    }
}

private const val BAND_FIELD_MAX = 40
