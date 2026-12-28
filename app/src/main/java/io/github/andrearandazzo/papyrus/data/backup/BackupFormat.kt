package io.github.andrearandazzo.papyrus.data.backup

import io.github.andrearandazzo.papyrus.data.Attachment
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.Document
import io.github.andrearandazzo.papyrus.data.StarterCategories
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * The backup ZIP layout:
 * - `manifest.json`: categories and document details (see [toJson])
 * - `files/<fileName>`: each document's file, under its internal name
 *
 * Bump [VERSION] on incompatible changes; older apps then refuse newer backups instead of misreading them.
 */
object BackupFormat {
    const val VERSION = 1
    const val MANIFEST = "manifest.json"
    const val FILES_DIR = "files/"

    /**
     * [attachments] are by document id. Their list and the categories' parentId are fields older
     * versions of Papyrus don't know: they restore the documents and ignore them, so the format
     * number stays the same. Those versions put all categories side by side and join the ones with
     * the same name, so a sub-category's "name" is its whole path ("Bank › Cards") and the real one
     * is in "ownName".
     */
    fun toJson(
        categories: List<Category>,
        documents: List<Document>,
        createdAt: Long,
        attachments: Map<Long, List<Attachment>> = emptyMap(),
    ): String {
        val tree = CategoryTree(categories)
        return JSONObject()
            .put("app", "Papyrus")
            .put("format", VERSION)
            .put("createdAt", createdAt)
            .put(
                "categories",
                JSONArray(
                    categories.map {
                        JSONObject().put("id", it.id).put("name", tree.pathName(it.id)).put("ownName", it.name)
                            .put("icon", it.icon ?: JSONObject.NULL)
                            .put("starterKey", it.starterKey ?: JSONObject.NULL)
                            .put("parentId", it.parentId ?: JSONObject.NULL)
                    },
                ),
            )
            .put(
                "documents",
                JSONArray(
                    documents.map { document ->
                        JSONObject()
                            .put("title", document.title)
                            .put("file", document.fileName)
                            .put("mimeType", document.mimeType)
                            .put("sizeBytes", document.sizeBytes)
                            .put("importedAt", document.importedAt)
                            .put("categoryId", document.categoryId ?: JSONObject.NULL)
                            .put("note", document.note)
                            .put("expiresAt", document.expiresAt ?: JSONObject.NULL)
                            .put(
                                "attachments",
                                JSONArray(
                                    attachments[document.id].orEmpty().map { attachment ->
                                        JSONObject()
                                            .put("name", attachment.name)
                                            .put("file", attachment.fileName)
                                            .put("mimeType", attachment.mimeType)
                                            .put("sizeBytes", attachment.sizeBytes)
                                            .put("addedAt", attachment.addedAt)
                                    },
                                ),
                            )
                    },
                ),
            )
            .toString(2)
    }

    /** Throws [InvalidBackupException] if this isn't a backup this version can read. */
    fun parse(json: String): BackupManifest = try {
        val root = JSONObject(json)
        val format = root.getInt("format")
        if (format > VERSION) throw InvalidBackupException("Backup format $format is newer than $VERSION")

        val categories = root.getJSONArray("categories").objects().map {
            BackupCategory(
                id = it.getLong("id"),
                // Backups made before sub-categories existed only have "name".
                name = it.optString("ownName", it.getString("name")).trim(),
                // Missing in backups made before icons existed.
                icon = if (it.isNull("icon")) null else it.getString("icon"),
                starterKey = when {
                    // Older backups have no such field: recognize starters by their name instead.
                    !it.has("starterKey") -> StarterCategories.keyForName(it.getString("name"))
                    it.isNull("starterKey") -> null
                    else -> it.getString("starterKey")
                },
                // Missing in backups made before sub-categories existed.
                parentId = it.optLongOrNull("parentId"),
                placeKnown = it.has("parentId"),
            )
        }
        val categoryIds = categories.map { it.id }.toSet()
        val documents = root.getJSONArray("documents").objects().map {
            val file = safeFile(it.getString("file"))
            BackupDocument(
                title = it.getString("title"),
                file = file,
                mimeType = it.getString("mimeType"),
                sizeBytes = it.getLong("sizeBytes"),
                importedAt = it.getLong("importedAt"),
                categoryId = it.optLongOrNull("categoryId")?.takeIf { id -> id in categoryIds },
                note = it.optString("note", ""),
                expiresAt = it.optLongOrNull("expiresAt"),
                // Missing in backups made before attachments existed.
                attachments = it.optJSONArray("attachments")?.objects().orEmpty().map { a ->
                    BackupAttachment(
                        name = a.getString("name"),
                        file = safeFile(a.getString("file")),
                        mimeType = a.getString("mimeType"),
                        sizeBytes = a.getLong("sizeBytes"),
                        addedAt = a.getLong("addedAt"),
                    )
                },
            )
        }
        val allFiles = documents.flatMap { document -> listOf(document.file) + document.attachments.map { it.file } }
        if (allFiles.toSet().size != allFiles.size) {
            throw InvalidBackupException("Duplicate file names")
        }
        BackupManifest(categories, documents)
    } catch (e: JSONException) {
        throw InvalidBackupException("Unreadable manifest", e)
    }

    private val SAFE_FILE_NAME = Regex("[A-Za-z0-9._-]{1,200}")

    /** Only plain names we wrote ourselves; never paths. */
    private fun safeFile(name: String): String =
        name.takeIf(SAFE_FILE_NAME::matches) ?: throw InvalidBackupException("Bad file name")

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map { getJSONObject(it) }

    private fun JSONObject.optLongOrNull(key: String): Long? = if (isNull(key)) null else getLong(key)
}

data class BackupManifest(val categories: List<BackupCategory>, val documents: List<BackupDocument>)

data class BackupCategory(
    val id: Long,
    val name: String,
    val icon: String? = null,
    val starterKey: String? = null,
    /** Refers to another [BackupCategory.id]; null at the top level. */
    val parentId: Long? = null,
    /** False in backups made before sub-categories existed, which don't say where a category is. */
    val placeKnown: Boolean = true,
)

data class BackupDocument(
    val title: String,
    /** Name of the file inside the backup's `files/` folder. */
    val file: String,
    val mimeType: String,
    val sizeBytes: Long,
    val importedAt: Long,
    /** Refers to [BackupCategory.id], not to a category on this phone. */
    val categoryId: Long?,
    val note: String,
    val expiresAt: Long?,
    val attachments: List<BackupAttachment> = emptyList(),
)

data class BackupAttachment(
    val name: String,
    /** Name of the file inside the backup's `files/` folder. */
    val file: String,
    val mimeType: String,
    val sizeBytes: Long,
    val addedAt: Long,
)

class InvalidBackupException(message: String, cause: Throwable? = null) : Exception(message, cause)
