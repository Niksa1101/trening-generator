package dev.trening.app.feature.podesavanja

import android.content.Context
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.R
import dev.trening.app.feature.podesavanja.trening.SettingsOutcome
import dev.trening.app.feature.podesavanja.trening.TRAINING_SETTINGS_CONFIRM_TAG
import dev.trening.app.feature.podesavanja.trening.TRAINING_SETTINGS_CONSEQUENCE_TAG
import dev.trening.app.feature.podesavanja.trening.TRAINING_SETTINGS_OUTCOME_TAG
import dev.trening.app.feature.podesavanja.trening.TRAINING_SETTINGS_PREVIEW_TAG
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsActions
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsKind
import dev.trening.app.feature.podesavanja.trening.TrainingSettingsScreen
import dev.trening.data.db.entity.EquipmentItemEntity
import dev.trening.data.db.entity.TrainingProfileEntity
import dev.trening.data.db.mapper.toProfile
import dev.trening.data.repo.SettingsChange
import dev.trening.data.repo.SettingsConsequence
import dev.trening.data.repo.SettingsPreview
import dev.trening.data.repo.TrainingSettings
import dev.trening.data.revision.RevisionDiff
import dev.trening.engine.model.EquipmentKind
import dev.trening.engine.settings.SettingsRules
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingSettingsScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun opremaPrikazujePosledicePreJednePotvrdeNaFontScale2() {
        val actions = EquipmentActions()
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.showAtFontScale2 {
            TrainingSettingsScreen(
                kind = TrainingSettingsKind.OPREMA,
                title = context.getString(R.string.podesavanja_oprema_title),
                routeName = "Oprema",
                actions = actions,
            )
        }

        val preview = compose.onNodeWithTag(TRAINING_SETTINGS_PREVIEW_TAG)
        preview.performScrollTo().assertIsNotEnabled()
        compose
            .onNodeWithText(context.getString(R.string.wizard_equipment_pullup))
            .performScrollTo()
            .assertIsOn()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        preview.performScrollTo().assertHeightIsAtLeast(56.dp).performClick()
        compose.onNodeWithTag(TRAINING_SETTINGS_CONSEQUENCE_TAG).performScrollTo().assertIsDisplayed()
        compose.runOnIdle { assertEquals(emptyList<SettingsPreview>(), actions.applied) }

        compose
            .onNodeWithTag(TRAINING_SETTINGS_CONFIRM_TAG)
            .performScrollTo()
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        compose.onNodeWithTag(TRAINING_SETTINGS_OUTCOME_TAG).performScrollTo().assertIsDisplayed()
        compose.runOnIdle {
            assertEquals(SettingsChange.Oprema(emptyList()), actions.applied.single().change)
        }
        compose.assertNoHorizontalScroll()
    }

    private class EquipmentActions : TrainingSettingsActions {
        private val from = LocalDate.parse("2026-11-25")
        private val profile = TrainingProfileEntity(createdAt = Instant.EPOCH, updatedAt = Instant.EPOCH).toProfile()
        private var equipment = listOf(EquipmentItemEntity(kind = EquipmentKind.PULLUP_BAR, addedAt = Instant.EPOCH))
        val applied = mutableListOf<SettingsPreview>()

        override suspend fun load(): TrainingSettings =
            TrainingSettings(profile, 1, equipment, emptyList(), emptyList(), elbowMode = false, activeCycleEnd = null)

        override suspend fun preview(
            change: SettingsChange,
            basis: SettingsPreview?,
        ): SettingsPreview =
            SettingsPreview(
                change,
                SettingsRules(),
                SettingsConsequence.Revision(
                    from,
                    listOf(from),
                    RevisionDiff(
                        from.toString(),
                        daysChanged = 1,
                        daysAdded = 0,
                        daysRemoved = 0,
                        setsBefore = 4,
                        setsAfter = 2,
                    ),
                    removedItems = 1,
                ),
            )

        override suspend fun apply(preview: SettingsPreview): SettingsOutcome {
            applied += preview
            equipment = emptyList()
            return SettingsOutcome.Revised(from)
        }
    }
}
