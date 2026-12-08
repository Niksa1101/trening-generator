package dev.trening.app.feature.podesavanja

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import dev.trening.app.R
import dev.trening.app.feature.backup.Backup
import dev.trening.app.feature.backup.Restore
import dev.trening.app.nav.AppRoute
import dev.trening.designsystem.component.TgListItem
import dev.trening.designsystem.component.TgSectionTitle
import dev.trening.designsystem.component.TgSeparator
import dev.trening.designsystem.theme.TgRadius

/** Jedan red huba: ruta, ime rute za tag u testovima i tekstovi. */
internal data class PodesavanjaHubEntry(
    val route: AppRoute,
    val routeName: String,
    @StringRes val title: Int,
    @StringRes val description: Int,
)

internal data class PodesavanjaHubGroup(
    @StringRes val title: Int,
    val entries: List<PodesavanjaHubEntry>,
)

/**
 * Svi podekrani Podešavanja (TECH 5.5), grupisani kao u PRD F11. Ekrani kojima je vlasnik kasniji tiket
 * (Mišićne grupe T085, Podsetnici T084) su ovde
 * već povezani i ostaju placeholderi dok ih taj tiket ne zameni.
 */
internal val podesavanjaHubGroups: List<PodesavanjaHubGroup> =
    listOf(
        PodesavanjaHubGroup(
            title = R.string.podesavanja_hub_group_podaci,
            entries =
                listOf(
                    PodesavanjaHubEntry(
                        Backup,
                        "Backup",
                        R.string.podesavanja_hub_backup_title,
                        R.string.podesavanja_hub_backup_opis,
                    ),
                    PodesavanjaHubEntry(
                        Restore,
                        "Restore",
                        R.string.podesavanja_hub_restore_title,
                        R.string.podesavanja_hub_restore_opis,
                    ),
                    PodesavanjaHubEntry(
                        Podaci,
                        "Podaci",
                        R.string.podesavanja_hub_podaci_title,
                        R.string.podesavanja_hub_podaci_opis,
                    ),
                ),
        ),
        PodesavanjaHubGroup(
            title = R.string.podesavanja_hub_group_trening,
            entries =
                listOf(
                    PodesavanjaHubEntry(
                        Raspored,
                        "Raspored",
                        R.string.podesavanja_raspored_title,
                        R.string.podesavanja_hub_raspored_opis,
                    ),
                    PodesavanjaHubEntry(
                        Oprema,
                        "Oprema",
                        R.string.podesavanja_oprema_title,
                        R.string.podesavanja_hub_oprema_opis,
                    ),
                    PodesavanjaHubEntry(
                        Prioriteti,
                        "Prioriteti",
                        R.string.podesavanja_prioriteti_title,
                        R.string.podesavanja_hub_prioriteti_opis,
                    ),
                    PodesavanjaHubEntry(
                        MisicneGrupe,
                        "MisicneGrupe",
                        R.string.podesavanja_misicne_grupe_title,
                        R.string.podesavanja_hub_misicne_grupe_opis,
                    ),
                    PodesavanjaHubEntry(
                        StanjeIOgranicenja,
                        "StanjeIOgranicenja",
                        R.string.trening_settings_stanje_title,
                        R.string.trening_settings_hub_stanje_opis,
                    ),
                    PodesavanjaHubEntry(
                        TolerisanaDoza,
                        "TolerisanaDoza",
                        R.string.trening_settings_tolerisano_title,
                        R.string.trening_settings_hub_tolerisano_opis,
                    ),
                    PodesavanjaHubEntry(
                        RehabPrehab,
                        "RehabPrehab",
                        R.string.trening_settings_rehab_title,
                        R.string.trening_settings_hub_rehab_opis,
                    ),
                    PodesavanjaHubEntry(
                        Napredno,
                        "Napredno",
                        R.string.podesavanja_napredno_title,
                        R.string.podesavanja_hub_napredno_opis,
                    ),
                ),
        ),
        PodesavanjaHubGroup(
            title = R.string.podesavanja_hub_group_aplikacija,
            entries =
                listOf(
                    PodesavanjaHubEntry(
                        ZvukIVibracija,
                        "ZvukIVibracija",
                        R.string.podesavanja_zvuk_title,
                        R.string.podesavanja_hub_zvuk_opis,
                    ),
                    PodesavanjaHubEntry(
                        Podsetnici,
                        "Podsetnici",
                        R.string.podesavanja_podsetnici_title,
                        R.string.podesavanja_hub_podsetnici_opis,
                    ),
                    PodesavanjaHubEntry(
                        Bezbednost,
                        "Bezbednost",
                        R.string.podesavanja_bezbednost_title,
                        R.string.podesavanja_hub_bezbednost_opis,
                    ),
                    PodesavanjaHubEntry(
                        OAplikaciji,
                        "OAplikaciji",
                        R.string.podesavanja_o_aplikaciji_title,
                        R.string.podesavanja_hub_o_aplikaciji_opis,
                    ),
                ),
        ),
    )

internal fun podesavanjaHubItemTag(routeName: String): String = "podesavanja_hub_$routeName"

/**
 * Hub Podešavanja (tab): grupe redova od najmanje 56dp, samo tekst. Red "Backup" na vrhu grupe "Podaci"
 * nosi i stanje backupa ([backup] je `null` dok se ne učita, pa red ima samo opis).
 */
@Composable
internal fun PodesavanjaHubScreen(
    title: String,
    onOpen: (AppRoute) -> Unit,
    modifier: Modifier = Modifier,
    backup: BackupHubStatus? = null,
) {
    PodesavanjaPage(title = title, routeName = "Podesavanja", modifier = modifier) {
        podesavanjaHubGroups.forEach { group ->
            TgSectionTitle(stringResource(group.title))
            HubGroup {
                group.entries.forEachIndexed { index, entry ->
                    if (index > 0) TgSeparator()
                    val tag = Modifier.testTag(podesavanjaHubItemTag(entry.routeName))
                    if (entry.route == Backup) {
                        BackupHubRow(status = backup, onClick = { onOpen(entry.route) }, modifier = tag)
                    } else {
                        TgListItem(
                            headline = stringResource(entry.title),
                            supporting = stringResource(entry.description),
                            onClick = { onOpen(entry.route) },
                            modifier = tag,
                        )
                    }
                }
            }
        }
    }
}

/** Površina kao `TgCard`, ali bez unutrašnjeg razmaka, da redovi i linije idu od ivice do ivice. */
@Composable
private fun HubGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(TgRadius.card),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(content = content)
    }
}
