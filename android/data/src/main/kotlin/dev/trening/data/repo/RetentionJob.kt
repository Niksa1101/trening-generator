package dev.trening.data.repo

import android.database.sqlite.SQLiteException
import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import java.time.Duration
import java.time.Instant

/** Ishod [RetentionJob.pruneRevisions]: koliko je revizija očišćeno i koliko je redova dana obrisano. */
data class RetentionResult(
    val versionsPruned: Int,
    val daysDeleted: Int,
)

/** Šta nedeljno održavanje traži od baze; [RetentionJob] je produkcija, testovi daju lažnu. */
interface RetentionRunner {
    suspend fun pruneRevisions(
        now: Instant,
        retention: Duration = RetentionJob.RETENTION,
    ): RetentionResult

    /** `VACUUM` van transakcije; `false` kad baza ne može da ga izvrši sada. */
    fun vacuum(): Boolean
}

/**
 * Nedeljna retencija (DB 7.1, TECH 7.5): dani, blokovi i stavke odbijenih, isteklih i zastarelih revizija plana brišu
 * se 30 dana posle odluke; zaglavlje sa `inputs_json` ostaje (`pruned_at`) pa se plan može ponovo izračunati iz
 * ulaza i verzije engine-a. Potvrđene i otvorene revizije se ne diraju. Sve ide u jednoj transakciji.
 *
 * Vreme je ulaz (nema sata u ovom sloju); [vacuum] se zove tek kad je uređaj na punjaču.
 */
class RetentionJob(
    private val db: TreningDatabase,
) : RetentionRunner {
    override suspend fun pruneRevisions(
        now: Instant,
        retention: Duration,
    ): RetentionResult =
        db.withTransaction {
            val plan = db.planDao()
            val ids = plan.prunablePlanVersionIds(now.minus(retention))
            var days = 0
            for (id in ids) {
                days += plan.deleteDaysOfVersion(id)
                plan.deleteEmptyWeeksOfVersion(id)
                plan.markPlanVersionPruned(id, now)
            }
            RetentionResult(versionsPruned = ids.size, daysDeleted = days)
        }

    /** `VACUUM` van transakcije; `false` kad baza ne može da ga izvrši sada (ponavlja se sledeće nedelje). */
    override fun vacuum(): Boolean =
        try {
            db.openHelper.writableDatabase.execSQL("VACUUM")
            true
        } catch (_: SQLiteException) {
            false
        }

    companion object {
        /** Koliko dugo se čuvaju dani odbijene, istekle ili zastarele revizije (DB 7.1). */
        val RETENTION: Duration = Duration.ofDays(30)
    }
}
