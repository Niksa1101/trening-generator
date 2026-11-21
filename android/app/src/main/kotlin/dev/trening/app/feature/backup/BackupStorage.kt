package dev.trening.app.feature.backup

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** Gde ide backup (TECH 7.3). Adrese su tekst (`Uri.toString()`), da bi use case bio proverljiv bez Androida. */
sealed interface BackupDestination {
    /** Folder mod: svaki backup je **novi** datiran fajl u folderu (`ACTION_OPEN_DOCUMENT_TREE` adresa). */
    data class Folder(
        val treeUri: String,
    ) : BackupDestination

    /** Fajl po fajl i ručni izvoz: jedan prazan dokument koji je UI dobio od `ACTION_CREATE_DOCUMENT`. */
    data class Document(
        val uri: String,
    ) : BackupDestination
}

/** Fajl na odredištu: [name] je pravo ime koje je provajder dao (može se razlikovati od traženog). */
data class StoredBackupFile(
    val uri: String,
    val name: String,
    /** `null` kad provajder ne javlja veličinu. */
    val sizeBytes: Long?,
)

/**
 * Pristup odredištu backupa (SAF). Nijedna operacija ne prepisuje ni briše postojeći fajl (PRD F12.4):
 * [createFile] pravi samo nov fajl, a brisanja nema. Greške su standardni izuzeci (`SecurityException` =
 * opozvana dozvola, `FileNotFoundException` ili `IllegalArgumentException` = nedostupno, `IOException` = upis);
 * [BackupIoErrors] ih prevodi u razlog.
 */
interface BackupStorage {
    /** Imena fajlova u folderu, da novo ime ne bude već zauzeto ([dev.trening.data.backup.BackupFileName]). */
    fun listNames(folder: String): Set<String>

    /** Pravi nov, prazan fajl sa traženim imenom (provajder ga može preimenovati ako je zauzeto). */
    fun createFile(
        folder: String,
        name: String,
    ): StoredBackupFile

    /** Ime i veličina postojećeg dokumenta (provera da je prazan pre upisa). */
    fun inspect(document: String): StoredBackupFile

    fun openOutput(uri: String): OutputStream

    fun openInput(uri: String): InputStream
}

/** SAF implementacija: `DocumentsContract` nad `ContentResolver`-om. Proverava se instrumentovano (lokalni folder). */
class SafBackupStorage(
    private val resolver: ContentResolver,
) : BackupStorage {
    override fun listNames(folder: String): Set<String> {
        val tree = Uri.parse(folder)
        val children =
            DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val cursor =
            resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?: throw FileNotFoundException("Provajder ne odgovara")
        return cursor.use {
            buildSet {
                while (it.moveToNext()) it.getString(0)?.let(::add)
            }
        }
    }

    override fun createFile(
        folder: String,
        name: String,
    ): StoredBackupFile {
        val tree = Uri.parse(folder)
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created =
            DocumentsContract.createDocument(resolver, parent, MIME_TYPE, name)
                ?: throw FileNotFoundException("Fajl nije napravljen")
        return runCatching {
            inspect(
                created.toString(),
            )
        }.getOrDefault(StoredBackupFile(created.toString(), name, null))
    }

    override fun inspect(document: String): StoredBackupFile {
        val uri = Uri.parse(document)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_SIZE)
        val cursor =
            resolver.query(uri, columns, null, null, null) ?: throw FileNotFoundException("Dokument ne postoji")
        return cursor.use {
            if (!it.moveToFirst()) throw FileNotFoundException("Dokument ne postoji")
            val displayName = it.getString(0) ?: throw FileNotFoundException("Dokument nema ime")
            StoredBackupFile(document, displayName, if (it.isNull(1)) null else it.getLong(1))
        }
    }

    override fun openOutput(uri: String): OutputStream {
        val descriptor =
            resolver.openFileDescriptor(Uri.parse(uri), "w") ?: throw FileNotFoundException("Dokument se ne otvara")
        return SyncingOutputStream(descriptor)
    }

    override fun openInput(uri: String): InputStream =
        resolver.openInputStream(Uri.parse(uri)) ?: throw FileNotFoundException("Dokument se ne otvara")

    /** Pre zatvaranja traži `fsync` (best-effort: provajderi preko cevi ga ne podržavaju). */
    private class SyncingOutputStream(
        descriptor: ParcelFileDescriptor,
    ) : ParcelFileDescriptor.AutoCloseOutputStream(descriptor) {
        override fun close() {
            try {
                flush()
                fd.sync()
            } catch (_: IOException) {
                // npr. SyncFailedException za cev; verifikacija posle upisa hvata stvarne greške
            }
            super.close()
        }
    }

    private companion object {
        const val MIME_TYPE = "application/octet-stream"
    }
}
