package io.github.andrearandazzo.papyrus.data

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Bump [version] whenever an entity changes, and add a migration so users keep their data.
 * Schemas of every version are kept in `app/schemas/`.
 */
@Database(
    entities = [Document::class, Category::class, DocumentText::class, Attachment::class],
    version = 7,
    autoMigrations = [
        // v2: categories table; category, note and expiry on documents.
        AutoMigration(from = 1, to = 2),
        // v3: optional icon on categories.
        AutoMigration(from = 2, to = 3),
        // v4: starter key on categories, so untouched starters follow the app's language.
        AutoMigration(from = 3, to = 4, spec = PapyrusDatabase.MarkStarterCategories::class),
        // v5: the text inside documents, for searching it. Existing documents get read afterwards.
        AutoMigration(from = 4, to = 5),
        // v6: several files per document (attachments).
        AutoMigration(from = 5, to = 6),
        // v7: see ADD_CATEGORY_PARENT.
    ],
)
abstract class PapyrusDatabase : RoomDatabase() {
    abstract fun documentDao(): DocumentDao
    abstract fun categoryDao(): CategoryDao
    abstract fun documentTextDao(): DocumentTextDao
    abstract fun attachmentDao(): AttachmentDao

    companion object {
        /**
         * v7: categories inside categories. Names become unique per parent, which the app checks
         * itself. Written by hand to only add a column: an automatic migration would rebuild the
         * whole table, which documents refer to.
         */
        val ADD_CATEGORY_PARENT = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `categories` ADD COLUMN `parentId` INTEGER")
                db.execSQL("DROP INDEX IF EXISTS `index_categories_name`")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_categories_parentId` ON `categories` (`parentId`)")
            }
        }
    }

    /**
     * Older versions stored starter categories as plain names. Marks the ones still named exactly
     * like a starter, in any shipped language, so they follow the language from now on. Changes
     * nothing else; running it again is harmless.
     */
    class MarkStarterCategories : AutoMigrationSpec {
        override fun onPostMigrate(db: SupportSQLiteDatabase) {
            for ((key, name) in StarterCategories.knownNames) {
                db.execSQL(
                    // At most one row per key: the unique-name index already prevents duplicates of
                    // one name, and the subquery skips a key another translation has already taken.
                    "UPDATE categories SET starterKey = ? WHERE starterKey IS NULL AND name = ? COLLATE NOCASE " +
                        "AND NOT EXISTS (SELECT 1 FROM categories WHERE starterKey = ?)",
                    arrayOf(key, name, key),
                )
            }
        }
    }
}
