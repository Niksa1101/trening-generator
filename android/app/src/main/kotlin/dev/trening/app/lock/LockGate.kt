package dev.trening.app.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer

/**
 * Kapija iznad NavHost-a (TECH 5.5): [content] (cela navigacija) se komponuje tek kad postoji
 * otvorena sesija. Lock ekran nije ruta.
 *
 * Placeholder (T016): baza još ne postoji, pa je sesija uvek "otvorena" i prazna.
 * T034 menja telo: lock ekran dok je zaključano, [content] sa sesijom iz `SessionManager`-a posle
 * otključavanja, a `KljucNevazi` kad baza ne može da se otvori.
 */
@Composable
fun LockGate(
    app: AppContainer,
    content: @Composable (SessionContainer) -> Unit,
) {
    val session = remember(app) { SessionContainer() }
    content(session)
}
