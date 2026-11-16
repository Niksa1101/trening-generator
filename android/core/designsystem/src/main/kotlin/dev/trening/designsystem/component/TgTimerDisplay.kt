package dev.trening.designsystem.component

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.trening.designsystem.theme.TgTheme

/** Test tagovi [TgTimerDisplay]: vreme i red za događaje (živa regija). */
const val TG_TIMER_TIME_TAG = "tg_timer_time"
const val TG_TIMER_EVENT_TAG = "tg_timer_event"

/**
 * Prikaz tajmera: [time] (npr. "01:30") u Geist Mono 64sp. Vreme se menja svake sekunde i zato NIJE
 * živa regija. TalkBack čuje samo [event] ("Pauza završena", "Još 10 sekundi", "Krug 3"), koji je
 * `LiveRegionMode.Polite` red i menja se samo na događaj tajmera. Red je uvek u rasporedu (prazan
 * kad nema događaja), pa se raspored ne pomera. Pri velikom fontu se broj smanjuje da stane u širinu.
 * [timeDescription] je izgovoreno vreme ("1 minut i 30 sekundi"), podrazumevano [time].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TgTimerDisplay(
    time: String,
    modifier: Modifier = Modifier,
    event: String? = null,
    timeDescription: String = time,
    color: Color = MaterialTheme.colorScheme.onBackground,
) {
    val style = TgTheme.type.timer
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(
            text = time,
            modifier =
                Modifier.semantics {
                    testTag = TG_TIMER_TIME_TAG
                    contentDescription = timeDescription
                },
            style = style.copy(color = color, textAlign = TextAlign.Center),
            maxLines = 1,
            autoSize = TextAutoSize.StepBased(minFontSize = 24.sp, maxFontSize = style.fontSize),
        )
        Text(
            text = event.orEmpty(),
            style = MaterialTheme.typography.titleMedium,
            color = TgTheme.colors.primaryEmphasis,
            textAlign = TextAlign.Center,
            modifier =
                Modifier
                    .heightIn(min = 32.dp)
                    .semantics {
                        testTag = TG_TIMER_EVENT_TAG
                        liveRegion = LiveRegionMode.Polite
                    },
        )
    }
}
