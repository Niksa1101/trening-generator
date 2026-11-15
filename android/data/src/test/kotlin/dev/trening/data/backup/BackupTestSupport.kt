package dev.trening.data.backup

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.security.SecureRandom

/** Brzi Argon2 parametri za testove (produkcioni 64 MiB x 3 se proverava posebno). */
internal val FAST_KDF = KdfParams(memoryKiB = 64, iterations = 1, parallelism = 1)

internal const val TEST_PASSWORD = "tačna konjska baterija"
internal const val TEST_SCHEMA = 1

/** Sadržaj sa `*_json` stringovima koji moraju ostati bajt-identični (razmaci, escape-ovi, unicode). */
internal fun samplePayload(schemaVersion: Int = TEST_SCHEMA): BackupPayload =
    BackupPayload(
        schemaVersion = schemaVersion,
        appVersion = "0.1.0 (1)",
        engineVersion = "2.0.0",
        createdAtEpochMs = 1_763_100_000_000L,
        sourceInstallationId = "11111111-2222-3333-4444-555555555555",
        preferences =
            mapOf(
                "sound_enabled" to JsonPrimitive(true),
                "lock_timeout_min" to JsonPrimitive(5),
                "reminders" to buildJsonObject { put("checkin", "20:30") },
            ),
        tables =
            linkedMapOf(
                "training_profile" to
                    listOf(
                        linkedMapOf(
                            "id" to JsonPrimitive(1),
                            "schedule_json" to JsonPrimitive("{ \"mon\": [\"upper\"],\n  \"tue\":\t\"legs\" }  "),
                            "note" to JsonPrimitive("šđčćž \\ \" \u0000 💪"),
                            "weight_kg" to JsonPrimitive(82.5),
                            "big" to JsonPrimitive(9_007_199_254_740_993L),
                            "empty" to JsonPrimitive(""),
                            "missing" to JsonNull,
                        ),
                    ),
                "set_log" to emptyList(),
            ),
    )

internal fun payloadWithString(value: String): BackupPayload =
    samplePayload().copy(
        tables = mapOf("t" to listOf(mapOf("id" to JsonPrimitive(1), "x_json" to JsonPrimitive(value)))),
    )

internal fun export(
    payload: BackupPayload = samplePayload(),
    password: String = TEST_PASSWORD,
): ByteArray = BackupContainer.write(payload, password, FAST_KDF, SecureRandom())

internal fun assertThrowsBackup(block: () -> Unit): BackupException =
    try {
        block()
        throw AssertionError("Očekivana BackupException, a nije bačena")
    } catch (e: BackupException) {
        e
    }
