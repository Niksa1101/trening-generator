package dev.trening.data.repo

import androidx.room.withTransaction
import dev.trening.data.db.TreningDatabase
import dev.trening.data.db.entity.WizardDraftEntity
import dev.trening.engine.model.WizardStep
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.util.UUID

/**
 * Autosave wizarda (PRD F13.1, DB 3.1 `wizard_draft`): jedan red, korak + JSON odgovora. Svaki upis je jedna
 * transakcija; `version` raste pri svakoj izmeni (DB 1.9). `completion_key` i `started_at` se postave pri prvom
 * upisu i ostaju do kraja wizarda (T075 ih koristi za idempotentan zavrsetak). Sadrzaj JSON-a je stvar ekrana
 * (`feature/wizard/WizardPayload`), repozitorijum ga ne tumaci.
 */
class WizardDraftRepository(
    private val database: TreningDatabase,
    private val now: () -> Instant,
    private val newCompletionKey: () -> String = { UUID.randomUUID().toString() },
) {
    private val profile = database.profileDao()

    suspend fun load(): WizardDraftEntity? = profile.wizardDraft()

    fun observe(): Flow<WizardDraftEntity?> = profile.observeWizardDraft()

    /**
     * Upisuje korak i odgovore. Nov nacrt dobija `completion_key`; postojeci zadrzava kljuc, `macrocycle_id` i
     * `started_at`. Vraca sacuvan red.
     */
    suspend fun save(
        step: WizardStep,
        payloadJson: String,
    ): WizardDraftEntity =
        database.withTransaction {
            val at = now()
            val existing = profile.wizardDraft()
            if (existing?.macrocycleId != null) return@withTransaction existing
            if (existing == null) {
                check(database.macrocycleDao().activeMacrocycle() == null) { "Podešavanje je već završeno" }
                val created =
                    WizardDraftEntity(
                        step = step,
                        payloadJson = payloadJson,
                        completionKey = newCompletionKey(),
                        startedAt = at,
                        updatedAt = at,
                    )
                profile.insertWizardDraft(created)
                created
            } else {
                val stale = profile.bumpWizardDraftVersion(existing.version, at)
                check(stale == 1) { "Nacrt wizarda je izmenjen u medjuvremenu" }
                val updated =
                    existing.copy(
                        step = step,
                        payloadJson = payloadJson,
                        updatedAt = at,
                        version = existing.version + 1,
                    )
                profile.updateWizardDraft(updated)
                updated
            }
        }
}
