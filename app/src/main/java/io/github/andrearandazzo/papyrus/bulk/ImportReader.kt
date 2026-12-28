package io.github.andrearandazzo.papyrus.bulk

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import io.github.andrearandazzo.papyrus.data.DocumentKind
import io.github.andrearandazzo.papyrus.data.DocumentRepository
import java.io.InputStream
import java.security.MessageDigest
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** What's in the chosen folder. [unreadable] sub-folders couldn't be opened. */
class FolderContents(val folders: List<ImportFolder>, val files: List<ImportFile>, val unreadable: Int)

/** Lists the files to import and finds the duplicates. Only reads: nothing is copied or changed. */
class ImportReader(private val context: Context, private val documents: DocumentRepository) {
    private val resolver = context.contentResolver

    private class Entry(val id: String, val name: String, val type: String, val size: Long, val flags: Int)

    /** The folder the user chose, with everything below it. Hidden files and folders are ignored. */
    suspend fun readFolder(tree: Uri, onProgress: (files: Int, folders: Int) -> Unit): FolderContents = withContext(Dispatchers.IO) {
        val folders = mutableListOf<ImportFolder>()
        val files = mutableListOf<ImportFile>()
        val seen = mutableSetOf<String>()
        var unreadable = 0

        suspend fun read(documentId: String, name: String, parentId: Int?) {
            coroutineContext.ensureActive()
            if (!seen.add(documentId)) return
            val folder = ImportFolder(folders.size, name, parentId).also { folders += it }
            val entries = try {
                childrenOf(tree, documentId)
            } catch (e: Exception) {
                Log.w(TAG, "Cannot read a folder", e)
                unreadable++
                return
            }
            val (inside, own) = entries.filter { !it.name.startsWith(".") }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .partition { it.type == Document.MIME_TYPE_DIR }
            own.forEach { entry ->
                files += ImportFile(
                    id = files.size,
                    uri = DocumentsContract.buildDocumentUriUsingTree(tree, entry.id).toString(),
                    name = entry.name,
                    mimeType = typeOf(entry.name, entry.type),
                    sizeBytes = entry.size,
                    folderId = folder.id,
                    canDelete = entry.flags and Document.FLAG_SUPPORTS_DELETE != 0,
                )
            }
            onProgress(files.size, folders.size)
            inside.forEach { read(it.id, it.name, folder.id) }
        }

        read(DocumentsContract.getTreeDocumentId(tree), folderName(tree), null)
        FolderContents(folders, files, unreadable)
    }

    /** The display name of a folder chosen with the system picker. */
    suspend fun folderName(tree: Uri): String = withContext(Dispatchers.IO) {
        val id = DocumentsContract.getTreeDocumentId(tree)
        try {
            resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, id), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        } catch (e: Exception) {
            null
        } ?: id.substringAfterLast('/').substringAfterLast(':')
    }

    /** Files picked one by one, or shared from another app. */
    suspend fun readFiles(uris: List<Uri>, onProgress: (files: Int, folders: Int) -> Unit): List<ImportFile> = withContext(Dispatchers.IO) {
        uris.distinct().mapIndexed { i, uri ->
            coroutineContext.ensureActive()
            val name = documents.displayName(uri)
            val size = try {
                resolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
                    ?.use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else null }
            } catch (e: Exception) {
                null
            }
            ImportFile(
                id = i,
                uri = uri.toString(),
                name = name,
                mimeType = typeOf(name, resolver.getType(uri)),
                sizeBytes = size ?: 0,
                canDelete = documents.canDeleteOriginal(uri),
            ).also { onProgress(i + 1, 0) }
        }
    }

    /**
     * Marks the files that are already in Papyrus and gives files that could be equal to each other
     * their content's hash. Only files with the same size as another are read, so it's quick.
     */
    suspend fun findDuplicates(files: List<ImportFile>, onProgress: (done: Int, total: Int) -> Unit): List<ImportFile> = withContext(Dispatchers.IO) {
        val library = documents.all().groupBy { it.sizeBytes }
        val libraryHashes = HashMap<Long, String?>()
        var done = 0
        var total = files.count { it.supported && it.sizeBytes <= 0 }

        suspend fun read(file: ImportFile): ImportFile {
            coroutineContext.ensureActive()
            val (hash, size) = hash { resolver.openInputStream(Uri.parse(file.uri)) } ?: (null to file.sizeBytes)
            onProgress(++done, total)
            return file.copy(contentHash = hash, sizeBytes = size)
        }

        // Some apps don't say a file's size: reading it is the only way to know. Once they're all
        // known, only files as big as another one can be equal to it.
        val sized = files.map { if (it.supported && it.sizeBytes <= 0) read(it) else it }
        val sizes = sized.filter { it.supported }.groupingBy { it.sizeBytes }.eachCount()
        fun couldBeEqual(file: ImportFile) = file.supported && (file.sizeBytes in library || sizes.getValue(file.sizeBytes) > 1)
        total += sized.count { it.contentHash == null && it.sizeBytes > 0 && couldBeEqual(it) }

        sized.map { file ->
            if (!couldBeEqual(file)) return@map file
            val known = if (file.contentHash == null && file.sizeBytes > 0) read(file) else file
            val same = known.contentHash?.let { hash ->
                library[known.sizeBytes]?.firstOrNull { document ->
                    libraryHashes.getOrPut(document.id) { hash { documents.fileOf(document).inputStream() }?.first } == hash
                }
            }
            known.copy(inLibrary = same?.title)
        }
    }

    private suspend fun hash(open: () -> InputStream?): Pair<String, Long>? = try {
        open()?.use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(64 * 1024)
            var size = 0L
            while (true) {
                coroutineContext.ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
                size += read
            }
            digest.digest().joinToString("") { "%02x".format(it) } to size
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // The import will try it again and report it if it still can't be read.
        Log.w(TAG, "Cannot read a file to compare it", e)
        null
    }

    private fun childrenOf(tree: Uri, documentId: String): List<Entry> {
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE, Document.COLUMN_FLAGS,
        )
        val cursor = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, documentId), columns, null, null, null)
            ?: throw java.io.IOException("No answer")
        return cursor.use {
            buildList {
                while (it.moveToNext()) {
                    val name = it.getString(1) ?: continue
                    add(Entry(it.getString(0), name, it.getString(2).orEmpty(), if (it.isNull(3)) 0 else it.getLong(3), it.getInt(4)))
                }
            }
        }
    }

    /** What the providing app says, unless it doesn't know: then from the file's extension. */
    private fun typeOf(name: String, reported: String?): String {
        if (reported != null && DocumentKind.of(reported) != DocumentKind.OTHER) return reported
        val extension = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: reported?.ifEmpty { null } ?: "application/octet-stream"
    }

    private companion object {
        const val TAG = "ImportReader"
    }
}
