package dev.trening.data.backup

import dev.trening.engine.model.EngineStorageJson
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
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
 * Plaintext je gzip JSON-a [BackupPayload]. Čista JVM logika: otvaranje fajlova (SAF) i čitanje baze rade
 * T053 / T061. Pisanje i provera ([writeTo], [verify]) rade kao tok, bez celog fajla u memoriji (D114, D177);
 * [write] i [read] rade nad nizom bajtova. Lozinka se ne čuva ni ne loguje.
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
        val out = ByteArrayOutputStream()
        writeTo(out, payload, password, kdf, random)
        return out.toByteArray()
    }

    /**
     * Isto što i [write], ali upisuje kao tok u [out] (JSON → gzip → AES-GCM → [out], komadi od 64 KiB), pa se
     * fajl nikad ne drži ceo u memoriji. Ključ se izvodi pre prvog bajta (Argon2id traje sekundu ili više), pa
     * pozivalac poziva ovo van glavne niti. [out] se **ne zatvara**; pozivalac ga zatvara (i po potrebi `fsync`)
     * posle povratka.
     */
    fun writeTo(
        out: OutputStream,
        payload: BackupPayload,
        password: String,
        kdf: KdfParams = KdfParams.PRODUCTION,
        random: SecureRandom = SecureRandom(),
    ) {
        require(payload.format == BackupFormat.PAYLOAD_FORMAT_ID) { "Nepoznat format payload-a" }
        require(payload.formatVersion == BackupFormat.CURRENT_FORMAT) { "Nepodržan format_version" }
        require(payload.schemaVersion >= 1) { "schema_version mora biti >= 1" }
        assembleTo(out, payload, password, kdf, random, headerSchemaVersion = payload.schemaVersion)
    }

    /**
     * Proverava već upisan fajl iz [input] (npr. ponovo otvoren SAF dokument): header i GCM tag, a zatim i da je
     * gzip ispravan do kraja. Radi kao tok, bez čuvanja fajla. Zahteva lozinku jer tag zavisi od ključa; Argon2id
     * se izvodi iznova (nezavisna provera, ne koristi ključ iz upisa). Vraća header; greške su [BackupException].
     * [input] se ne zatvara.
     */
    fun verify(
        input: InputStream,
        password: String,
        supportedSchemaVersion: Int,
    ): BackupHeader {
        val opened = openDecrypting(input, password, supportedSchemaVersion)
        try {
            GZIPInputStream(opened.decrypting).use { gunzip -> LimitedInputStream(gunzip).drain() }
            // gzip se završava pre kraja toka (trailer); tek čitanje do EOF proverava GCM tag.
            opened.decrypting.drain()
        } catch (_: IOException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }
        return opened.header
    }

    /**
     * Čita header iz toka, bez lozinke i bez čitanja tela (pregled pre unosa lozinke, PRD F12.7). Isti ishodi kao
     * [readHeader] nad nizom bajtova. [input] se ne zatvara. Header je ovde još neautentifikovan.
     */
    fun readHeader(
        input: InputStream,
        supportedSchemaVersion: Int,
    ): BackupHeader {
        val fixed = readFully(input, FIXED_PREFIX)
        val headerBytes = readFully(input, headerLengthOf(fixed))
        return decodeHeader(fixed, headerBytes, supportedSchemaVersion)
    }

    /**
     * Dešifruje i dekodira payload iz toka, bez kopije celog fajla ni celog plaintext-a u memoriji (D114, restore
     * T061): GCM, gunzip i JSON se čitaju redom ([EngineStorageJson], D121), a u memoriji ostaje samo rezultat.
     * Plaintext stiže pre provere GCM taga, pa se payload vraća **tek posle** čitanja do kraja toka (tag, gzip
     * trailer). Redosled provera isti kao u [read]; greške su [BackupException]. [input] se ne zatvara.
     */
    @OptIn(ExperimentalSerializationApi::class)
    fun readFrom(
        input: InputStream,
        password: String,
        supportedSchemaVersion: Int,
    ): BackupPayload {
        val opened = openDecrypting(input, password, supportedSchemaVersion)
        val payload =
            try {
                val decoded =
                    GZIPInputStream(opened.decrypting).use { gunzip ->
                        val limited = LimitedInputStream(gunzip)
                        EngineStorageJson.decodeFromStream(BackupPayload.serializer(), limited).also {
                            limited.drain()
                        }
                    }
                opened.decrypting.drain()
                decoded
            } catch (_: IOException) {
                throw BackupException.WrongPasswordOrCorrupt()
            } catch (_: SerializationException) {
                throw BackupException.WrongPasswordOrCorrupt()
            } catch (_: IllegalArgumentException) {
                throw BackupException.WrongPasswordOrCorrupt()
            }
        checkPayload(payload, opened.header)
        return payload
    }

    private class Opened(
        val header: BackupHeader,
        val decrypting: GcmDecryptingInputStream,
    )

    /** Header, KDF i GCM tok za telo; zajedničko za [verify] i [readFrom]. */
    private fun openDecrypting(
        input: InputStream,
        password: String,
        supportedSchemaVersion: Int,
    ): Opened {
        val fixed = readFully(input, FIXED_PREFIX)
        val headerLength = headerLengthOf(fixed)
        val headerBytes = readFully(input, headerLength)
        val header = decodeHeader(fixed, headerBytes, supportedSchemaVersion)
        val salt = decode64(header.kdf.salt)
        val nonce = decode64(header.cipher.nonce)
        val passwordBytes = BackupPasswordPolicy.toKeyBytes(password)
        val key =
            try {
                BackupCrypto.deriveKey(passwordBytes, salt, header.kdf.params)
            } catch (_: OutOfMemoryError) {
                throw BackupException.WrongPasswordOrCorrupt()
            } finally {
                passwordBytes.fill(0)
            }
        val decrypting =
            try {
                GcmDecryptingInputStream(input, key, nonce, headerBytes)
            } finally {
                key.fill(0)
            }
        return Opened(header, decrypting)
    }

    /** Raspakovani tok sa gornjom granicom ([BackupFormat.MAX_PLAINTEXT_BYTES], zaštita od gzip bombe). */
    private class LimitedInputStream(
        private val source: InputStream,
    ) : InputStream() {
        private var total = 0L

        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
        }

        override fun read(
            b: ByteArray,
            off: Int,
            len: Int,
        ): Int {
            val n = source.read(b, off, len)
            if (n > 0) {
                total += n
                if (total > BackupFormat.MAX_PLAINTEXT_BYTES) throw BackupException.WrongPasswordOrCorrupt()
            }
            return n
        }

        fun drain() {
            val buffer = ByteArray(8 * 1024)
            while (read(buffer) >= 0) {
                // samo čitanje do EOF (gzip CRC i dužina)
            }
        }

        /** Zatvaranje pripada pozivaocu: [source] zatvara `use` iznad. */
        override fun close() = Unit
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
        checkPayload(payload, header)
        return payload
    }

    private fun checkPayload(
        payload: BackupPayload,
        header: BackupHeader,
    ) {
        if (payload.format != BackupFormat.PAYLOAD_FORMAT_ID) throw BackupException.WrongPasswordOrCorrupt()
        if (payload.formatVersion > BackupFormat.CURRENT_FORMAT) {
            throw BackupException.NewerFormat(payload.formatVersion, BackupFormat.CURRENT_FORMAT)
        }
        if (payload.formatVersion < 1) throw BackupException.WrongPasswordOrCorrupt()
        if (payload.schemaVersion != header.schemaVersion) {
            throw BackupException.HeaderMismatch(header.schemaVersion, payload.schemaVersion)
        }
    }

    /** Bez provera payload-a; testovi preko njega prave i neispravne kombinacije (npr. neslaganje šeme). */
    internal fun assemble(
        payload: BackupPayload,
        password: String,
        kdf: KdfParams,
        random: SecureRandom,
        headerSchemaVersion: Int,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        assembleTo(out, payload, password, kdf, random, headerSchemaVersion)
        return out.toByteArray()
    }

    private fun assembleTo(
        out: OutputStream,
        payload: BackupPayload,
        password: String,
        kdf: KdfParams,
        random: SecureRandom,
        headerSchemaVersion: Int,
    ) {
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
        val encrypting =
            try {
                GcmEncryptingOutputStream(out, key, nonce, headerBytes)
            } finally {
                key.fill(0)
            }

        val prefix = ByteBuffer.allocate(FIXED_PREFIX)
        prefix.put(BackupFormat.MAGIC)
        prefix.put(BackupFormat.CURRENT_FORMAT.toByte())
        prefix.putShort(headerBytes.size.toShort())
        out.write(prefix.array())
        out.write(headerBytes)

        val gzip = GZIPOutputStream(encrypting)
        val writer = gzip.bufferedWriter(Charsets.UTF_8)
        writePayloadJson(writer, payload)
        writer.flush()
        gzip.finish()
        encrypting.finish()
        out.flush()
    }

    /**
     * Isti JSON koji bi napravio `Json.encodeToString(BackupPayload)`, ali red po red: `tables` je najveći deo,
     * pa se nikad ne gradi kao jedan tekst. Ključevi su u redosledu polja klase; `*_json` vrednosti su stringovi
     * pa ostaju bajt-identične (escaping radi `JsonPrimitive`).
     */
    private fun writePayloadJson(
        writer: Appendable,
        payload: BackupPayload,
    ) {
        fun key(name: String) = writer.append(JsonPrimitive(name).toString()).append(':')

        writer.append('{')
        key("format").append(JsonPrimitive(payload.format).toString()).append(',')
        key("format_version").append(payload.formatVersion.toString()).append(',')
        key("schema_version").append(payload.schemaVersion.toString()).append(',')
        key("app_version").append(JsonPrimitive(payload.appVersion).toString()).append(',')
        key("engine_version").append(JsonPrimitive(payload.engineVersion).toString()).append(',')
        key("created_at").append(payload.createdAtEpochMs.toString()).append(',')
        key("source_installation_id").append(JsonPrimitive(payload.sourceInstallationId).toString()).append(',')
        key("preferences").append(JsonObject(payload.preferences).toString()).append(',')
        key("tables").append('{')
        var firstTable = true
        for ((table, rows) in payload.tables) {
            if (!firstTable) writer.append(',')
            firstTable = false
            key(table).append('[')
            var firstRow = true
            for (row in rows) {
                if (!firstRow) writer.append(',')
                firstRow = false
                writer.append(JsonObject(row).toString())
            }
            writer.append(']')
        }
        writer.append("}}")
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
        val fixed = bytes.copyOfRange(0, FIXED_PREFIX)
        val headerLength = headerLengthOf(fixed)
        val bodyOffset = FIXED_PREFIX + headerLength
        if (bodyOffset + BackupFormat.TAG_BYTES > bytes.size) throw BackupException.WrongPasswordOrCorrupt()
        val header =
            decodeHeader(fixed, bytes.copyOfRange(FIXED_PREFIX, bodyOffset), supportedSchemaVersion)
        return ParsedHeader(header, bodyOffset)
    }

    /** Proverava magic i bajt `format` iz prvih [FIXED_PREFIX] bajtova i vraća dužinu header-a. */
    private fun headerLengthOf(fixed: ByteArray): Int {
        for (i in BackupFormat.MAGIC.indices) {
            if (fixed[i] != BackupFormat.MAGIC[i]) throw BackupException.WrongPasswordOrCorrupt()
        }
        val formatByte = fixed[4].toInt() and 0xFF
        if (formatByte > BackupFormat.CURRENT_FORMAT) {
            throw BackupException.NewerFormat(formatByte, BackupFormat.CURRENT_FORMAT)
        }
        if (formatByte < 1) throw BackupException.WrongPasswordOrCorrupt()
        return ((fixed[5].toInt() and 0xFF) shl 8) or (fixed[6].toInt() and 0xFF)
    }

    private fun decodeHeader(
        fixed: ByteArray,
        headerBytes: ByteArray,
        supportedSchemaVersion: Int,
    ): BackupHeader {
        val formatByte = fixed[4].toInt() and 0xFF
        val header =
            try {
                json.decodeFromString(BackupHeader.serializer(), String(headerBytes, Charsets.UTF_8))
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
        return header
    }

    /** Čita tačno [length] bajtova; kraći ulaz je oštećen fajl. */
    private fun readFully(
        input: InputStream,
        length: Int,
    ): ByteArray {
        val out = ByteArray(length)
        var read = 0
        try {
            while (read < length) {
                val n = input.read(out, read, length - read)
                if (n < 0) throw BackupException.WrongPasswordOrCorrupt()
                read += n
            }
        } catch (_: IOException) {
            throw BackupException.WrongPasswordOrCorrupt()
        }
        return out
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

    private fun decodePayload(plaintext: ByteArray): BackupPayload =
        try {
            json.decodeFromString(BackupPayload.serializer(), String(plaintext, Charsets.UTF_8))
        } catch (_: SerializationException) {
            throw BackupException.WrongPasswordOrCorrupt()
        } catch (_: IllegalArgumentException) {
            throw BackupException.WrongPasswordOrCorrupt()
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
