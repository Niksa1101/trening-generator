package dev.trening.app.feature.lakat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.trening.engine.model.PainMoment
import java.time.LocalDate

/** Ekran `Lakat` (T080): faze, ograničenja, bol log, predlozi i isključivanje režima (`LakatHome.kt`). */
@Composable
fun LakatScreen(
    dependencies: LakatDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onPain: (LocalDate, PainMoment) -> Unit = { _, _ -> },
    onReport: () -> Unit = {},
) {
    LakatHomeScreen(
        dependencies = dependencies,
        title = title,
        onBack = onBack,
        onPain = onPain,
        onReport = onReport,
        modifier = modifier,
    )
}
