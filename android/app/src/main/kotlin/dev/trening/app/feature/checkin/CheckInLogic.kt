package dev.trening.app.feature.checkin

import dev.trening.data.repo.CheckInAnswers
import dev.trening.data.repo.CheckInSetup
import dev.trening.data.repo.PainAnswer
import dev.trening.data.repo.PainSpec
import dev.trening.engine.model.BodyRegion
import dev.trening.engine.model.FunctionLoss
import dev.trening.engine.model.PainLocation
import dev.trening.engine.model.SafetySymptom

// Čista logika forme provere spremnosti (T071): stanje odgovora, pretvaranje u unos za upis i pravila prikaza.
// Nema Compose-a ni baze, pa je pokrivena običnim testovima.

/** Jedno pitanje o bolu u formi: regija i lokacija. */
internal data class PainKey(
    val region: BodyRegion,
    val location: PainLocation,
)

internal enum class Missing { SLEEP, SLEEP_QUALITY, ENERGY, FATIGUE, STRESS, PAIN, SYMPTOMS }

/** Sati sna se biraju celim satima od [MIN_SLEEP_HOURS] do [MAX_SLEEP_HOURS], uz opciono "po pola sata". */
internal const val MIN_SLEEP_HOURS = 3
internal const val MAX_SLEEP_HOURS = 10
internal const val DEFAULT_HEART_RATE = 60
internal val HEART_RATE_RANGE = 30..220
private const val MINUTES_PER_HOUR = 60
private const val HALF_HOUR = 30

/** Ono što je korisnik do sada odgovorio. `null` skala je neodgovorena. */
internal data class CheckInDraft(
    val sleepHours: Int? = null,
    val sleepHalfHour: Boolean = false,
    val sleepQuality: Int? = null,
    val energy: Int? = null,
    val fatigue: Int? = null,
    val stress: Int? = null,
    val painOn: Boolean = false,
    val pain: Map<PainKey, Int> = emptyMap(),
    val symptomsOn: Boolean = false,
    val symptoms: Set<SafetySymptom> = emptySet(),
    val showMore: Boolean = false,
    val heartRateOn: Boolean = false,
    val heartRate: Int = DEFAULT_HEART_RATE,
    val unusualFatigue: Boolean = false,
    val functionLoss: FunctionLoss? = null,
)

internal fun PainSpec.key(): PainKey = PainKey(region, location)

internal fun CheckInDraft.sleepMin(): Int? =
    sleepHours?.let { it * MINUTES_PER_HOUR + if (sleepHalfHour) HALF_HOUR else 0 }

/** Bol koji se šalje: obavezne regije uvek, ostale samo kad je bol uključen. */
private fun CheckInDraft.activePain(setup: CheckInSetup): List<PainAnswer> =
    setup.pain
        .filter { it.required || painOn }
        .mapNotNull { spec -> pain[spec.key()]?.let { PainAnswer(spec.region, spec.location, it) } }

/** Signal problema: neki sistemski prag (san, energija, umor, stres), bol ili novi simptomi. Otvara prošireni upitnik. */
internal fun CheckInDraft.hasSignal(setup: CheckInSetup): Boolean {
    val rules = setup.rules
    val sleepHoursValue = sleepMin()?.let { it.toDouble() / MINUTES_PER_HOUR }
    return (sleepHoursValue != null && sleepHoursValue < rules.sleepHoursYellowBelow) ||
        (energy != null && energy <= rules.energyYellowAtMost) ||
        (fatigue != null && fatigue >= rules.fatigueYellowAtLeast) ||
        (stress != null && stress >= rules.stressYellowAtLeast) ||
        activePain(setup).any { it.score > 0 } ||
        (symptomsOn && symptoms.isNotEmpty())
}

internal fun CheckInDraft.missing(setup: CheckInSetup): List<Missing> =
    buildList {
        if (sleepHours == null) add(Missing.SLEEP)
        if (sleepQuality == null) add(Missing.SLEEP_QUALITY)
        if (energy == null) add(Missing.ENERGY)
        if (fatigue == null) add(Missing.FATIGUE)
        if (stress == null) add(Missing.STRESS)
        if (setup.pain.any { it.required && pain[it.key()] == null }) add(Missing.PAIN)
        if (symptomsOn && symptoms.isEmpty()) add(Missing.SYMPTOMS)
    }

/** Unos za upis. Proširena pitanja i puls ulaze samo kad su prikazana, pa skriveno stanje nikad ne utiče na ocenu. */
internal fun CheckInDraft.toAnswers(setup: CheckInSetup): CheckInAnswers {
    val extended = hasSignal(setup)
    return CheckInAnswers(
        sleepMin = sleepMin(),
        sleepQuality = sleepQuality,
        energy = energy,
        fatigue = fatigue,
        stress = stress,
        pain = activePain(setup),
        symptoms = if (symptomsOn) symptoms.sortedBy { it.ordinal } else emptyList(),
        morningHrBpm = heartRate.takeIf { heartRateOn },
        unusualFatigue = extended && unusualFatigue,
        functionLoss = functionLoss.takeIf { extended },
    )
}

/** Popunjava formu iz već sačuvane provere (izmena odgovora). */
internal fun CheckInAnswers.toDraft(setup: CheckInSetup): CheckInDraft {
    val hours = sleepMin?.let { (it / MINUTES_PER_HOUR).coerceIn(MIN_SLEEP_HOURS, MAX_SLEEP_HOURS) }
    val half = sleepMin?.let { it % MINUTES_PER_HOUR >= HALF_HOUR } == true
    val painMap = pain.associate { PainKey(it.region, it.location) to it.score }
    val optionalPain = setup.pain.filter { !it.required }.any { (painMap[it.key()] ?: 0) > 0 }
    return CheckInDraft(
        sleepHours = hours,
        sleepHalfHour = half,
        sleepQuality = sleepQuality,
        energy = energy,
        fatigue = fatigue,
        stress = stress,
        painOn = optionalPain,
        pain = painMap,
        symptomsOn = symptoms.isNotEmpty(),
        symptoms = symptoms.toSet(),
        showMore = morningHrBpm != null,
        heartRateOn = morningHrBpm != null,
        heartRate = (morningHrBpm ?: DEFAULT_HEART_RATE).coerceIn(HEART_RATE_RANGE),
        unusualFatigue = unusualFatigue,
        functionLoss = functionLoss,
    )
}
