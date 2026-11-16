package dev.trening.designsystem.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi [TgConfirmDialog]. */
const val TG_CONFIRM_BUTTON_TAG = "tg_confirm_button"
const val TG_DISMISS_BUTTON_TAG = "tg_dismiss_button"
const val TG_CONFIRM_INPUT_TAG = "tg_confirm_input"

/**
 * Da li uneti tekst potvrđuje radnju: tačno tražena reč (razlikuje mala/velika slova); razmaci
 * na početku i kraju se ignorišu, jer ih tastatura sa predlozima voli da doda.
 */
fun matchesTypedConfirmation(
    input: String,
    required: String,
): Boolean = required.isNotEmpty() && input.trim() == required

/**
 * Potvrda nepovratne ili veće radnje (jedna potvrda, bez duplih dijaloga). Sa [typedConfirmation]
 * (npr. "OBRIŠI") dugme za potvrdu ostaje isključeno dok se ta reč ne ukuca tačno.
 * [destructive] boji glavno dugme `error` bojom, a značenje uvek nosi i tekst dugmeta.
 */
@Composable
fun TgConfirmDialog(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissLabel: String = stringResource(R.string.tg_dialog_cancel),
    destructive: Boolean = false,
    typedConfirmation: String? = null,
) {
    var typed by rememberSaveable(typedConfirmation) { mutableStateOf("") }
    val confirmEnabled = typedConfirmation == null || matchesTypedConfirmation(typed, typedConfirmation)
    TgDialog(
        onDismissRequest = onDismiss,
        title = title,
        modifier = modifier,
        dismissButton = {
            DialogButton(
                text = dismissLabel,
                onClick = onDismiss,
                outlined = true,
                modifier = Modifier.semantics { testTag = TG_DISMISS_BUTTON_TAG },
            )
        },
        confirmButton = {
            DialogButton(
                text = confirmLabel,
                onClick = onConfirm,
                enabled = confirmEnabled,
                destructive = destructive,
                modifier = Modifier.semantics { testTag = TG_CONFIRM_BUTTON_TAG },
            )
        },
    ) {
        Text(message, style = MaterialTheme.typography.bodyLarge)
        if (typedConfirmation != null) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                modifier = Modifier.semantics { testTag = TG_CONFIRM_INPUT_TAG },
                label = { Text(stringResource(R.string.tg_confirm_type_prompt, typedConfirmation)) },
                singleLine = true,
                shape = MaterialTheme.shapes.small,
                textStyle = TgTheme.type.number,
                keyboardOptions =
                    KeyboardOptions(
                        capitalization =
                            if (typedConfirmation.none { it.isLowerCase() }) {
                                KeyboardCapitalization.Characters
                            } else {
                                KeyboardCapitalization.None
                            },
                        autoCorrectEnabled = false,
                        imeAction = ImeAction.Done,
                    ),
                keyboardActions = KeyboardActions(onDone = { if (confirmEnabled) onConfirm() }),
                colors =
                    OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = TgTheme.colors.ring,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        cursorColor = TgTheme.colors.primaryEmphasis,
                    ),
            )
        }
    }
}

@Composable
private fun DialogButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    outlined: Boolean = false,
    destructive: Boolean = false,
) {
    val size = modifier.heightIn(min = TgTheme.spacing.touchTarget).widthIn(min = TgTheme.spacing.touchTarget)
    val label: @Composable RowScope.() -> Unit = { Text(text, style = MaterialTheme.typography.labelLarge) }
    if (outlined) {
        OutlinedButton(
            onClick = onClick,
            modifier = size,
            enabled = enabled,
            shape = MaterialTheme.shapes.medium,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            content = label,
        )
    } else {
        val container = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        val onContainer = if (destructive) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary
        Button(
            onClick = onClick,
            modifier = size,
            enabled = enabled,
            shape = MaterialTheme.shapes.medium,
            colors =
                ButtonDefaults.buttonColors(
                    containerColor = container,
                    contentColor = onContainer,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                    disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
            content = label,
        )
    }
}
