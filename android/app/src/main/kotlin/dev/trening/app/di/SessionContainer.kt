package dev.trening.app.di

/**
 * Zavisnosti koje postoje samo dok je app otključana (TECH 5.2): otvorena baza, DAO-i,
 * repozitorijumi, use case-ovi. Pravi ga `SessionManager` posle otključavanja, uništava se pri
 * zaključavanju.
 *
 * Za sada je prazan placeholder (T016); T034 dodaje bazu, DAO-e i repozitorijume, T043 sve DAO-e.
 * Deljeni fajl, **samo dodavanje** (README §5). Feature-i ne čitaju polja odavde direktno u
 * ekranima, nego kroz svoju fabriku zavisnosti (`feature/<x>/<X>Dependencies`).
 */
class SessionContainer
