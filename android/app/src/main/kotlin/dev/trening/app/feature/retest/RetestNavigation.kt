package dev.trening.app.feature.retest

import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.test.TestDan
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import kotlinx.serialization.Serializable

@Serializable
data class Retest(
    val cycleId: Long,
) : AppRoute

fun NavGraphBuilder.retestDestinations(context: FeatureContext) {
    composable<Retest> { entry ->
        val cycleId = entry.toRoute<Retest>().cycleId
        RetestScreen(
            cycleId = cycleId,
            repository = context.session.retestRepository,
            clock = context.app.clock,
            onBack = { context.navigator.back() },
            onCheckIn = { context.navigator.navigate(CheckIn) },
            onTestDay = { date, review ->
                context.navigator.back()
                context.navigator.navigate(TestDan(date.toString(), review = review))
            },
        )
    }
}
