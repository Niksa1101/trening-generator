package dev.trening.app.format

import dev.trening.engine.model.DayType
import dev.trening.engine.model.WizardStep
import dev.trening.engine.model.fromCode
import dev.trening.engine.today.BACKUP_OVERDUE_DAYS
import dev.trening.engine.today.BannerKind
import dev.trening.engine.today.NextAction
import dev.trening.engine.today.NextActionArgs
import dev.trening.engine.today.NextActionKind
import java.time.LocalDate

// Tekst "jednog sledeceg koraka" na Danas (D101, PRD F13.1): naslov, kratko objasnjenje i tekst dugmeta.
// Engine vraca `NextActionKind` + argumente (`NextActionArgs`), recenice su ovde.

/** Tekst glavne akcije: `detail` je opcion, `cta` je tekst glavnog dugmeta (uvek prisutan). */
data class ActionText(
    val title: String,
    val detail: String?,
    val cta: String,
)

/** Tekst banera iznad glavne akcije; `cta` je opciono dugme. */
data class BannerText(
    val message: String,
    val cta: String?,
)

object NextActionText {
    @Suppress("CyclomaticComplexMethod", "LongMethod")
    fun of(action: NextAction): ActionText {
        val args = action.args
        val dayType = args[NextActionArgs.DAY_TYPE]?.let { fromCode<DayType>(it) }
        return when (action.kind) {
            NextActionKind.SAFETY_INSTRUCTIONS ->
                ActionText(
                    title = "Prekini i pročitaj uputstva",
                    detail = "Prijavio si znak koji traži oprez. Ne treniraj dok ne pročitaš šta da radiš.",
                    cta = "Pročitaj uputstva",
                )
            NextActionKind.ASSESSMENT_REQUIRED ->
                ActionText(
                    title = "Potrebna je procena",
                    detail = "Pre nastavka odgovori na nekoliko pitanja o povredi ili ciklusu.",
                    cta = "Počni procenu",
                )
            NextActionKind.CONTINUE_SETUP ->
                ActionText(
                    title = "Nastavi podešavanje",
                    detail = setupDetail(args[NextActionArgs.STEP]),
                    cta = "Nastavi",
                )
            NextActionKind.CONTINUE_SESSION ->
                ActionText(title = "Nastavi trening", detail = "Trening je u toku.", cta = "Nastavi trening")
            NextActionKind.CONFIRM_PROPOSAL ->
                ActionText(
                    title = "Potvrdi predlog",
                    detail = proposalLabel(args[NextActionArgs.PROPOSAL_KIND]),
                    cta = "Pogledaj predlog",
                )
            NextActionKind.MORNING_PAIN_LOG ->
                ActionText(
                    title = "Upiši jutarnji bol",
                    detail = morningDates(args[NextActionArgs.DATES]),
                    cta = "Upiši bol",
                )
            NextActionKind.READINESS_CHECK ->
                ActionText(
                    title = "Proveri stanje pre ${if (dayType == DayType.TEST) "testova" else "treninga"}",
                    detail = "Nekoliko kratkih pitanja o spavanju, umoru i bolu.",
                    cta = "Proveri stanje",
                )
            NextActionKind.TEST ->
                if (args[NextActionArgs.MODE] == NextActionArgs.MODE_TEST_REVIEW) {
                    ActionText(
                        title = "Pregledaj rezultate test nedelje",
                        detail = "Proveri unose pre nego što ih zaključaš i napraviš plan.",
                        cta = "Pregledaj rezultate",
                    )
                } else {
                    ActionText(
                        title = "Danas su testovi",
                        detail = "Uradi ih redom, uz pauze između.",
                        cta = "Počni testove",
                    )
                }
            NextActionKind.START_SESSION ->
                ActionText(
                    title = "Počni trening" + trainingSuffix(dayType),
                    detail = "Provera stanja je urađena.",
                    cta = "Počni trening",
                )
            NextActionKind.POST_WORKOUT ->
                ActionText(
                    title = "Upiši kako je prošlo",
                    detail = "Kratak unos posle treninga: napor i bol.",
                    cta = "Upiši",
                )
            NextActionKind.RETEST_OR_EVALUATION -> retestOrEvaluation(args[NextActionArgs.MODE])
            NextActionKind.REST ->
                ActionText(
                    title = "Danas je odmor",
                    detail = nextTraining(args[NextActionArgs.NEXT_TRAINING]),
                    cta = "Pogledaj plan",
                )
        }
    }

    fun banner(kind: BannerKind): BannerText =
        when (kind) {
            BannerKind.BACKUP_FAILED -> BannerText("Backup nije uspeo. Pokušaj ponovo.", "Napravi backup")
            BannerKind.BACKUP_OVERDUE ->
                BannerText("Nisi pravio backup duže od $BACKUP_OVERDUE_DAYS dana.", "Napravi backup")
            BannerKind.ELBOW_WARNING ->
                BannerText("Upozorenje za lakat: pogledaj savet pre treninga.", "Pogledaj savet")
            BannerKind.PLAN_CHANGED -> BannerText("Plan za danas je promenjen.", "Pogledaj izmene")
        }

    fun banners(action: NextAction): List<BannerText> = action.banners.map(::banner)

    private fun retestOrEvaluation(mode: String?): ActionText =
        when (mode) {
            NextActionArgs.MODE_BRIDGE ->
                ActionText(
                    title = "Prelazna faza je za proveru",
                    detail = "Proveri spremnost i bazu za početak treninga.",
                    cta = "Ponovo proceni",
                )
            NextActionArgs.MODE_RETEST ->
                ActionText(
                    title = "Vreme je za retest",
                    detail = "Ciklus je gotov: proveri da li si napredovao.",
                    cta = "Počni retest",
                )
            else ->
                ActionText(
                    title = "Kraj ciklusa: pregled",
                    detail = "Pogledaj rezultate i izaberi sledeći korak.",
                    cta = "Pogledaj rezultate",
                )
        }

    private fun trainingSuffix(dayType: DayType?): String =
        if (dayType == null || dayType == DayType.TEST) "" else ": ${Labels.dayType(dayType).lowercase()}"

    private fun setupDetail(step: String?): String? =
        step?.let { fromCode<WizardStep>(it) }?.let { "Sledeći korak: ${stepLabel(it)}." }

    private fun stepLabel(step: WizardStep): String =
        when (step) {
            WizardStep.GOALS -> "ciljevi"
            WizardStep.PRIORITIES -> "prioriteti"
            WizardStep.STATE -> "trenutno stanje"
            WizardStep.TOLERATED -> "tolerisan volumen"
            WizardStep.EQUIPMENT -> "oprema"
            WizardStep.MUSCLES -> "mišićne grupe"
            WizardStep.SCHEDULE -> "raspored"
            WizardStep.HORIZON -> "horizont plana"
            WizardStep.PROPOSAL -> "predlog plana"
            WizardStep.BACKUP -> "backup"
        }

    private fun proposalLabel(kind: String?): String? =
        when (kind) {
            "plan_version" -> "Predlog izmene plana."
            "training_max_revision" -> "Predlog promene TM-a."
            "phase_decision" -> "Predlog promene faze lakta."
            "recovery_phase" -> "Predlog faze oporavka."
            "accessory_progress" -> "Predlog napredovanja dodatne vežbe."
            "macrocycle_revision" -> "Predlog izmene dugoročnog plana."
            else -> null
        }

    private fun parseDate(text: String): LocalDate? = runCatching { LocalDate.parse(text.trim()) }.getOrNull()

    private fun morningDates(dates: String?): String? {
        val parsed = dates?.split(',')?.mapNotNull(::parseDate).orEmpty()
        if (parsed.isEmpty()) return null
        return "Nedostaje unos za: ${parsed.joinToString(", ") { DateFormat.format(it, DateStyle.SHORT) }}."
    }

    private fun nextTraining(date: String?): String {
        val parsed = date?.let(::parseDate) ?: return "Nema zakazanog treninga."
        return "Sledeći trening: ${DateFormat.format(parsed, DateStyle.SHORT)}."
    }
}
