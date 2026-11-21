package dev.trening.app.feature.podesavanja.export

import android.content.ContentResolver
import android.database.SQLException
import android.net.Uri
import android.provider.DocumentsContract
import dev.trening.app.time.AppClock
import dev.trening.data.backup.BackupPayload
import dev.trening.data.db.TreningDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.encodeToStream
import java.io.IOException
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Sve što ide u JSON izvoz; [tables] i [preferences] imaju isti oblik kao plaintext backup-a (DB 7.2). */
class JsonExportSnapshot(
    val installationId: String,
    val preferences: Map<String, JsonElement>,
    val tables: Map<String, List<Map<String, JsonPrimitive>>>,
)

/** Izvor sadržaja; `null` kad je aplikacija zaključana (baza nije otvorena). */
fun interface JsonExportSource {
    suspend fun read(): JsonExportSnapshot?
}

/** Odredište izvoza (SAF dokument koji je korisnik napravio pickerom). */
interface JsonExportDestination {
    @Throws(IOException::class)
    fun open(target: Uri): OutputStream

    /** Pokušaj da ukloni nepotpun fajl posle greške; nikad ne baca. */
    fun discard(target: Uri)
}

/** Zašto izvoz nije uspeo. Bez teksta greške i bez sadržaja: zdravstveni podaci se ne loguju ni ne prikazuju. */
enum class JsonExportFailure { LOCKED, READ_FAILED, WRITE_FAILED }

sealed interface JsonExportResult {
    data object Success : JsonExportResult

    data class Failure(
        val reason: JsonExportFailure,
    ) : JsonExportResult
}

/**
 * Nešifrovan izvoz svih tabela u čitljiv JSON (PRD F10, TECH 6.7). Isti sadržaj kao plaintext backup-a
 * ([BackupPayload]), ali bez šifrovanja i bez kontejnera. Poziva se tek posle potvrde upozorenja
 * ([JsonExportViewModel]); sadržaj se ne čita pre nego što korisnik izabere odredište.
 * Piše se tokom serijalizacije (stream), ne gradi se ceo tekst u memoriji.
 */
class ExportJsonUseCase(
    private val source: JsonExportSource,
    private val destination: JsonExportDestination,
    private val clock: AppClock,
    private val appVersion: String,
    private val engineVersion: String,
    private val schemaVersion: Int = TreningDatabase.VERSION,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    @OptIn(ExperimentalSerializationApi::class)
    suspend fun export(target: Uri): JsonExportResult =
        withContext(io) {
            try {
                val snapshot =
                    try {
                        source.read()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: SQLException) {
                        return@withContext discard(target, JsonExportFailure.READ_FAILED)
                    } catch (_: IllegalStateException) {
                        return@withContext discard(target, JsonExportFailure.READ_FAILED)
                    } ?: return@withContext discard(target, JsonExportFailure.LOCKED)
                val payload =
                    BackupPayload(
                        schemaVersion = schemaVersion,
                        appVersion = appVersion,
                        engineVersion = engineVersion,
                        createdAtEpochMs = clock.now().toEpochMilli(),
                        sourceInstallationId = snapshot.installationId,
                        preferences = snapshot.preferences,
                        tables = snapshot.tables,
                    )
                destination.open(target).buffered().use { out ->
                    PRETTY.encodeToStream(BackupPayload.serializer(), payload, out)
                }
                JsonExportResult.Success
            } catch (e: CancellationException) {
                destination.discard(target)
                if (!isActive) throw e
                JsonExportResult.Failure(JsonExportFailure.LOCKED)
            } catch (_: IOException) {
                discard(target, JsonExportFailure.WRITE_FAILED)
            } catch (_: SecurityException) {
                discard(target, JsonExportFailure.WRITE_FAILED)
            }
        }

    private fun discard(
        target: Uri,
        reason: JsonExportFailure,
    ): JsonExportResult.Failure {
        destination.discard(target)
        return JsonExportResult.Failure(reason)
    }

    private companion object {
        /** `encodeDefaults`: `format` i `format_version` imaju podrazumevane vrednosti, a moraju biti u fajlu. */
        val PRETTY =
            Json {
                prettyPrint = true
                encodeDefaults = true
            }
    }
}

/** Ime fajla `trening-podaci-YYYYMMDD-HHmm.json` (lokalno vreme telefona), predlog za picker. */
object JsonExportFileName {
    private val formatter: DateTimeFormatter = DateTimeFormatter.ofPattern("uuuuMMdd-HHmm", Locale.ROOT)

    fun generate(
        now: Instant,
        zone: ZoneId,
    ): String = "trening-podaci-" + formatter.format(now.atZone(zone)) + ".json"
}

/** SAF: piše kroz `ContentResolver`, a nepotpun dokument briše (`DocumentsContract.deleteDocument`). */
class SafJsonExportDestination(
    private val resolver: ContentResolver,
) : JsonExportDestination {
    override fun open(target: Uri): OutputStream =
        resolver.openOutputStream(target, "wt") ?: throw IOException("Dokument se ne može otvoriti")

    override fun discard(target: Uri) {
        try {
            DocumentsContract.deleteDocument(resolver, target)
        } catch (_: Exception) {
            // Najbolji pokušaj: provajder možda ne dozvoljava brisanje; korisnik fajl vidi i briše ručno.
        }
    }
}
