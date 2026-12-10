package com.walletq.feature.categories

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.repository.CategoryRepository
import com.walletq.core.database.repository.ProfileRepository
import com.walletq.core.model.Category
import com.walletq.core.model.TransactionType
import dagger.hilt.android.lifecycle.HiltViewModel
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class CategoryFormState(
    val editingCategoryId: String? = null,
    val profileId: String? = null,
    val name: String = "",
    val transactionType: TransactionType = TransactionType.EXPENSE,
    val parentCategoryId: String? = null,
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingCategoryId != null
}

data class CategoriesUiState(
    val isLoading: Boolean = true,
    val profileId: String? = null,
    val profileName: String = "",
    val categories: List<Category> = emptyList(),
    val isFormOpen: Boolean = false,
    val form: CategoryFormState = CategoryFormState(),
    val snackbarMessage: String? = null
)

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val categoryRepository: CategoryRepository,
    private val profileRepository: ProfileRepository
) : ViewModel() {

    private val isFormOpen = MutableStateFlow(false)
    private val form = MutableStateFlow(CategoryFormState())
    private val snackbar = MutableStateFlow<String?>(null)

    val uiState: StateFlow<CategoriesUiState> = combine(
        categoryRepository.getCategories(),
        profileRepository.observeActiveProfile(),
        isFormOpen,
        form,
        snackbar
    ) { categories, activeProfile, isOpen, formState, message ->
        val activeId = activeProfile?.id
        CategoriesUiState(
            isLoading = false,
            profileId = activeId,
            profileName = activeProfile?.name.orEmpty(),
            categories = categories.filter { !it.isSystemCategory && it.profileId == activeId }
                .sortedWith(compareBy<Category> { it.transactionType.name }.thenBy { it.parentCategoryId.orEmpty() }.thenBy { it.sortOrder }.thenBy { it.name.lowercase() }),
            isFormOpen = isOpen,
            form = formState,
            snackbarMessage = message
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CategoriesUiState())

    fun openCreate(type: TransactionType = TransactionType.EXPENSE) {
        form.value = CategoryFormState(
            profileId = uiState.value.profileId,
            transactionType = type
        )
        isFormOpen.value = true
    }

    fun openEdit(category: Category) {
        if (!category.isSystemCategory && category.profileId != uiState.value.profileId) return
        form.value = CategoryFormState(
            editingCategoryId = category.id,
            profileId = category.profileId,
            name = category.name,
            transactionType = category.transactionType,
            parentCategoryId = category.parentCategoryId
        )
        isFormOpen.value = true
    }

    fun dismissForm() {
        isFormOpen.value = false
        form.value = CategoryFormState()
    }

    fun consumeSnackbar() { snackbar.value = null }

    fun onNameChanged(value: String) = form.update { it.copy(name = value, validationError = null) }
    fun onTypeChanged(value: TransactionType) = form.update {
        it.copy(transactionType = value, parentCategoryId = null, validationError = null)
    }
    fun onParentChanged(value: String?) = form.update { it.copy(parentCategoryId = value, validationError = null) }

    fun submit() {
        val current = form.value
        if (current.isSubmitting) return
        val profileId = uiState.value.profileId
        if (profileId == null) {
            form.update { it.copy(validationError = "The active profile changed. Reopen the form and try again.") }
            return
        }
        val name = current.name.trim()
        if (name.isEmpty()) {
            form.update { it.copy(validationError = "Category name is required.") }
            return
        }
        form.update { it.copy(isSubmitting = true, validationError = null) }
        viewModelScope.launch {
            val existing = current.editingCategoryId?.let { categoryRepository.getCategoryById(it) }
            if (current.editingCategoryId != null &&
                (existing == null || (!existing.isSystemCategory && existing.profileId != profileId))) {
                form.update { it.copy(isSubmitting = false, validationError = "This category is no longer available in the active profile.") }
                return@launch
            }
            val category = Category(
                id = existing?.id ?: UUID.randomUUID().toString(),
                name = name,
                transactionType = current.transactionType,
                iconIdentifier = existing?.iconIdentifier ?: "label",
                colorIdentifier = existing?.colorIdentifier ?: if (current.transactionType == TransactionType.INCOME) "#4CAF50" else "#00BCD4",
                parentCategoryId = current.parentCategoryId,
                profileId = if (existing != null) existing.profileId else profileId,
                isSystemCategory = existing?.isSystemCategory ?: false,
                isArchived = existing?.isArchived ?: false,
                createdAtEpochMs = existing?.createdAtEpochMs ?: System.currentTimeMillis(),
                sortOrder = existing?.sortOrder ?: 0
            )
            val result = if (existing == null) categoryRepository.createCategory(category)
                else categoryRepository.updateCategory(category)
            result.onSuccess {
                dismissForm()
                snackbar.value = if (existing == null) "Category created." else "Category updated."
            }.onFailure { error ->
                form.update { it.copy(isSubmitting = false, validationError = error.message ?: "Unable to save category.") }
            }
        }
    }

    fun setArchived(category: Category, archived: Boolean) {
        if (!category.isSystemCategory && category.profileId != uiState.value.profileId) return
        viewModelScope.launch {
            val result = if (archived) categoryRepository.archiveCategory(category.id)
                else categoryRepository.unarchiveCategory(category.id)
            result.onSuccess { snackbar.value = if (archived) "Category archived." else "Category restored." }
                .onFailure { snackbar.value = it.message ?: "Unable to update category." }
        }
    }

    fun delete(category: Category) {
        if (!category.isSystemCategory && category.profileId != uiState.value.profileId) return
        viewModelScope.launch {
            categoryRepository.deleteCategory(category.id)
                .onSuccess { snackbar.value = "Category deleted." }
                .onFailure { snackbar.value = it.message ?: "Unable to delete category." }
        }
    }

    fun move(category: Category, offset: Int) {
        val state = uiState.value
        if ((!category.isSystemCategory && category.profileId != state.profileId) || category.isArchived) return
        val siblings = state.categories.filter {
            it.isSystemCategory == category.isSystemCategory && !it.isArchived && it.profileId == category.profileId &&
                it.transactionType == category.transactionType && it.parentCategoryId == category.parentCategoryId
        }.sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name.lowercase() })
        val from = siblings.indexOfFirst { it.id == category.id }
        val to = from + offset
        if (from < 0 || to !in siblings.indices) return
        val reordered = siblings.toMutableList().apply { add(to, removeAt(from)) }
        viewModelScope.launch {
            reordered.forEachIndexed { index, item ->
                if (item.sortOrder != index) {
                    categoryRepository.updateCategory(item.copy(sortOrder = index))
                        .onFailure { snackbar.value = it.message ?: "Unable to reorder categories."; return@launch }
                }
            }
        }
    }
}
