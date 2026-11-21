package dev.trening.data.backup

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.engines.AESEngine
import org.bouncycastle.crypto.modes.GCMBlockCipher
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.KeyParameter
import java.io.InputStream
import java.io.OutputStream

/**
 * AES-256-GCM kao tok (Bouncy Castle, čista Java). JCA `Cipher` na Android-u (Conscrypt) i JVM-u čuva ceo
 * ulaz do `doFinal`, pa bi izvoz držao ceo fajl u memoriji; BC GCM šalje podatke odmah, uz konstantnu memoriju.
 * Format je standardni GCM (`ciphertext || tag`), isti kao [BackupCrypto.encrypt] i [BackupCrypto.decrypt].
 */
private const val TAG_BITS = BackupFormat.TAG_BYTES * 8
private const val CHUNK = 64 * 1024

private fun newCipher(
    forEncryption: Boolean,
    key: ByteArray,
    nonce: ByteArray,
    aad: ByteArray,
): GCMBlockCipher =
    GCMBlockCipher(AESEngine.newInstance()).also {
        it.init(forEncryption, AEADParameters(KeyParameter(key), TAG_BITS, nonce, aad))
    }

/** Šifruje sve što se upiše i na [finish] dodaje GCM tag. [sink] se ne zatvara. */
internal class GcmEncryptingOutputStream(
    private val sink: OutputStream,
    key: ByteArray,
    nonce: ByteArray,
    aad: ByteArray,
) : OutputStream() {
    private val cipher = newCipher(true, key, nonce, aad)
    private var finished = false

    override fun write(b: Int) {
        write(byteArrayOf(b.toByte()), 0, 1)
    }

    override fun write(
        b: ByteArray,
        off: Int,
        len: Int,
    ) {
        check(!finished) { "Tok je već završen" }
        var offset = off
        var remaining = len
        while (remaining > 0) {
            val n = minOf(remaining, CHUNK)
            val out = ByteArray(cipher.getUpdateOutputSize(n))
            val produced = cipher.processBytes(b, offset, n, out, 0)
            if (produced > 0) sink.write(out, 0, produced)
            offset += n
            remaining -= n
        }
    }

    /** Upisuje preostali ciphertext i tag. Posle toga tok više ne prima podatke. */
    fun finish() {
        if (finished) return
        finished = true
        val out = ByteArray(cipher.getOutputSize(0))
        val produced = cipher.doFinal(out, 0)
        sink.write(out, 0, produced)
    }

    /** Završava šifrovanje (ako već nije) i ne zatvara [sink]. */
    override fun close() {
        finish()
    }
}

/**
 * Dešifruje `ciphertext || tag` iz [source] u komadima. Plaintext se isporučuje pre provere tagova (GCM to
 * ne može drugačije u toku), pa pozivalac mora da pročita **do kraja** (EOF): tek tada se tag proverava i
 * bacanje [BackupException.WrongPasswordOrCorrupt] znači da ništa od pročitanog ne važi.
 */
internal class GcmDecryptingInputStream(
    private val source: InputStream,
    key: ByteArray,
    nonce: ByteArray,
    aad: ByteArray,
) : InputStream() {
    private val cipher = newCipher(false, key, nonce, aad)
    private val inBuffer = ByteArray(CHUNK)
    private var pending = ByteArray(0)
    private var pendingPos = 0
    private var finished = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xFF
    }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int {
        if (len == 0) return 0
        while (pendingPos >= pending.size) {
            if (finished) return -1
            fill()
        }
        val n = minOf(len, pending.size - pendingPos)
        pending.copyInto(b, off, pendingPos, pendingPos + n)
        pendingPos += n
        return n
    }

    private fun fill() {
        val n = source.read(inBuffer)
        if (n < 0) {
            finished = true
            val out = ByteArray(cipher.getOutputSize(0))
            val produced =
                try {
                    cipher.doFinal(out, 0)
                } catch (_: InvalidCipherTextException) {
                    throw BackupException.WrongPasswordOrCorrupt()
                }
            pending = out.copyOf(produced)
        } else {
            val out = ByteArray(cipher.getUpdateOutputSize(n))
            val produced = cipher.processBytes(inBuffer, 0, n, out, 0)
            pending = if (produced == out.size) out else out.copyOf(produced)
        }
        pendingPos = 0
    }

    /** Čita do kraja (poziva tag proveru) i odbacuje plaintext. */
    fun drain() {
        val sink = ByteArray(CHUNK)
        while (read(sink) >= 0) {
            // samo čitanje do EOF
        }
    }

    /** [source] pripada pozivaocu i ostaje otvoren. */
    override fun close() = Unit
}
