package io.github.andrearandazzo.papyrus.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CategoryDao {
    @Query("SELECT * FROM categories ORDER BY name")
    fun observeAll(): Flow<List<Category>>

    @Query("SELECT * FROM categories")
    suspend fun getAll(): List<Category>

    @Insert
    suspend fun insert(category: Category): Long

    @Update
    suspend fun update(category: Category)

    @Delete
    suspend fun delete(category: Category)

    @Query("SELECT COUNT(*) FROM documents WHERE categoryId = :id")
    suspend fun countDocuments(id: Long): Int

    /** Null means "No category". */
    @Query("UPDATE documents SET categoryId = :to WHERE categoryId = :from")
    suspend fun moveDocuments(from: Long, to: Long?)
}
