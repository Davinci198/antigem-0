package com.example.gemini.data.files

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import com.example.gemini.data.local.LocalEnvironmentManager
import java.io.File
import java.io.FileNotFoundException

/**
 * AntiGem's home folder in Android's own file picker.
 *
 * Other apps reach it only through the system picker (the provider requires `MANAGE_DOCUMENTS`), and
 * only while the component is enabled — the Settings screen keeps it off by default. Read-only on
 * purpose: a picker that can write into the environment's home is a much larger promise than "let me
 * look at my files", and the app's own file screens already cover writing.
 */
class HomeDocumentsProvider : DocumentsProvider() {

    private companion object {
        const val ROOT_ID = "home"
        const val ROOT_TITLE = "AntiGem home"
    }

    private fun home(context: Context): File = LocalEnvironmentManager.getHomeDir(context)

    /** A document id is its path relative to the home folder; the root is "". */
    private fun resolve(context: Context, documentId: String): File? {
        val root = runCatching { home(context).canonicalFile }.getOrNull() ?: return null
        val file = runCatching { File(root, documentId).canonicalFile }.getOrNull() ?: return null
        return file.takeIf { it.path == root.path || it.path.startsWith(root.path + File.separator) }
    }

    private fun idOf(context: Context, file: File): String {
        val root = runCatching { home(context).canonicalFile }.getOrNull() ?: return ""
        val path = runCatching { file.canonicalPath }.getOrDefault(file.path)
        return if (path == root.path) "" else path.removePrefix(root.path).trimStart(File.separatorChar)
    }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val context = context ?: return MatrixCursor(ROOT_COLUMNS)
        // The picker passes its own projection; a cursor missing a requested column makes the
        // provider "inaccessible" to the system. Answer exactly what was asked, extra columns only
        // when nothing was asked (the framework's own probe).
        val columns = projection?.toList()?.toTypedArray() ?: ROOT_COLUMNS
        val cursor = MatrixCursor(columns)
        val root = home(context)
        val values = mapOf<String, Any?>(
            Root.COLUMN_ROOT_ID to ROOT_ID,
            Root.COLUMN_DOCUMENT_ID to "",
            Root.COLUMN_TITLE to ROOT_TITLE,
            Root.COLUMN_FLAGS to (Root.FLAG_LOCAL_ONLY or Root.FLAG_SUPPORTS_IS_CHILD),
            Root.COLUMN_ICON to context.applicationInfo.icon,
            Root.COLUMN_AVAILABLE_BYTES to root.usableSpace,
        )
        cursor.addRow(columns.map { values[it] })
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val context = context ?: throw FileNotFoundException()
        val file = resolve(context, documentId) ?: throw FileNotFoundException(documentId)
        val columns = projection?.toList()?.toTypedArray() ?: DEFAULT_COLUMNS
        val cursor = MatrixCursor(columns)
        cursor.addRow(row(context, file, columns))
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val context = context ?: throw FileNotFoundException()
        val parent = resolve(context, parentDocumentId) ?: throw FileNotFoundException(parentDocumentId)
        val columns = projection?.toList()?.toTypedArray() ?: DEFAULT_COLUMNS
        val cursor = MatrixCursor(columns)
        parent.listFiles().orEmpty()
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
            .forEach { child -> cursor.addRow(row(context, child, columns)) }
        return cursor
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val context = context ?: return false
        val parent = resolve(context, parentDocumentId) ?: return false
        val child = resolve(context, documentId) ?: return false
        return child.path == parent.path || child.path.startsWith(parent.path + File.separator)
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val context = context ?: throw FileNotFoundException()
        val file = resolve(context, documentId) ?: throw FileNotFoundException(documentId)
        if (file.isDirectory) throw FileNotFoundException("$documentId is a folder")
        val access = ParcelFileDescriptor.parseMode(mode)
        if (access != ParcelFileDescriptor.MODE_READ_ONLY) throw FileNotFoundException("read-only provider")
        return ParcelFileDescriptor.open(file, access)
    }

    private fun row(context: Context, file: File, columns: Array<String>): Array<Any?> {
        val isDir = file.isDirectory
        val values = mapOf<String, Any?>(
            Document.COLUMN_DOCUMENT_ID to idOf(context, file),
            Document.COLUMN_DISPLAY_NAME to file.name,
            Document.COLUMN_MIME_TYPE to if (isDir) Document.MIME_TYPE_DIR else mimeOf(file),
            Document.COLUMN_SIZE to if (isDir) 0L else file.length(),
            Document.COLUMN_LAST_MODIFIED to file.lastModified(),
            Document.COLUMN_FLAGS to 0,
        )
        return columns.map { values[it] }.toTypedArray()
    }

    private fun mimeOf(file: File): String =
        android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"

    private val ROOT_COLUMNS = arrayOf(
        Root.COLUMN_ROOT_ID,
        Root.COLUMN_DOCUMENT_ID,
        Root.COLUMN_TITLE,
        Root.COLUMN_FLAGS,
        Root.COLUMN_ICON,
        Root.COLUMN_AVAILABLE_BYTES,
    )

    private val DEFAULT_COLUMNS = arrayOf(
        Document.COLUMN_DOCUMENT_ID,
        Document.COLUMN_DISPLAY_NAME,
        Document.COLUMN_MIME_TYPE,
        Document.COLUMN_SIZE,
        Document.COLUMN_LAST_MODIFIED,
        Document.COLUMN_FLAGS,
    )
}
