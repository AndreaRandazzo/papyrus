package io.github.andrearandazzo.papyrus.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Result of importing several files at once. [deletableOriginals] are the imported files whose
 * source lets Papyrus delete them (e.g. a file picked in Download), now that Papyrus has a copy.
 */
data class ImportResult(val imported: Int, val failed: Int, val deletableOriginals: List<Uri> = emptyList())

/**
 * Single owner of documents: keeps the stored files and the database rows in sync.
 */
class DocumentRepository(
    private val context: Context,
    private val dao: DocumentDao,
    private val attachments: AttachmentDao,
    private val texts: DocumentTextDao,
) {
    private val storageDir = File(context.filesDir, "documents").apply { mkdirs() }

    /** Readable-named copies handed to other apps; see [exportCopy]. Must match res/xml/file_paths.xml. */
    private val sharedDir = File(context.cacheDir, "shared")

    val documents: Flow<List<Document>> = dao.observeAll()

    fun observe(id: Long): Flow<Document?> = dao.observe(id)

    /** Every document, once (for work outside a screen, like expiry reminders). */
    suspend fun all(): List<Document> = dao.getAll()

    suspend fun update(document: Document) = dao.update(document)

    /** The stored file. Treat it as read-only. */
    fun fileOf(document: Document): File = File(storageDir, document.fileName)

    /** A new, uniquely named file in storage. Unique names mean two "scan.pdf" never clash. */
    fun newStorageFile(extension: String): File =
        File(storageDir, UUID.randomUUID().toString() + if (extension.isEmpty()) "" else ".$extension")

    /** The file's name as the app that provides it reports it, e.g. "Car insurance.pdf". */
    suspend fun displayName(uri: Uri): String = withContext(Dispatchers.IO) {
        try {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        } catch (e: Exception) {
            null // Some providers refuse queries; the file can usually still be read.
        } ?: "Document"
    }

    /**
     * Imports each file into [categoryId]. A file that can't be read is skipped and counted,
     * so one bad file doesn't stop the rest.
     */
    suspend fun importAll(uris: List<Uri>, categoryId: Long?): ImportResult {
        var failed = 0
        val deletable = mutableListOf<Uri>()
        for (uri in uris) {
            try {
                import(uri, categoryId)
                if (canDeleteOriginal(uri)) deletable += uri
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Import failed for $uri", e)
                failed++
            }
        }
        return ImportResult(imported = uris.size - failed, failed = failed, deletableOriginals = deletable)
    }

    /**
     * True if the file behind [uri] can be deleted by Papyrus: files picked with the system file
     * picker usually can; files shared from another app (e.g. WhatsApp) can't.
     */
    suspend fun canDeleteOriginal(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        if (!DocumentsContract.isDocumentUri(context, uri)) return@withContext false
        try {
            context.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_FLAGS), null, null, null)
                ?.use { cursor ->
                    cursor.moveToFirst() && cursor.getInt(0) and DocumentsContract.Document.FLAG_SUPPORTS_DELETE != 0
                } ?: false
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Deletes the original files of an import (see [ImportResult.deletableOriginals]); Papyrus keeps
     * its own copies. Returns how many were deleted; one that fails is skipped.
     */
    suspend fun deleteOriginals(uris: List<Uri>): Int = withContext(Dispatchers.IO) {
        uris.count { uri ->
            try {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            } catch (e: Exception) {
                Log.w(TAG, "Could not delete original $uri", e)
                false
            }
        }
    }

    /**
     * Copies the file behind [uri] into private storage and records it in [categoryId].
     * The copy means the document survives even if the original is deleted.
     */
    suspend fun import(
        uri: Uri,
        categoryId: Long?,
        /** null means the file's name. */
        title: String? = null,
        /** null means what the app that provides the file says. */
        mimeType: String? = null,
    ): Document = withContext(Dispatchers.IO) {
        val copy = copyIn(uri, mimeType)
        try {
            val document = Document(
                title = title ?: copy.name.substringBeforeLast('.').ifBlank { copy.name },
                fileName = copy.file.name,
                mimeType = copy.mimeType,
                sizeBytes = copy.size,
                importedAt = System.currentTimeMillis(),
                categoryId = categoryId,
            )
            document.copy(id = dao.insert(document))
        } catch (e: Throwable) {
            // Never leave an orphan file without its database row.
            copy.file.delete()
            throw e
        }
    }

    /** A file copied into storage from another app, before it's recorded. */
    private class Copy(val file: File, val name: String, val mimeType: String, val size: Long)

    private suspend fun copyIn(uri: Uri, knownType: String? = null): Copy = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = displayName(uri)
        val mimeType = knownType ?: resolver.getType(uri) ?: "application/octet-stream"
        val extension = displayName.substringAfterLast('.', missingDelimiterValue = "")
            .ifEmpty { MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType).orEmpty() }
        val target = newStorageFile(extension)
        try {
            val size = resolver.openInputStream(uri)?.use { input ->
                target.outputStream().use { output -> input.copyTo(output) }
            } ?: throw IOException("Cannot open $uri")
            Copy(target, displayName, mimeType, size)
        } catch (e: Throwable) {
            target.delete()
            throw e
        }
    }

    fun observeAttachments(documentId: Long): Flow<List<Attachment>> = attachments.observeFor(documentId)

    suspend fun attachmentsOf(documentId: Long): List<Attachment> = attachments.getFor(documentId)

    /** Attachment count per document id, for the Library. */
    val attachmentCounts: Flow<Map<Long, Int>> = attachments.observeCounts().map { rows -> rows.associate { it.documentId to it.count } }

    fun fileOf(attachment: Attachment): File = File(storageDir, attachment.fileName)

    /**
     * Copies [uris] into storage as attachments of [document]. Like [importAll], a file that can't
     * be read is skipped and counted. The document's text is read again, attachments included.
     */
    suspend fun addAttachments(document: Document, uris: List<Uri>): ImportResult {
        var failed = 0
        for (uri in uris) {
            try {
                val copy = copyIn(uri)
                try {
                    attachments.insert(
                        Attachment(
                            documentId = document.id,
                            name = copy.name,
                            fileName = copy.file.name,
                            mimeType = copy.mimeType,
                            sizeBytes = copy.size,
                            addedAt = System.currentTimeMillis(),
                        ),
                    )
                } catch (e: Throwable) {
                    copy.file.delete()
                    throw e
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Attachment failed for $uri", e)
                failed++
            }
        }
        if (failed < uris.size) texts.forget(document.id)
        return ImportResult(imported = uris.size - failed, failed = failed)
    }

    suspend fun removeAttachment(attachment: Attachment) = withContext(Dispatchers.IO) {
        attachments.delete(attachment)
        fileOf(attachment).delete()
        File(sharedDir, "a${attachment.id}").deleteRecursively()
        texts.forget(attachment.documentId)
    }

    /**
     * Replaces the document's own file with [uri] (e.g. a renewed ID card), keeping its title,
     * category, note, expiry and attachments. Returns the updated document.
     */
    suspend fun replaceFile(document: Document, uri: Uri): Document = withContext(Dispatchers.IO) {
        val copy = copyIn(uri)
        val updated = document.copy(fileName = copy.file.name, mimeType = copy.mimeType, sizeBytes = copy.size)
        try {
            dao.update(updated)
        } catch (e: Throwable) {
            copy.file.delete()
            throw e
        }
        fileOf(document).delete()
        File(sharedDir, document.id.toString()).deleteRecursively()
        texts.forget(document.id)
        updated
    }

    /**
     * Stores a file Papyrus made itself (e.g. a scanned PDF) as a new document. [source] is moved
     * into storage, so it's gone afterwards whether or not this succeeds.
     */
    suspend fun addFile(source: File, title: String, mimeType: String, categoryId: Long?): Document =
        withContext(Dispatchers.IO) {
            val target = newStorageFile(source.extension)
            try {
                source.copyTo(target)
                val document = Document(
                    title = title,
                    fileName = target.name,
                    mimeType = mimeType,
                    sizeBytes = target.length(),
                    importedAt = System.currentTimeMillis(),
                    categoryId = categoryId,
                )
                document.copy(id = dao.insert(document))
            } catch (e: Throwable) {
                // Never leave an orphan file without its database row.
                target.delete()
                throw e
            } finally {
                source.delete()
            }
        }

    /**
     * Copies the document to a cache file named after its title (e.g. "Car insurance.pdf"),
     * so apps it is opened or shared with show a readable name instead of the internal one.
     */
    suspend fun exportCopy(document: Document): File = withContext(Dispatchers.IO) {
        removeOldSharedCopies()
        val dir = File(sharedDir, document.id.toString())
        dir.deleteRecursively()
        dir.mkdirs()
        val extension = document.fileName.substringAfterLast('.', missingDelimiterValue = "")
        val name = safeFileName(document.title) + if (extension.isEmpty()) "" else ".$extension"
        fileOf(document).copyTo(File(dir, name))
    }

    /** Like [exportCopy], for an attachment: named as it was added, e.g. "Allegato B.pdf". */
    suspend fun exportCopy(attachment: Attachment): File = withContext(Dispatchers.IO) {
        removeOldSharedCopies()
        val dir = File(sharedDir, "a${attachment.id}")
        dir.deleteRecursively()
        dir.mkdirs()
        val extension = attachment.fileName.substringAfterLast('.', missingDelimiterValue = "")
        val base = safeFileName(attachment.name.substringBeforeLast('.').ifBlank { attachment.name })
        fileOf(attachment).copyTo(File(dir, base + if (extension.isEmpty()) "" else ".$extension"))
    }

    /** Removes the record first, then the files, so a failure never leaves a record without its file. */
    suspend fun delete(document: Document) = withContext(Dispatchers.IO) {
        val attached = attachments.getFor(document.id)
        dao.delete(document) // attachments' rows go with it
        attached.forEach { fileOf(it).delete() }
        fileOf(document).delete()
        File(sharedDir, document.id.toString()).deleteRecursively()
    }

    /**
     * Copies handed to other apps are only needed while that app reads them; an hour is plenty.
     * Cleaning up here means they never pile up, without needing a background job.
     */
    private fun removeOldSharedCopies() {
        val cutoff = System.currentTimeMillis() - SHARED_COPY_LIFETIME_MS
        sharedDir.listFiles()?.filter { it.lastModified() < cutoff }?.forEach { it.deleteRecursively() }
    }

    private fun safeFileName(title: String): String =
        title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_").trim().take(100).ifEmpty { "document" }

    private companion object {
        const val TAG = "DocumentRepository"
        const val SHARED_COPY_LIFETIME_MS = 60 * 60 * 1000L
    }
}
