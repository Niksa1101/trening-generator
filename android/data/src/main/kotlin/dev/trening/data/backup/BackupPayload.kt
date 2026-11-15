package dev.trening.data.backup

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Red tabele: ime kolone → sirova vrednost (INTEGER, REAL, TEXT ili `JsonNull`). `*_json` kolone su
 * stringovi (ne ugnježden JSON), pa ostaju bajt-identične (DB 7.2).
 */
typealias BackupRow = Map<String, JsonPrimitive>

/** Plaintext backup-a (posle gunzip-a), DB 7.2 i D99. Čita i piše ga T053 / T061. */
@Serializable
data class BackupPayload(
    val format: String = BackupFormat.PAYLOAD_FORMAT_ID,
    @SerialName("format_version") val formatVersion: Int = BackupFormat.CURRENT_FORMAT,
    @SerialName("schema_version") val schemaVersion: Int,
    /** `"<versionName> (<versionCode>)"`. */
    @SerialName("app_version") val appVersion: String,
    @SerialName("engine_version") val engineVersion: String,
    /** Epoch ms; header `createdAt` se izvodi iz njega. */
    @SerialName("created_at") val createdAtEpochMs: Long,
    @SerialName("source_installation_id") val sourceInstallationId: String,
    /** Ne-tajni DataStore ključevi (zvuk, vibracija, timeout, podsetnici). */
    val preferences: Map<String, JsonElement>,
    /** Tabele u redosledu iz DB 7.2 (roditelji pre dece); redovi po `id`. */
    val tables: Map<String, List<BackupRow>>,
)
