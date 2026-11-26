package dev.trening.app.feature.podesavanja

import android.database.sqlite.SQLiteException
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.trening.app.R
import dev.trening.app.feature.wizard.muscleName
import dev.trening.app.feature.wizard.priorityName
import dev.trening.data.repo.SpecializationSave
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgSheet
import dev.trening.engine.model.MuscleGroup
import dev.trening.engine.model.SpecPriority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun MisicneGrupeScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    val repository = remember(dependencies.session) { dependencies.session.accessoryRepository }
    val targets by remember(repository) { repository.targets() }.collectAsStateWithLifecycle(null)
    val scope = rememberCoroutineScope()
    val clock = dependencies.app.clock
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<Int?>(null) }
    var editing by rememberSaveable { mutableStateOf<MuscleGroup?>(null) }

    PodesavanjaPage(title = title, routeName = "MisicneGrupe", modifier = modifier, onBack = onBack) {
        Text(stringResource(R.string.accessory_target_intro))
        message?.let { Text(stringResource(it)) }
        val priorities = targets?.associate { it.muscleGroup to it.priority }
        MuscleGroup.entries.forEach { muscle ->
            TgListItem(
                headline = muscleName(muscle),
                supporting = priorities?.let { priorityName(it[muscle]) },
                enabled = priorities != null && !busy,
                onClick = { editing = muscle },
            )
        }
        val group = editing
        if (group != null && priorities != null) {
            PrioritySheet(
                muscle = group,
                priority = priorities[group],
                onDismiss = { editing = null },
                onSave = { selected ->
                    editing = null
                    busy = true
                    scope.launch {
                        try {
                            message =
                                when (repository.setTarget(group, selected, clock.today(), clock.now())) {
                                    SpecializationSave.SAVED -> R.string.accessory_target_saved
                                    SpecializationSave.PROPOSED -> R.string.accessory_target_proposed
                                    SpecializationSave.BUSY -> R.string.accessory_target_busy
                                }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: SQLiteException) {
                            message = R.string.accessory_target_failed
                        } catch (_: IllegalStateException) {
                            message = R.string.accessory_target_failed
                        } finally {
                            busy = false
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun PrioritySheet(
    muscle: MuscleGroup,
    priority: SpecPriority?,
    onDismiss: () -> Unit,
    onSave: (SpecPriority?) -> Unit,
) {
    var selected by rememberSaveable(muscle) { mutableStateOf(priority) }
    TgSheet(onDismissRequest = onDismiss, title = muscleName(muscle)) {
        (listOf(null) + SpecPriority.entries).forEach { option ->
            TgListItem(
                headline = priorityName(option),
                supporting = if (selected == option) stringResource(R.string.accessory_selected) else null,
                onClick = { selected = option },
            )
        }
        TgButton(
            text = stringResource(R.string.accessory_target_save),
            onClick = { onSave(selected) },
            enabled = selected != priority,
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
