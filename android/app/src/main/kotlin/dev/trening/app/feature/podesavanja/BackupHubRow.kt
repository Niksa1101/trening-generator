package dev.trening.app.feature.podesavanja

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.trening.app.R
import dev.trening.app.feature.backup.BackupPolicy
import dev.trening.app.feature.backup.BackupSnapshot
import dev.trening.app.format.DateFormat
import dev.trening.app.format.DateStyle
import dev.trening.designsystem.theme.TgTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val STACKED_FONT_SCALE = 1.3f

/** Reč koja stoji uz red "Backup" na hubu. */
internal enum class BackupHubState(
    @StringRes val label: Int,
) {
    FAILED(R.string.podesavanja_hub_backup_failed),
    LATE(R.string.podesavanja_hub_backup_late),
    NOT_SET_UP(R.string.podesavanja_hub_backup_not_set),
    NEVER(R.string.podesavanja_hub_backup_never),
    DUE(R.string.podesavanja_hub_backup_due),
    OK(R.string.podesavanja_hub_backup_ok),
}

internal data class BackupHubStatus(
    val lastSuccess: LocalDate?,
    val state: BackupHubState,
)

/** Stanje reda po istim pravilima kao kartice na "Danas" ([BackupPolicy]); najhitniji razlog ima prednost. */
internal fun backupHubStatus(
    snapshot: BackupSnapshot,
    now: Instant,
    zone: ZoneId,
): BackupHubStatus {
    val last = snapshot.lastSuccessAtMs
    val state =
        when {
            BackupPolicy.failureReason(snapshot) != null -> BackupHubState.FAILED
            last != null && BackupPolicy.overdue(snapshot, now) -> BackupHubState.LATE
            !BackupPolicy.configured(snapshot) -> BackupHubState.NOT_SET_UP
            last == null -> BackupHubState.NEVER
            BackupPolicy.fileDue(snapshot, now) -> BackupHubState.DUE
            else -> BackupHubState.OK
        }
    return BackupHubStatus(last?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }, state)
}

/** Istaknut red "Backup": datum poslednjeg uspeha i stanje rečju; pri većem fontu reč ide ispod teksta. */
@Composable
internal fun BackupHubRow(
    status: BackupHubStatus?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = TgTheme.spacing
    val stacked = LocalDensity.current.fontScale > STACKED_FONT_SCALE
    val last = status?.lastSuccess
    val supporting =
        when {
            status == null -> stringResource(R.string.podesavanja_hub_backup_opis)
            last == null -> stringResource(R.string.backup_status_never)
            else -> stringResource(R.string.backup_status_last_success, DateFormat.format(last, DateStyle.SHORT))
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 72.dp)
                .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            Text(
                text = stringResource(R.string.podesavanja_hub_backup_title),
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (stacked && status != null) StateChip(status.state)
        }
        if (!stacked && status != null) StateChip(status.state)
    }
}

/** Bez sopstvenog semantičkog čvora (za razliku od `TgBadge`), da TalkBack čita ceo red odjednom. */
@Composable
private fun StateChip(state: BackupHubState) {
    val scheme = MaterialTheme.colorScheme
    val tg = TgTheme.colors
    val (container, content) =
        when (state) {
            BackupHubState.OK -> scheme.surfaceContainerHighest to scheme.onSurface
            BackupHubState.FAILED -> scheme.errorContainer to scheme.onErrorContainer
            else -> tg.warningContainer to tg.onWarningContainer
        }
    Text(
        text = stringResource(state.label),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = content,
        modifier =
            Modifier
                .background(container, RoundedCornerShape(percent = 50))
                .padding(horizontal = TgTheme.spacing.md, vertical = TgTheme.spacing.xs),
    )
}
