package io.github.andrearandazzo.papyrus.ui.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.andrearandazzo.papyrus.PapyrusApp
import io.github.andrearandazzo.papyrus.data.Category
import io.github.andrearandazzo.papyrus.data.CategoryRepository
import io.github.andrearandazzo.papyrus.data.CategoryTree
import io.github.andrearandazzo.papyrus.data.ClashChoice
import io.github.andrearandazzo.papyrus.data.DocumentRepository
import io.github.andrearandazzo.papyrus.data.Folder
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class CategoriesState(
    val tree: CategoryTree = CategoryTree(emptyList()),
    /** Totals by category id, everything below included. */
    val folders: Map<Long, Folder> = emptyMap(),
    /** Documents directly in a category, by its id (absent means none). */
    val directCounts: Map<Long, Int> = emptyMap(),
)

class CategoriesViewModel(
    private val repository: CategoryRepository,
    documents: DocumentRepository,
) : ViewModel() {

    val state: StateFlow<CategoriesState> = combine(repository.tree, documents.documents) { tree, docs ->
        CategoriesState(
            tree = tree,
            folders = Folder.all(docs, tree, LocalDate.now()),
            directCounts = docs.mapNotNull { it.categoryId }.groupingBy { it }.eachCount(),
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesState())

    /** [icon] null means "pick from the name". Returns false if the name is already taken there. */
    suspend fun add(name: String, icon: String?, parentId: Long?): Boolean = repository.add(name, icon, parentId) != null

    /** Returns false if the name is already taken. */
    suspend fun update(category: Category, name: String, icon: String?): Boolean =
        repository.update(category, name, icon)

    /** Returns false, changing nothing, if a name clash is left (see [CategoryRepository.delete]). */
    suspend fun delete(id: Long, choices: Map<Long, ClashChoice>): Boolean = repository.delete(id, choices)

    suspend fun move(id: Long, newParentId: Long?, choices: Map<Long, ClashChoice>): Boolean =
        repository.move(id, newParentId, choices)

    companion object {
        val Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as PapyrusApp
                CategoriesViewModel(app.categoryRepository, app.documentRepository)
            }
        }
    }
}
