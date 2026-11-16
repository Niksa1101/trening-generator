package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import dev.trening.designsystem.component.TgAlert
import dev.trening.designsystem.component.TgAlertVariant
import dev.trening.designsystem.component.TgBadge
import dev.trening.designsystem.component.TgBadgeVariant
import dev.trening.designsystem.component.TgButton
import dev.trening.designsystem.component.TgButtonSize
import dev.trening.designsystem.component.TgButtonVariant
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgCardHeader
import dev.trening.designsystem.component.TgEmptyState
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgProgress
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.component.TgStepProgress
import dev.trening.designsystem.component.TgSwitch
import dev.trening.designsystem.component.TgTabs
import dev.trening.designsystem.component.TgTextField
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme

/** Test tag sekcije osnovnih komponenti (T017). */
const val TG_CORE_COMPONENTS_TAG = "tg_core_components"

/**
 * Sekcija galerije sa osnovnim komponentama (T017): sve varijante dugmadi, znački, banera i
 * osnovne kontrole. Poziva se unutar [TgThemeGallery]; oznake varijanti su tekst na ekranu.
 */
@Composable
fun TgCoreComponentsGallery(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.semantics { testTag = TG_CORE_COMPONENTS_TAG },
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xl),
    ) {
        Text("Komponente: osnovne", style = MaterialTheme.typography.titleLarge)
        ButtonsGallery()
        BadgesGallery()
        AlertsGallery()
        CardGallery()
        ListGallery()
        ControlsGallery()
        ProgressGallery()
    }
}

@Composable
private fun GallerySubsection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        content()
    }
}

@Composable
private fun ButtonsGallery() {
    GallerySubsection("TgButton") {
        TgButtonVariant.entries.forEach { variant ->
            TgButton(
                text = "Dugme: ${variant.name.lowercase()}",
                onClick = {},
                variant = variant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        TgButton(
            text = "Dugme: disabled",
            onClick = {},
            enabled = false,
            modifier = Modifier.fillMaxWidth(),
        )
        TgButton(
            text = "Dugme: ikona",
            onClick = {},
            leadingIcon = TgIcons.play,
            modifier = Modifier.fillMaxWidth(),
        )
        TgButton(
            text = "Dugme: large",
            onClick = {},
            size = TgButtonSize.Large,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun BadgesGallery() {
    GallerySubsection("TgBadge") {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm),
        ) {
            TgBadgeVariant.entries.forEach { variant ->
                TgBadge(text = "Značka: ${variant.name.lowercase()}", variant = variant)
            }
            TgBadge(text = "Značka: ikona", variant = TgBadgeVariant.Warning, leadingIcon = TgIcons.warning)
        }
    }
}

@Composable
private fun AlertsGallery() {
    GallerySubsection("TgAlert") {
        TgAlert(
            title = "Alert: default",
            description = "Danas 2 serije manje zbog umora.",
        )
        TgAlert(
            title = "Alert: warning",
            description = "Oprez za lakat, smanjen volumen.",
            variant = TgAlertVariant.Warning,
        )
        TgAlert(
            title = "Alert: destructive",
            description = "Trening je zaustavljen iz bezbednosnih razloga.",
            variant = TgAlertVariant.Destructive,
        )
        var dismissed by rememberSaveable { mutableStateOf(false) }
        if (!dismissed) {
            TgAlert(
                title = "Alert: predlog",
                description = "Predlog nove izmene plana.",
                action = { TgButton(text = "Alert: prihvati", onClick = {}, variant = TgButtonVariant.Outline) },
                onDismiss = { dismissed = true },
            )
        }
    }
}

@Composable
private fun CardGallery() {
    GallerySubsection("TgCard") {
        TgCard(
            modifier = Modifier.fillMaxWidth(),
            header = {
                TgCardHeader(
                    title = "Kartica: naslov",
                    description = "Opis kartice",
                    trailing = { TgBadge(text = "Kartica: značka", variant = TgBadgeVariant.Secondary) },
                )
            },
            footer = { TgButton(text = "Kartica: akcija", onClick = {}, variant = TgButtonVariant.Secondary) },
        ) {
            Text("Kartica: sadržaj", style = MaterialTheme.typography.bodyMedium)
        }
        TgCard(onClick = {}, modifier = Modifier.fillMaxWidth()) {
            Text("Kartica: dodirljiva", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ListGallery() {
    GallerySubsection("TgListItem, TgSeparator, TgEmptyState") {
        TgListItem(headline = "Red: običan", supporting = "Sa opisom")
        TgSeparator()
        TgListItem(
            headline = "Red: dodirljiv",
            supporting = "Sa ikonom i značkom",
            leadingIcon = TgIcons.timer,
            trailing = { TgBadge(text = "Red: značka", variant = TgBadgeVariant.Outline) },
            onClick = {},
        )
        TgSeparator()
        TgListItem(headline = "Red: onemogućen", onClick = {}, enabled = false)
        TgSeparator()
        TgEmptyState(
            title = "Prazno: naslov",
            description = "Još nema podataka za prikaz.",
            icon = TgIcons.info,
            action = { TgButton(text = "Prazno: akcija", onClick = {}) },
        )
    }
}

@Composable
private fun ControlsGallery() {
    GallerySubsection("TgTextField, TgSwitch, TgTabs") {
        var text by rememberSaveable { mutableStateOf("") }
        TgTextField(
            value = text,
            onValueChange = { text = it },
            label = "Polje: naziv",
            supportingText = "Pomoćni tekst",
        )
        TgTextField(
            value = "abc",
            onValueChange = {},
            label = "Polje: greška",
            errorText = "Unesi broj",
        )
        TgTextField(value = "", onValueChange = {}, label = "Polje: onemogućeno", enabled = false)
        var on by rememberSaveable { mutableStateOf(true) }
        TgSwitch(
            checked = on,
            onCheckedChange = { on = it },
            label = "Prekidač: uključen",
            description = "Opis prekidača",
        )
        TgSwitch(checked = false, onCheckedChange = {}, label = "Prekidač: isključen")
        TgSwitch(checked = true, onCheckedChange = {}, label = "Prekidač: onemogućen", enabled = false)
        var tab by rememberSaveable { mutableIntStateOf(0) }
        TgTabs(
            options = listOf("Tab: nedelja", "Tab: ciklus", "Tab: plan"),
            selectedIndex = tab,
            onSelect = { tab = it },
        )
    }
}

@Composable
private fun ProgressGallery() {
    GallerySubsection("TgProgress") {
        TgStepProgress(step = 2, totalSteps = 5)
        TgProgress(progress = 0.6f, contentDescription = "Napredak: 60 posto")
    }
}
