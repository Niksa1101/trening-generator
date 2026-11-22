package dev.trening.designsystem.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.VisualTransformation
import dev.trening.designsystem.theme.TgTheme

private const val DISABLED_ALPHA = 0.38f

/**
 * Tekstualno polje (shadcn Input): ivica `outline`, fokus `ring`. [label] je obavezan. Greška se
 * prikazuje kao tekst ([errorText], uz boju) i izlaže se TalkBack-u; [supportingText] je pomoćni opis.
 */
@Composable
fun TgTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    readOnly: Boolean = false,
    placeholder: String? = null,
    supportingText: String? = null,
    errorText: String? = null,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    trailingContent: (@Composable () -> Unit)? = null,
    /** `PasswordVisualTransformation()` za lozinke (T061, T069); podrazumevano tekst je vidljiv. */
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val scheme = MaterialTheme.colorScheme
    val disabled = scheme.onSurface.copy(alpha = DISABLED_ALPHA)
    val below = errorText ?: supportingText
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier
                .fillMaxWidth()
                .semantics { if (errorText != null) error(errorText) },
        enabled = enabled,
        readOnly = readOnly,
        textStyle = MaterialTheme.typography.bodyLarge,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        trailingIcon = trailingContent,
        supportingText = below?.let { { Text(it) } },
        isError = errorText != null,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        singleLine = singleLine,
        shape = MaterialTheme.shapes.medium,
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedTextColor = scheme.onSurface,
                unfocusedTextColor = scheme.onSurface,
                disabledTextColor = disabled,
                errorTextColor = scheme.onSurface,
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                errorContainerColor = Color.Transparent,
                cursorColor = TgTheme.colors.primaryEmphasis,
                errorCursorColor = scheme.error,
                focusedBorderColor = TgTheme.colors.ring,
                unfocusedBorderColor = scheme.outline,
                disabledBorderColor = scheme.outlineVariant,
                errorBorderColor = scheme.error,
                focusedLabelColor = scheme.onSurface,
                unfocusedLabelColor = scheme.onSurfaceVariant,
                disabledLabelColor = disabled,
                errorLabelColor = scheme.error,
                focusedPlaceholderColor = scheme.onSurfaceVariant,
                unfocusedPlaceholderColor = scheme.onSurfaceVariant,
                focusedSupportingTextColor = scheme.onSurfaceVariant,
                unfocusedSupportingTextColor = scheme.onSurfaceVariant,
                errorSupportingTextColor = scheme.error,
                focusedTrailingIconColor = scheme.onSurfaceVariant,
                unfocusedTrailingIconColor = scheme.onSurfaceVariant,
            ),
    )
}
