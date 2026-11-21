package dev.trening.app.feature.backup

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimalan SAF provajder nad `cacheDir/saf-test` za instrumentovane testove izvoza (T053). Ponaša se kao pravi
 * (preimenuje zauzeto ime, proverava stablo), a "opozvanu dozvolu" glumi marker fajl [REVOKED_MARKER].
 */
class LocalTestDocumentsProvider : DocumentsProvider() {
    override fun onCreate(): Boolean = true

    private fun base(): File = File(requireNotNull(context).cacheDir, DIR).also { it.mkdirs() }

    private fun fileFor(documentId: String): File {
        checkAccess()
        val file = if (documentId == ROOT_ID) base() else File(base(), documentId)
        if (!file.exists()) throw FileNotFoundException("nema $documentId")
        return file
    }

    private fun idFor(file: File): String =
        if (file == base()) ROOT_ID else file.relativeTo(base()).path.replace(File.separatorChar, '/')

    private fun checkAccess() {
        if (File(requireNotNull(context).cacheDir, REVOKED_MARKER).exists()) {
            throw SecurityException("Permission Denial: dozvola je opozvana")
        }
    }

    override fun queryRoots(projection: Array<out String>?): Cursor =
        MatrixCursor(
            projection ?: arrayOf(Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE, Root.COLUMN_FLAGS),
        ).apply {
            newRow()
                .add(Root.COLUMN_ROOT_ID, ROOT_ID)
                .add(Root.COLUMN_DOCUMENT_ID, ROOT_ID)
                .add(Root.COLUMN_TITLE, "Test folder")
                .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE)
        }

    override fun queryDocument(
        documentId: String,
        projection: Array<out String>?,
    ): Cursor = MatrixCursor(projection ?: DOCUMENT_COLUMNS).also { include(it, fileFor(documentId)) }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val parent = fileFor(parentDocumentId)
        return MatrixCursor(projection ?: DOCUMENT_COLUMNS).also { cursor ->
            parent
                .listFiles()
                .orEmpty()
                .sortedBy { it.name }
                .forEach { include(cursor, it) }
        }
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor = ParcelFileDescriptor.open(fileFor(documentId), ParcelFileDescriptor.parseMode(mode))

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String,
    ): String {
        val parent = fileFor(parentDocumentId)
        var file = File(parent, displayName)
        var n = 1
        while (file.exists()) {
            val stem = displayName.substringBeforeLast('.')
            val extension = displayName.substringAfterLast('.', "")
            file = File(parent, "$stem ($n)" + if (extension.isEmpty()) "" else ".$extension")
            n++
        }
        if (!file.createNewFile()) throw FileNotFoundException("ne može da se napravi $displayName")
        return idFor(file)
    }

    override fun isChildDocument(
        parentDocumentId: String,
        documentId: String,
    ): Boolean =
        parentDocumentId == ROOT_ID || documentId == parentDocumentId || documentId.startsWith("$parentDocumentId/")

    private fun include(
        cursor: MatrixCursor,
        file: File,
    ) {
        cursor
            .newRow()
            .add(Document.COLUMN_DOCUMENT_ID, idFor(file))
            .add(Document.COLUMN_DISPLAY_NAME, if (file == base()) "Test folder" else file.name)
            .add(Document.COLUMN_SIZE, file.length())
            .add(
                Document.COLUMN_MIME_TYPE,
                if (file.isDirectory) Document.MIME_TYPE_DIR else "application/octet-stream",
            ).add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            .add(
                Document.COLUMN_FLAGS,
                if (file.isDirectory) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE,
            )
    }

    companion object {
        const val AUTHORITY = "dev.trening.app.test.documents"
        const val ROOT_ID = "root"
        const val DIR = "saf-test"
        const val REVOKED_MARKER = "saf-test.revoked"
        private val DOCUMENT_COLUMNS =
            arrayOf(
                Document.COLUMN_DOCUMENT_ID,
                Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_SIZE,
                Document.COLUMN_MIME_TYPE,
                Document.COLUMN_LAST_MODIFIED,
                Document.COLUMN_FLAGS,
            )
    }
}
