package dev.trening.app.domain

import dev.trening.app.di.SessionContainer
import dev.trening.app.lock.SessionManager

/** Baza se koristi samo preko pozajmice otključane sesije. */
abstract class SessionUseCase(
    private val sessions: SessionManager,
) {
    protected suspend fun <T> withSession(block: suspend (SessionContainer) -> T): T? =
        sessions.withSession { session -> block(session) }
}
