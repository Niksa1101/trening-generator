package dev.trening.data.revision

import dev.trening.data.db.mapper.Basis
import dev.trening.engine.catalog.getExercise
import dev.trening.engine.model.EngineJson
import dev.trening.engine.model.EngineStorageJson
import dev.trening.engine.model.ExerciseFamily
import dev.trening.engine.model.GeneratedBlock
import dev.trening.engine.model.GeneratedDay
import dev.trening.engine.model.GeneratedItem
import dev.trening.engine.session.SessionBlock
import dev.trening.engine.session.SessionItem
import dev.trening.engine.session.statusSetCount
import kotlinx.serialization.Serializable
import java.time.LocalDate

// Sažetak razlike za ekran potvrde (DB 3.5 `plan_version.diff_summary_json`): "pre → posle" bez čitanja celog plana.
// Gradi se pri predlogu iz važećih dana i novih dana; ekran samo čita upisani JSON.

/** Serije jedne porodice vežbi u svim danima razlike. */
@Serializable
data class FamilyDiff(
    val family: ExerciseFamily,
    val before: Int,
    val after: Int,
)

/** Jedan dan koji se menja, dodaje ili uklanja (`titleBefore`/`titleAfter` = `null` kad dan ne postoji sa te strane). */
@Serializable
data class DayDiff(
    val date: String,
    val titleBefore: String? = null,
    val titleAfter: String? = null,
    val setsBefore: Int,
    val setsAfter: Int,
)

@Serializable
data class RevisionDiff(
    /** Prvi preračunati dan (ISO). */
    val from: String,
    val daysChanged: Int,
    val daysAdded: Int,
    val daysRemoved: Int,
    val setsBefore: Int,
    val setsAfter: Int,
    /** Samo porodice kojima se broj serija menja. */
    val families: List<FamilyDiff> = emptyList(),
    /** Samo dani koji se razlikuju, po datumu. */
    val days: List<DayDiff> = emptyList(),
    val endBefore: String? = null,
    val endAfter: String? = null,
    /** Argumenti za tekst razloga (`ReasonText.of`); nose ih predlagač i čuvaju se ovde, uz sažetak. */
    val reasonArgs: Map<String, String> = emptyMap(),
) {
    val isEmpty: Boolean get() = daysChanged + daysAdded + daysRemoved == 0 && endBefore == endAfter

    fun toJson(): String = EngineJson.encodeToString(serializer(), this)

    companion object {
        /** Prazan ili stariji zapis (`{}`) se čita kao "nema razlike" umesto da ruši ekran. */
        fun parse(json: String): RevisionDiff? =
            runCatching { EngineStorageJson.decodeFromString(serializer(), json) }.getOrNull()
    }
}

/** Računanje [RevisionDiff] iz dva spiska dana (čisto, bez baze). */
object RevisionDiffs {
    fun compute(
        from: LocalDate,
        before: List<GeneratedDay>,
        after: List<GeneratedDay>,
        endBefore: LocalDate?,
        endAfter: LocalDate?,
        reasonArgs: Map<String, String> = emptyMap(),
    ): RevisionDiff {
        val old = before.associateBy { it.date }
        val new = after.associateBy { it.date }
        val dates = (old.keys + new.keys).sorted()
        val changed =
            dates.mapNotNull { date ->
                val b = old[date]
                val a = new[date]
                if (b != null && a != null && b.shape() == a.shape()) {
                    null
                } else {
                    DayDiff(date, b?.title, a?.title, b?.setCount() ?: 0, a?.setCount() ?: 0)
                }
            }
        val familiesBefore = before.familySets()
        val familiesAfter = after.familySets()
        val families =
            (familiesBefore.keys + familiesAfter.keys)
                .sortedBy { it.ordinal }
                .map { FamilyDiff(it, familiesBefore[it] ?: 0, familiesAfter[it] ?: 0) }
                .filter { it.before != it.after }
        return RevisionDiff(
            from = from.toString(),
            daysChanged = changed.count { it.titleBefore != null && it.titleAfter != null },
            daysAdded = changed.count { it.titleBefore == null },
            daysRemoved = changed.count { it.titleAfter == null },
            setsBefore = before.sumOf { it.setCount() },
            setsAfter = after.sumOf { it.setCount() },
            families = families,
            days = changed,
            endBefore = endBefore?.toString(),
            endAfter = endAfter?.toString(),
            reasonArgs = reasonArgs,
        )
    }

    private data class ItemShape(
        val block: Int,
        val position: Int,
        val exercise: String,
        val sets: Int?,
        val reps: Int?,
        val scheme: List<Int>?,
        val durationSec: Int?,
        val pctBp: Int?,
    )

    private data class DayShape(
        val dayType: String,
        val title: String,
        val items: List<ItemShape>,
    )

    private fun GeneratedDay.shape(): DayShape =
        DayShape(
            dayType.code,
            title,
            blocks.flatMap { block ->
                block.items.map {
                    ItemShape(
                        block.position,
                        it.position,
                        it.exerciseCode.code,
                        block.sets,
                        it.reps,
                        it.repsScheme,
                        it.durationSec,
                        it.pct?.let(Basis::toBp),
                    )
                }
            },
        )

    private fun GeneratedBlock.session(): SessionBlock =
        SessionBlock(
            position = position,
            kind = kind,
            sets = sets,
            meta = meta,
            items = items.map(GeneratedItem::session),
        )

    private fun GeneratedDay.setCount(): Int =
        blocks.sumOf { block ->
            val sessionBlock = block.session()
            sessionBlock.items.sumOf { statusSetCount(sessionBlock, it, sessionBlock.items.size) }
        }

    private fun List<GeneratedDay>.familySets(): Map<ExerciseFamily, Int> {
        val totals = mutableMapOf<ExerciseFamily, Int>()
        for (day in this) {
            for (block in day.blocks) {
                val sessionBlock = block.session()
                for ((index, item) in block.items.withIndex()) {
                    val sets = statusSetCount(sessionBlock, sessionBlock.items[index], sessionBlock.items.size)
                    if (sets == 0) continue
                    val family = getExercise(item.exerciseCode).family
                    totals[family] = (totals[family] ?: 0) + sets
                }
            }
        }
        return totals
    }
}

private fun GeneratedItem.session(): SessionItem = SessionItem(position, reps, repsScheme, durationSec)
