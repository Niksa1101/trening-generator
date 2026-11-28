package dev.trening.app.feature.evaluacija

import androidx.compose.runtime.remember
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import dev.trening.app.domain.plan.GenerateCyclePlanUseCase
import dev.trening.app.feature.checkin.CheckIn
import dev.trening.app.feature.wizard.Wizard
import dev.trening.app.nav.AppRoute
import dev.trening.app.nav.FeatureContext
import dev.trening.engine.model.WizardStep
import kotlinx.serialization.Serializable

/** Ruta `Evaluacija` (TECH 5.5); datumi su ISO stringovi, id-jevi su Room `Long`. */
@Serializable
data class Evaluacija(
    val cycleId: Long,
) : AppRoute

@Serializable
data class BridgeReview(
    val cycleId: Long,
) : AppRoute

/** Pregled zatvaranja ciklusa se otvara iz taba Danas. */
fun NavGraphBuilder.evaluacijaDestinations(context: FeatureContext) {
    val dependencies = EvaluacijaDependencies(context.app, context.session)
    composable<BridgeReview> { entry ->
        val route = entry.toRoute<BridgeReview>()
        val clock = context.app.clock
        val continuation = remember { context.session.cycleContinuationRepository }
        val generate = remember { GenerateCyclePlanUseCase(context.session, clock) }
        BridgeReviewScreen(
            onConfirm = { continuation.confirmBridge(route.cycleId, clock.today(), clock.now(), generate::invoke) },
            onCheckIn = { context.navigator.navigate(CheckIn) },
            onBack = { context.navigator.back() },
        )
    }
    composable<Evaluacija> { entry ->
        EvaluacijaRoute(
            route = entry.toRoute<Evaluacija>(),
            dependencies = dependencies,
            onBack = { context.navigator.back() },
            onDone = { context.navigator.back() },
            onNewMacrocycle = { context.navigator.navigate(Wizard(WizardStep.GOALS.code)) },
        )
    }
}
