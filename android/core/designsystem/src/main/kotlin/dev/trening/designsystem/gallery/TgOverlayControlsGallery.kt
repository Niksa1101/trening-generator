package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import dev.trening.designsystem.component.TgConfirmDialog
import dev.trening.designsystem.component.TgDialog
import dev.trening.designsystem.component.TgNumberStepper
import dev.trening.designsystem.component.TgScaleSelector
import dev.trening.designsystem.component.TgScales
import dev.trening.designsystem.component.TgSetSquare
import dev.trening.designsystem.component.TgSetSquareGroup
import dev.trening.designsystem.component.TgSetState
import dev.trening.designsystem.component.TgSheet
import dev.trening.designsystem.component.TgTimerDisplay
import dev.trening.designsystem.component.TgTimerEvent
import dev.trening.designsystem.theme.TgTheme

/** Test tag korena ove sekcije galerije. */
const val TG_OVERLAY_GALLERY_TAG = "tg_overlay_gallery"

/** Naslovi sekcija, za test da je svaka komponenta u galeriji. */
val TgOverlayGallerySections: List<String> =
    listOf(
        "Sheet, dijalog, potvrda",
        "Brojač (stepper)",
        "Skala",
        "Kvadratići serija",
        "Tajmer",
    )

/**
 * Galerija overlay i trening kontrola (T018): `TgSheet`, `TgDialog`, `TgConfirmDialog`,
 * `TgNumberStepper`, `TgScaleSelector`, `TgSetSquare` (+ grupa) i `TgTimerDisplay`.
 * Poziva se jednom iz [TgThemeGallery].
 */
@Composable
fun TgOverlayControlsGallery(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.semantics { testTag = TG_OVERLAY_GALLERY_TAG },
        verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.xl),
    ) {
        OverlaySection(TgOverlayGallerySections[0]) { OverlaysDemo() }
        OverlaySection(TgOverlayGallerySections[1]) { StepperDemo() }
        OverlaySection(TgOverlayGallerySections[2]) { ScaleDemo() }
        OverlaySection(TgOverlayGallerySections[3]) { SetSquareDemo() }
        OverlaySection(TgOverlayGallerySections[4]) { TimerDemo() }
    }
}

@Composable
private fun OverlaySection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.md)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}

@Composable
private fun OverlaysDemo() {
    var sheet by rememberSaveable { mutableStateOf(false) }
    var dialog by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var typed by rememberSaveable { mutableStateOf(false) }
    val touch = Modifier.heightIn(min = TgTheme.spacing.touchTarget)
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.sm)) {
        OutlinedButton(onClick = { sheet = true }, modifier = touch) { Text("Otvori sheet") }
        OutlinedButton(onClick = { dialog = true }, modifier = touch) { Text("Otvori dijalog") }
        OutlinedButton(onClick = { confirm = true }, modifier = touch) { Text("Potvrda") }
        OutlinedButton(onClick = { typed = true }, modifier = touch) { Text("Potvrda kucanjem") }
    }
    if (sheet) {
        TgSheet(onDismissRequest = { sheet = false }, title = "Dnevna provera") {
            Text("Sadržaj lista: check-in, formula ili prijava bola.", style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (dialog) {
        TgDialog(
            onDismissRequest = { dialog = false },
            title = "Dijalog",
            confirmButton = { Button(onClick = { dialog = false }, modifier = touch) { Text("U redu") } },
        ) {
            Text("Opšti dijalog sa slotovima za dugmad.", style = MaterialTheme.typography.bodyLarge)
        }
    }
    if (confirm) {
        TgConfirmDialog(
            title = "Preskoči dan?",
            message = "Preskočene serije ostaju zabeležene sa razlogom.",
            confirmLabel = "Preskoči",
            onConfirm = { confirm = false },
            onDismiss = { confirm = false },
        )
    }
    if (typed) {
        TgConfirmDialog(
            title = "Obriši sve podatke?",
            message = "Ovo se ne može poništiti.",
            confirmLabel = "Obriši",
            onConfirm = { typed = false },
            onDismiss = { typed = false },
            destructive = true,
            typedConfirmation = "OBRIŠI",
        )
    }
}

@Composable
private fun StepperDemo() {
    var reps by rememberSaveable { mutableIntStateOf(12) }
    TgNumberStepper(value = reps, onValueChange = { reps = it }, label = "Ponavljanja", range = 0..60)
}

@Composable
private fun ScaleDemo() {
    var checkIn by rememberSaveable { mutableIntStateOf(2) }
    var rating by rememberSaveable { mutableIntStateOf(NONE) }
    var pain by rememberSaveable { mutableIntStateOf(7) }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        TgScaleSelector(
            range = TgScales.ZeroToFour,
            selected = checkIn.takeIf { it != NONE },
            onSelect = { checkIn = it },
            valueLabels = mapOf(0 to "Loše", 2 to "Srednje", 4 to "Odlično"),
            lowLabel = "0 = loše",
            highLabel = "4 = odlično",
        )
        TgScaleSelector(range = TgScales.OneToFive, selected = rating.takeIf { it != NONE }, onSelect = { rating = it })
        TgScaleSelector(
            range = TgScales.ZeroToTen,
            selected = pain.takeIf { it != NONE },
            onSelect = { pain = it },
            lowLabel = "0 = bez bola",
            highLabel = "10 = najgori bol",
        )
    }
}

@Composable
private fun SetSquareDemo() {
    val states = remember { mutableStateListOf(TgSetState.Active, *Array(DEMO_SETS - 1) { TgSetState.Pending }) }
    Column(verticalArrangement = Arrangement.spacedBy(TgTheme.spacing.lg)) {
        val sample = listOf(TgSetState.Done, TgSetState.Active, TgSetState.Pending, TgSetState.Skipped)
        TgSetSquareGroup(title = "Serije 3 × 12", states = sample) {
            sample.forEachIndexed { i, state -> TgSetSquare("12", state, onClick = {}, setNumber = i + 1) }
        }
        TgSetSquareGroup(title = "JR 1–6", states = states.toList()) {
            states.forEachIndexed { i, state ->
                TgSetSquare(
                    label = (i + 1).toString(),
                    state = state,
                    onClick = { states[i] = if (state == TgSetState.Done) TgSetState.Pending else TgSetState.Done },
                    setNumber = 1,
                    partNumber = i + 1,
                )
            }
        }
        TgSetSquareGroup(title = "TH deo, 5s", states = listOf(TgSetState.Done, TgSetState.Pending)) {
            TgSetSquare("5s", TgSetState.Done, onClick = {}, setNumber = 1, partNumber = 1)
            TgSetSquare("5s", TgSetState.Pending, onClick = {}, setNumber = 1, partNumber = 2)
        }
    }
}

@Composable
private fun TimerDemo() {
    TgTimerDisplay(
        time = "01:30",
        event = TgTimerEvent("Pauza traje do 01:30", sequence = 1),
        timeDescription = "1 minut i 30 sekundi",
    )
}

private const val DEMO_SETS = 6
private const val NONE = -1
