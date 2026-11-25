package dev.trening.app.format

import dev.trening.engine.model.ReasonCode

// Tabela srpskih tekstova za svaki `ReasonCode` (T036). Iscrpan `when`: nov kod u engine-u se ne kompajlira dok ne
// dobije tekst ovde (append-only, dodaj na kraj odgovarajuce grupe). Kljucevi argumenata su oni koje engine upisuje u
// `Modification.args` (SlotMapper, InjuryPolicy, ResolveTests) ili `ReasonText.of(HorizonWarning)`.

private fun fixed(text: String) = ReasonSpec(emptySet()) { text }

private fun spec(
    vararg args: String,
    render: (ReasonArgs) -> String,
) = ReasonSpec(args.toSet(), render)

/** Tekst za kodove koji citaju samo argument `test`: `{t}` je " za Z" ili prazno. */
private fun withTest(text: (String) -> String) =
    spec("test") { a ->
        text(a.test()?.let { " za $it" } ?: "")
    }

private fun weeksText(n: Int): String = "$n ${plural(n, "nedelju", "nedelje", "nedelja")}"

private fun cyclesText(n: Int): String = "$n ${plural(n, "ciklus", "ciklusa", "ciklusa")}"

private fun setsText(n: Int): String = "$n ${plural(n, "serija", "serije", "serija")}"

private fun inParens(text: String?): String = text?.let { " ($it)" } ?: ""

@Suppress("CyclomaticComplexMethod", "LongMethod")
internal fun reasonSpec(code: ReasonCode): ReasonSpec =
    when (code) {
        // Plan
        ReasonCode.INITIAL_PLAN -> fixed("Prvi plan ciklusa, napravljen iz tvojih testova i podešavanja.")

        // Spremnost (F16)
        ReasonCode.READINESS_YELLOW_SINGLE ->
            spec("sets") { a ->
                a.int("sets")?.let { "Danas ${setsText(it)} manje zbog umora." }
                    ?: "Danas manje serija zbog umora: jedan znak da nisi sasvim spreman."
            }
        ReasonCode.READINESS_YELLOW_MULTI ->
            spec("sets") { a ->
                a.int("sets")?.let { "Danas ${setsText(it)} manje: više znakova umora zajedno." }
                    ?: "Danas lakši trening: više znakova umora zajedno."
            }
        ReasonCode.READINESS_RED -> fixed("Danas odmor ili vrlo lagan trening: stanje spremnosti je crveno.")
        ReasonCode.MISSING_CHECK_IN -> fixed("Provera stanja nije urađena, pa se plan ne menja. Radi uz oprez.")
        ReasonCode.LOCAL_PAIN ->
            spec("region") { a ->
                "Lokalni bol${inParens(a.region())}: vežbe koje ga opterećuju su smanjene ili zamenjene."
            }

        // Povreda i bezbednost (F17)
        ReasonCode.SAFETY_STOP ->
            spec("region") { a ->
                "Prekini trening: javio si znak koji traži zaustavljanje${inParens(a.region())}. " +
                    "Ne nastavljaj dok se ne smiri."
            }
        ReasonCode.INJURY_ACTIVATED -> fixed("Uključen je režim povrede: plan je prilagođen.")
        ReasonCode.INJURY_TIGHTENED -> fixed("Režim povrede je pooštren zbog jačeg bola ili slabije funkcije.")
        ReasonCode.INJURY_RELEASED -> fixed("Režim povrede je ublažen: ispunjeni su kriterijumi.")

        // L/P odluke
        ReasonCode.PHASE_FORWARD -> fixed("Prelaz u sledeću fazu: bol je bio nizak dovoljno dugo.")
        ReasonCode.PHASE_REPEAT -> fixed("Ostaješ u istoj fazi: bol je u zoni opreza ili je faza prekratka.")
        ReasonCode.PHASE_BACK -> fixed("Povratak u prethodnu fazu zbog bola.")
        ReasonCode.PHASE_IMMEDIATE_REGRESSION -> fixed("Odmah nazad u nižu fazu: bol je prešao dozvoljenu granicu.")

        // Prelazne faze (F18.1)
        ReasonCode.PLANNED_DELOAD -> fixed("Planirana lakša nedelja (deload) radi oporavka.")
        ReasonCode.REACTIVE_DELOAD -> fixed("Lakša nedelja zbog umora koji se nakupio.")
        ReasonCode.INJURY_DELOAD -> fixed("Lakša nedelja zbog povrede.")
        ReasonCode.TAPER -> fixed("Taper: volumen se smanjuje pred retest da bi bio svež.")
        ReasonCode.DELOAD_MERGE -> fixed("Planirani deload je spojen sa prelaznom nedeljom.")

        // Pomocne faze
        ReasonCode.BRIDGE_ENTRY -> fixed("Prelazna nedelja: lagan trening dok ne budeš spreman za retest.")
        ReasonCode.BRIDGE_EXIT -> fixed("Kraj prelazne nedelje: vraćaš se na plan.")
        ReasonCode.PAUSE_ENTRY -> fixed("Pauza: plan je zaustavljen na tvoj zahtev.")
        ReasonCode.PAUSE_EXIT -> fixed("Kraj pauze: plan se nastavlja od istog mesta.")

        // Retest (F18.2)
        ReasonCode.RETEST_DEFERRED -> fixed("Retest je odložen: još nisi spreman, plan se nastavlja.")
        ReasonCode.RETEST_PARTIAL -> fixed("Delimičan retest: testira se samo ono što je bezbedno.")
        ReasonCode.RETEST_SUBMAX ->
            withTest { t -> "Submaksimalni test$t: staješ 2 ponavljanja pre otkaza, rezultat je procena." }

        // Training max (F19)
        ReasonCode.TM_INITIAL -> withTest { t -> "Početni TM$t: uzet iz rezultata testa." }
        ReasonCode.TM_TREND_DOWN -> withTest { t -> "Predloženo je smanjenje TM$t zbog ponovljenog pada učinka." }
        ReasonCode.TM_TREND_UP ->
            withTest { t ->
                "Predloženo je povećanje TM$t zbog ponovljenog treninga sa rezervom."
            }
        ReasonCode.TM_MANUAL -> withTest { t -> "Ručni predlog promene TM$t." }
        ReasonCode.TM_PROTOCOL_CHANGE -> withTest { t -> "TM$t je ponovo postavljen jer se promenio način testiranja." }

        // Podesavanja koja menjaju buducnost
        ReasonCode.SCHEDULE_CHANGE -> fixed("Raspored je promenjen, pa su dani u planu preraspoređeni.")
        ReasonCode.EQUIPMENT_CHANGE -> fixed("Promenjena je oprema, pa su vežbe prilagođene.")
        ReasonCode.EQUIPMENT_MISSING -> fixed("Nedostaje oprema za vežbu, pa je zamenjena dostupnom.")

        // Budzet, +15%, finalni validator, doza 0
        ReasonCode.BUDGET_CAP -> fixed("Ukupan volumen je ograničen budžetom opterećenja.")
        ReasonCode.WEEKLY_GROWTH_CAP -> fixed("Rast opterećenja je najviše +15% u odnosu na prošlu nedelju.")
        ReasonCode.ROUNDING_CAP -> fixed("Zaokruživanje je ograničeno da doza ne pređe dozvoljeni plafon.")
        ReasonCode.DOSE_ZERO_OMITTED -> fixed("Vežba je izostavljena: posle ograničenja doza je pala na nulu.")

        // Specijalizacija (F20)
        ReasonCode.SPECIALIZATION_REBALANCE ->
            fixed("Specijalizacija: volumen je preraspoređen ka mišićnoj grupi koju si izabrao.")
        ReasonCode.INCLINE_REDUCED -> fixed("Incline sklekovi su smanjeni radi ravnoteže specijalizacije.")
        ReasonCode.ACCESSORY_ADDED -> fixed("Dodata je dodatna vežba za specijalizaciju.")
        ReasonCode.ACCESSORY_OMITTED -> fixed("Dodatna vežba je izostavljena.")

        // Double progression (F20.3)
        ReasonCode.ACCESSORY_LOAD_UP -> fixed("Dodatna vežba: veći teg, jer si ispunio gornju granicu ponavljanja.")
        ReasonCode.ACCESSORY_REPS_UP -> fixed("Dodatna vežba: više ponavljanja pri istom tegu.")
        ReasonCode.ACCESSORY_SET_UP -> fixed("Dodatna vežba: još jedna serija.")
        ReasonCode.ACCESSORY_REDUCE -> fixed("Dodatna vežba je smanjena jer cilj prošli put nije ostvaren.")

        // Korisnik
        ReasonCode.USER_REDUCE -> fixed("Smanjeno po tvom izboru.")
        ReasonCode.USER_SKIP -> fixed("Preskočeno po tvom izboru.")
        ReasonCode.USER_CHOICE -> fixed("Izabrano po tvom izboru.")

        // Periodizacija (F14.3, AT27)
        ReasonCode.NEXT_CYCLE_RECOMMENDATION -> fixed("Preporuka za sledeći ciklus, na osnovu ciljeva i rezultata.")
        ReasonCode.MACROCYCLE_EXTEND ->
            spec("horizonWeeks", "extensionWeeks") { a ->
                val horizon = a.int("horizonWeeks")?.let { " u ${weeksText(it)}" } ?: ""
                val longer = a.int("extensionWeeks")?.takeIf { it > 0 }?.let { " za ${weeksText(it)}" } ?: ""
                "Ni prvi ciklus ne staje$horizon. Produži plan$longer ili smanji ciljeve."
            }
        ReasonCode.MACROCYCLE_FEWER_CYCLES ->
            spec("horizonWeeks", "fittingCycles", "requiredWeeks", "extensionWeeks") { a ->
                val horizon = a.int("horizonWeeks")?.let { " u ${weeksText(it)}" } ?: " u izabrani horizont"
                val fitting = a.int("fittingCycles")?.let { " Plan je skraćen na ${cyclesText(it)}." } ?: ""
                val required = a.int("requiredWeeks")?.let { " Za sve ciljeve treba ${weeksText(it)}." } ?: ""
                val longer = a.int("extensionWeeks")?.takeIf { it > 0 }
                val extend = longer?.let { " Ili produži plan za ${weeksText(it)}." } ?: ""
                "Svi ciljevi ne staju$horizon.$fitting$required$extend"
            }

        // Raspored (F3.4)
        ReasonCode.SLOT_HEAVY_CAP ->
            spec("kind", "capPct") { a ->
                val cap = a.pct("capPct")?.let { " na $it" } ?: ""
                if (a.raw("kind") == "heavy_grip") {
                    "Plafon opterećenja$cap: dan je pred teškim danom sa najtežim hvatom."
                } else {
                    "Plafon opterećenja vuče$cap: sledeći dan je težak, pa se oporavak štedi."
                }
            }
        ReasonCode.SLOT_DEHEAVY ->
            spec("slot", "templateBlock", "from", "kind") { a ->
                val block = a.blockKind("from")?.let { " „$it”" } ?: ""
                if (a.raw("kind") == "penalty") {
                    "Penalty serije$block su zamenjene ravnim: najteži hvat ide samo na prvi dan u rasporedu."
                } else {
                    "Blok$block je ublažen: najteži hvat ide samo na prvi dan u rasporedu."
                }
            }
        ReasonCode.SLOT_OMITTED ->
            spec("templateDay", "title", "slot", "role", "weekday", "cause") { a ->
                val title = a.raw("title")?.let { " „$it”" } ?: ""
                if (a.raw("cause") == "elbow_slot3") {
                    "Dan$title je izostavljen: lakat režim ne dozvoljava treći dan sa vučom."
                } else {
                    "Dan$title je izostavljen zbog rasporeda: nema mesta za njega${inParens(a.weekday("weekday"))}."
                }
            }
        ReasonCode.SLOT_EMOM_ONLY ->
            spec("slot", "templateBlock", "from", "intervalSec") { a ->
                val block = a.blockKind("from")?.let { " „$it”" } ?: ""
                val interval = a.int("intervalSec")?.let { " (interval najmanje ${it}s)" } ?: ""
                "Lakat režim: blok$block ide samo kao EMOM$interval, inače otpada."
            }

        // Povreda: ogranicenja i zamene
        ReasonCode.INJURY_PHASE_CAP -> fixed("Plafon opterećenja iz trenutne faze povrede.")
        ReasonCode.INJURY_FORBIDDEN_FAMILY ->
            spec("test") { a ->
                a.test()?.let { "Test $it se ne radi dok traje povreda." }
                    ?: "Ova vrsta vežbi je zabranjena u trenutnoj fazi povrede."
            }
        ReasonCode.INJURY_SUBSTITUTION -> fixed("Vežba je zamenjena bezbednijom za povređeno mesto.")
        ReasonCode.INJURY_HOLD_BH_TO_TH -> fixed("Donji izdržaj (BH) je zamenjen gornjim (TH) zbog lakta.")
        ReasonCode.INJURY_PENALTY_REMOVED -> fixed("Penalty serije su uklonjene zbog povrede.")
        ReasonCode.INJURY_TOLERATED_REFERENCE -> fixed("Doza je ograničena na nivo koji tvoje telo podnosi.")

        // Training max: dodatno
        ReasonCode.TM_CONSERVATIVE_FACTOR ->
            withTest { t ->
                "TM$t je smanjen konzervativnim faktorom (bezbedan start)."
            }
        ReasonCode.TM_DERIVED -> withTest { t -> "TM$t je izveden iz druge baze: nije testiran." }
        ReasonCode.TM_DEFERRED -> withTest { t -> "Test$t je odložen: dok se ne uradi, plan koristi zamenu." }

        // Specijalizacija: dodatno
        ReasonCode.SPEC_DECLINE_ADDED -> fixed("Specijalizacija: dodat je decline sklek.")
        ReasonCode.SPEC_LATERAL_RAISE -> fixed("Specijalizacija: dodato je bočno podizanje za ramena.")
        ReasonCode.SPEC_NO_EQUIPMENT -> fixed("Specijalizacija: vežba nije dodata jer nemaš potrebnu opremu.")
        ReasonCode.SPEC_NO_BUDGET -> fixed("Specijalizacija: vežba nije dodata jer nema mesta u budžetu opterećenja.")
        ReasonCode.SPEC_REHAB_PROTECTED -> fixed("Specijalizacija ne dira vežbe koje štite povređeno mesto.")

        // Budzet i napredovanje
        ReasonCode.BUDGET_ACCESSORY_DROPPED -> fixed("Dodatna vežba je izbačena da se ne pređe budžet opterećenja.")
        ReasonCode.PROGRESSION_ONE_DIMENSION ->
            fixed("Napredovanje je samo u jednoj dimenziji: menja se teg, ponavljanja ili serije, ne više odjednom.")

        // Finalni validator
        ReasonCode.VALIDATOR_FORBIDDEN_IN_HIDDEN_BLOCK -> fixed("Zabranjena vežba je otkrivena u bloku i uklonjena.")
        ReasonCode.VALIDATOR_CAP_EXCEEDED -> fixed("Doza je premašivala plafon, pa je spuštena na dozvoljeno.")
        ReasonCode.VALIDATOR_NO_SAFE_SOLUTION ->
            fixed("Nema bezbednog rešenja za ovaj dan: preskoči ga ili se javi za procenu.")

        // Odbijanja prelaza stanja (DB 5.9)
        ReasonCode.TRANSITION_NOT_ALLOWED -> fixed("Ta promena nije moguća iz trenutnog stanja.")
        ReasonCode.GUARD_BATTERY_MISSING -> fixed("Prvo treba napraviti listu testova.")
        ReasonCode.GUARD_BASELINE_MISSING -> fixed("Nedostaje početna osnova: zaključaj testove ili unesi vrednosti.")
        ReasonCode.GUARD_ACTIVE_CYCLE_EXISTS -> fixed("Već postoji aktivan ciklus.")
        ReasonCode.GUARD_CYCLE_IN_PROGRESS -> fixed("Ciklus je u toku: prvo ga završi.")
        ReasonCode.GUARD_MACROCYCLE_NOT_READY -> fixed("Plan još nije spreman: potvrdi reviziju i prvi ciklus.")
        ReasonCode.GUARD_SKIP_REASON_MISSING -> fixed("Izaberi razlog preskakanja.")
        ReasonCode.GUARD_SESSION_CLOSED -> fixed("Trening je već zatvoren i ne može da se menja.")
        ReasonCode.GUARD_CONFIRMATION_MISSING -> fixed("Potrebna je tvoja potvrda.")
        ReasonCode.GUARD_CRITERIA_UNMET -> fixed("Uslovi za ovu promenu još nisu ispunjeni.")
        ReasonCode.GUARD_STALE_BASIS -> fixed("Stanje se promenilo od predloga: predlog se računa ponovo.")
        ReasonCode.GUARD_BATTERY_LOCKED -> fixed("Testovi su zaključani i ne mogu da se menjaju.")
    }
