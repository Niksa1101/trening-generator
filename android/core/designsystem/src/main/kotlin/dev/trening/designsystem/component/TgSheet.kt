package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.R
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgRadius
import dev.trening.designsystem.theme.TgTheme

/** Test tag dugmeta za zatvaranje u [TgSheet]. */
const val TG_SHEET_CLOSE_TAG = "tg_sheet_close"

/**
 * Donji list (površina 2, radius 24dp, bez senke): check-in, formula, prijava bola.
 * Naslov je zaglavlje za TalkBack, a dugme "Zatvori" je alternativa prevlačenju. Sadržaj se skroluje
 * (fontScale 2.0). Uvek se otvara do kraja (bez poluotvorenog stanja); [SheetState] se ne izlaže da API ostane stabilan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TgSheet(
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = TgRadius.sheet, topEnd = TgRadius.sheet),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = SCRIM_ALPHA),
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter)
                    .padding(bottom = TgTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                TgControlSurface(
                    onClick = onDismissRequest,
                    modifier =
                        Modifier
                            .size(TgTheme.spacing.touchTarget)
                            .semantics { testTag = TG_SHEET_CLOSE_TAG },
                ) {
                    TgIcon(icon = TgIcons.close, contentDescription = stringResource(R.string.tg_sheet_close))
                }
            }
            content()
        }
    }
}

private const val SCRIM_ALPHA = 0.64f
