package dev.trening.data.backup

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.time.Instant
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * `.tgbak` kontejner (D99, TECH 7.1):
 * `"TGBK" | format u8 | headerLen u16 BE | header JSON (AAD) | ciphertext | GCM tag 16 B`.
 *
 * Plaintext je gzip JSON-a [BackupPayload]. Čista JVM logika nad nizovima bajtova: čitanje i pisanje
 * fajlova (SAF) i baze rade T053 / T061. Lozinka se ne čuva ni ne loguje.
 */
object BackupContainer {
    private const val FIXED_PREFIX = 4 + 1 + 2

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    /**
     * Pravi `.tgbak`. Svaki poziv ima nov nasumičan salt (16 B) i nonce (12 B), pa dva izvoza istog
     * payload-a daju različite fajlove. Header se izvodi iz [payload] (isti `schema_version`).
     */
    fun write(
        payload: BackupPayload,
        password: String,
        kdf: KdfParams = KdfParams.PRODUCTION,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(payload.format == BackupFormat.PAYLOAD_FORMAT_ID) { "Nepoznat format payload-a" }
        require(payload.formatVersion == BackupFormat.CURRENT_FORMAT) { "Nepodržan format_version" }
        require(payload.schemaVersion >= 1) { "schema_version mora biti >= 1" }
        return assemble(payload, password, kdf, random, headerSchemaVersion = payload.schemaVersion)
    }

    /**
     * Čita samo header, bez lozinke (pregled pre unosa lozinke, PRD F12.7). Baca [BackupException.NewerFormat],
     * [BackupException.NewerSchema] ili [BackupException.WrongPasswordOrCorrupt] (struktura). Header je
     * ovde još neautentifikovan; autentifikuje ga tek [read].
     */
    fun readHeader(
        bytes: ByteArray,
        supportedSchemaVersion: Int,
    ): BackupHeader = parseHeader(bytes, supportedSchemaVersion).header

    /**
     * Dešifruje i vraća payload. Redosled: format i šema iz header-a (bez dešifrovanja), KDF + GCM,
     * gunzip, provere payload-a (`format_version`, poklapanje šeme).
     *
     * @param supportedSchemaVersion najviša šema koju ova verzija aplikacije razume (Room verzija, T061)
     */
    fun read(
        bytes: ByteArray,
        password: String,
        supportedSchemaVersion: Int,
    ): BackupPayload {
        val parsed = parseHeader(bytes, supportedSchemaVersion)
        val header = parsed.header
        val salt = decode64(header.kdf.salt)
        val nonce = decode64(header.cipher.nonce)
        val aad = bytes.copyOfRange(FIXED_PREFIX, parsed.bodyOffset)
        val passwordBytes = BackupPasswordPolicy.toKeyBytes(password)
        val key =
            try {
                BackupCrypto.deriveKey(passwordBytes, salt, header.kdf.params)
            } catch (_: OutOfMemoryError) {
                // Uređaj ne može da izdvoji memoriju koju fajl traži (D114): isto kao oštećen fajl.
                throw BackupException.WrongPasswordOrCorrupt()
            } finally {
                passwordBytes.fill(0)
            }
        val compressed =
            try {
                BackupCrypto.decrypt(key, nonce, aad, bytes, parsed.bodyOffset, bytes.size - parsed.bodyOffset)
            } finally {
                key.fill(0)
            }
        val payload = decodePayload(gunzip(compressed))
        if (payload.format != BackupFormat.PAYLOAD_FORMAT_ID) throw BackupException.WrongPasswordOrCorrupt()
        if (payload.formatVersion > BackupFormat.CURRENT_FORMAT) {
            throw BackupException.NewerFormat(payload.formatVersion, BackupFormat.CURRENT_FORMAT)
        }
        if (payload.formatVersion < 1) throw BackupException.WrongPasswordOrCorrupt()
        if (payload.schemaVersion != header.schemaVersion) {
            throw BackupException.HeaderMismatch(header.schemaVersion, payload.schemaVersion)
        }
        return payload
    }

    /** Bez provera payload-a; testovi preko njega prave i neispravne kombinacije (npr. neslaganje šeme). */
    internal fun assemble(
        payload: BackupPayload,
        password: String,
        kdf: KdfParams,
        random: SecureRandom,
        headerSchemaVersion: Int,
    ): ByteArray {
        require(kdf.isReadable) { "KDF parametri van dozvoljenog opsega" }
        val salt = ByteArray(BackupFormat.SALT_BYTES).also(random::nextBytes)
        val nonce = ByteArray(BackupFormat.NONCE_BYTES).also(random::nextBytes)
        val header =
            BackupHeader(
                format = BackupFormat.CURRENT_FORMAT,
                createdAt = Instant.ofEpochMilli(payload.createdAtEpochMs).toString(),
                appVersion = payload.appVersion,
                schemaVersion = headerSchemaVersion,
                engineVersion = payload.engineVersion,
                kdf =
                    BackupHeader.KdfHeader(
                        alg = BackupFormat.KDF_ALG,
                        m = kdf.memoryKiB,
                        t = kdf.iterations,
                        p = kdf.parallelism,
                        salt = encode64(salt),
                    ),
                cipher = BackupHeader.CipherHeader(alg = BackupFormat.CIPHER_ALG, nonce = encode64(nonce)),
            )
        val headerBytes = json.encodeToString(BackupHeader.serializer(), header).toByteArray(Charsets.UTF_8)
        require(headerBytes.size <= BackupFormat.MAX_HEADER_BYTES) { "Header je predugačak" }

        val passwordBytes = BackupPasswordPolicy.toKeyBytes(password)
        val key =
            try {
                BackupCrypto.deriveKey(passwordBytes, salt, kdf)
            } finally {
                passwordBytes.fill(0)
            }
        val sealed =
            try {
                BackupCrypto.encrypt(key, nonce, headerBytes, gzip(encodePayload(payload)))
            } finally {
                key.fill(0)
            }

        val out = ByteBuffer.allocate(FIXED_PREFIX + headerBytes.size + sealed.size)
        out.put(BackupFormat.MAGIC)
        out.put(BackupFormat.CURRENT_FORMAT.toByte())
        out.putShort(headerBytes.size.toShort())
        out.put(headerBytes)
        out.put(sealed)
        return out.array()
    }

    private class ParsedHeader(
        val header: BackupHeader,
        val bodyOffset: Int,
    )

    private fun parseHeader(
        bytes: ByteArray,
        supportedSchemaVersion: Int,
    ): ParsedHeader {
        if (bytes.size < FIXED_PREFIX + BackupFormat.TAG_BYTES) throw BackupException.WrongPasswordOrCorrupt()
        for (i in BackupFormat.MAGIC.indices) {
            if (bytes[i] != BackupFormat.MAGIC[i]) throw BackupException.WrongPasswordOrCorrupt()
        }
        val formatByte = bytes[4].toInt() and 0xFF
        if (formatByte > BackupFormat.CURRENT_FORMAT) {
            throw BackupException.NewerFormat(formatByte, BackupFormat.CURRENT_FORMAT)
        }
        if (formatByte < 1) throw BackupException.WrongPasswordOrCorrupt()

        val headerLength = ((bytes[5].toInt() and 0xFF) shl 8) or (bytes[6].toInt() and 0xFF)
        val bodyOffset = FIXED_PREFIX + headerLength
        if (bodyOffset + BackupFormat.TAG_BYTES > bytes.size) throw BackupException.WrongPasswordOrCorrupt()

        val header =
            try {
                json.decodeFromString(
                    BackupHeader.serializer(),
                    String(bytes, FIXED_PREFIX, headerLength, Charsets.UTF_8),
                )
            } catch (_: SerializationException) {
                throw BackupException.WrongPasswordOrCorrupt()
            } catch (_: IllegalArgumentException) {
                throw BackupException.WrongPasswordOrCorrupt()
            }

        if (header.format != formatByte) throw BackupException.WrongPasswordOrCorrupt()
        if (header.schemaVersion > supportedSchemaVersion) {
            throw BackupException.NewerSchema(header.schemaVersion, supportedSchemaVersion)
        }
        if (header.schemaVersion < 1) throw BackupException.WrongPasswordOrCorrupt()
        validateAlgorithms(header)
        return ParsedHeader(header, bodyOffset)
    }

    private fun validateAlgorithms(header: BackupHeader) {
        val valid =
            header.kdf.alg == BackupFormat.KDF_ALG &&
                header.cipher.alg == BackupFormat.CIPHER_ALG &&
                header.kdf.params.isReadable &&
                decode64(header.kdf.salt).size == BackupFormat.SALT_BYTES &&
                decode64(header.cipher.nonce).size == BackupFormat.NONCE_BYTES
        if (!valid) throw BackupException.WrongPasswordOrCorrupt()
    }

    private fun encodePayload(payload: BackupPayload): ByteArray =
        json.encodeToString(BackupPayload.serializer(), payload).toByteArray(Charsets.UTF_8)

    private fun decodePayload(plaintext: ByteArray): BackupPayload =
        try {
            json.decodeFromString(BackupPayload.serializer(), String(plaintext, Charsets.UTF_8))
        } catch (_: SerializationException) {
            throw BackupException.WrongPasswordOrCorrupt()
        } catch (_: IllegalArgumentException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }

    private fun gzip(data: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(data) }
        return out.toByteArray()
    }

    private fun gunzip(data: ByteArray): ByteArray =
        try {
            GZIPInputStream(ByteArrayInputStream(data)).use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    total += n
                    if (total > BackupFormat.MAX_PLAINTEXT_BYTES) throw BackupException.WrongPasswordOrCorrupt()
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } catch (_: IOException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }

    private fun encode64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)

    /** Neispravan base64 u header-u je oštećenje, ne poseban slučaj. */
    private fun decode64(text: String): ByteArray =
        try {
            Base64.getDecoder().decode(text)
        } catch (_: IllegalArgumentException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }
}
