package dev.trening.app.feature.plan

import dev.trening.app.di.SessionContainer

class PlanDependencies(
    session: SessionContainer,
) {
    val repository by lazy { session.planRepository }
}
