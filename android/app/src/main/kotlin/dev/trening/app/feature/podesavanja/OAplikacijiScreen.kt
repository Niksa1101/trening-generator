package dev.trening.app.feature.podesavanja

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import dev.trening.app.R
import dev.trening.designsystem.component.TgCard
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.theme.TgIcon
import dev.trening.designsystem.theme.TgIcons
import dev.trening.designsystem.theme.TgTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Jedna komponenta sa licencom: naziv, ime licence i tekstovi iz `assets/licenses/` (fontovi i Phosphor su u
 * `:core:designsystem`, ostalo u `:app`).
 */
internal data class LicenseEntry(
    val id: String,
    @StringRes val name: Int,
    @StringRes val license: Int,
    val assetFiles: List<String>,
)

/** Sve licence koje ekran prikazuje (TECH 9.3, tiket T056); test proverava da svaki fajl postoji. */
internal val licenseEntries: List<LicenseEntry> =
    listOf(
        LicenseEntry(
            id = "fonts",
            name = R.string.podesavanja_o_licenca_fonts_name,
            license = R.string.podesavanja_o_licenca_fonts_license,
            assetFiles = listOf("IBMPlexSans-OFL.txt", "SourceSans3-OFL.txt", "GeistMono-OFL.txt"),
        ),
        LicenseEntry(
            id = "phosphor",
            name = R.string.podesavanja_o_licenca_phosphor_name,
            license = R.string.podesavanja_o_licenca_phosphor_license,
            assetFiles = listOf("Phosphor-MIT.txt"),
        ),
        LicenseEntry(
            id = "bouncycastle",
            name = R.string.podesavanja_o_licenca_bouncycastle_name,
            license = R.string.podesavanja_o_licenca_bouncycastle_license,
            assetFiles = listOf("BouncyCastle-MIT.txt"),
        ),
        LicenseEntry(
            id = "sqlcipher",
            name = R.string.podesavanja_o_licenca_sqlcipher_name,
            license = R.string.podesavanja_o_licenca_sqlcipher_license,
            assetFiles = listOf("SQLCipher-BSD.txt"),
        ),
        LicenseEntry(
            id = "apache",
            name = R.string.podesavanja_o_licenca_apache_name,
            license = R.string.podesavanja_o_licenca_apache_license,
            assetFiles = listOf("Apache-2.0.txt"),
        ),
    )

internal fun licenseTag(id: String): String = "podesavanja_license_$id"

internal fun licenseTextTag(id: String): String = "podesavanja_license_text_$id"

internal const val VERSION_APP_TAG = "podesavanja_version_app"
internal const val VERSION_ENGINE_TAG = "podesavanja_version_engine"

/** O aplikaciji: verzija aplikacije i engine-a i licence fontova, ikona, Bouncy Castle-a i SQLCipher-a. */
@Composable
fun OAplikacijiScreen(
    dependencies: PodesavanjaDependencies,
    title: String,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
) {
    PodesavanjaPage(title = title, routeName = "OAplikaciji", modifier = modifier, onBack = onBack) {
        PodesavanjaSectionHeading(stringResource(R.string.podesavanja_o_verzija_heading))
        Text(
            text = stringResource(R.string.podesavanja_o_verzija_app, dependencies.appVersion),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(VERSION_APP_TAG),
        )
        Text(
            text = stringResource(R.string.podesavanja_o_verzija_engine, dependencies.engineVersion),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.testTag(VERSION_ENGINE_TAG),
        )
        PodesavanjaSectionHeading(stringResource(R.string.podesavanja_o_licence_heading))
        PodesavanjaBody(stringResource(R.string.podesavanja_o_licence_opis))
        licenseEntries.forEach { entry -> LicenseCard(entry) }
    }
}

@Composable
private fun LicenseCard(entry: LicenseEntry) {
    var expanded by rememberSaveable(entry.id) { mutableStateOf(false) }
    val text = if (expanded) licenseText(entry) else null
    val state =
        stringResource(
            if (expanded) R.string.podesavanja_o_licenca_expanded else R.string.podesavanja_o_licenca_collapsed,
        )
    TgCard(modifier = Modifier.testTag(licenseTag(entry.id))) {
        TgListItem(
            headline = stringResource(entry.name),
            supporting = stringResource(entry.license),
            trailing = {
                TgIcon(
                    icon = if (expanded) TgIcons.chevronUp else TgIcons.chevronDown,
                    contentDescription = null,
                    size = 20.dp,
                )
            },
            onClick = { expanded = !expanded },
            modifier = Modifier.semantics { stateDescription = state },
        )
        if (expanded) {
            Column(modifier = Modifier.fillMaxWidth().padding(TgTheme.spacing.lg).testTag(licenseTextTag(entry.id))) {
                Text(
                    text = text ?: stringResource(R.string.podesavanja_o_licenca_unavailable),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Tekstovi licence jedne komponente, jedan za drugim; `null` ako se asset ne može pročitati. */
@Composable
private fun licenseText(entry: LicenseEntry): String? {
    val assets = LocalContext.current.assets
    val loaded by produceState<String?>(initialValue = null, entry.id) {
        value =
            withContext(Dispatchers.IO) {
                try {
                    entry.assetFiles.joinToString("\n\n") { file ->
                        assets
                            .open("licenses/$file")
                            .bufferedReader(Charsets.UTF_8)
                            .use { it.readText() }
                            .trim()
                    }
                } catch (_: IOException) {
                    null
                }
            }
    }
    return loaded
}
