package com.walletq.feature.tags

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.core.database.dao.ProfileDao
import com.walletq.core.database.repository.TagRepository
import com.walletq.core.datastore.PreferencesRepository
import com.walletq.core.model.TransactionTag
import com.walletq.core.model.TransactionTagWithCount
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TagFormState(
    val editingTagId: String? = null,
    val profileId: String? = null,
    val name: String = "",
    val validationError: String? = null,
    val isSubmitting: Boolean = false
) {
    val isEditing: Boolean get() = editingTagId != null
}

data class TagsUiState(
    val isLoading: Boolean = true,
    val profileId: String = "",
    val profileName: String = "",
    val tags: List<TransactionTagWithCount> = emptyList(),
    val showArchived: Boolean = true,
    val isFormOpen: Boolean = false,
    val form: TagFormState = TagFormState(),
    val pendingDeleteTag: TransactionTagWithCount? = null,
    val snackbarMessage: String? = null
) {
    val activeTags: List<TransactionTagWithCount>
        get() = tags.filter { !it.tag.isArchived }

    val archivedTags: List<TransactionTagWithCount>
        get() = tags.filter { it.tag.isArchived }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TagsViewModel @Inject constructor(
    private val tagRepository: TagRepository,
    private val profileDao: ProfileDao,
    private val preferencesRepository: PreferencesRepository
) : ViewModel() {

    private val activeProfileFlow = combine(
        profileDao.getAllProfilesFlow(),
        preferencesRepository.userPreferencesFlow.map { it.activeProfileId }
    ) { profiles, preferredId ->
        profiles.find { it.id == preferredId }
            ?: profiles.firstOrNull { it.isDefault }
            ?: profiles.firstOrNull()
    }

    private val formState = MutableStateFlow(TagFormState())
    private val isFormOpen = MutableStateFlow(false)
    private val showArchived = MutableStateFlow(true)
    private val pendingDeleteTag = MutableStateFlow<TransactionTagWithCount?>(null)
    private val snackbarMessage = MutableStateFlow<String?>(null)

    private val tagsWithCountsFlow = activeProfileFlow.flatMapLatest { profile ->
        if (profile == null) flowOf(emptyList())
        else tagRepository.observeTagsWithCountsForProfile(profile.id)
    }

    val uiState: StateFlow<TagsUiState> = combine(
        activeProfileFlow,
        tagsWithCountsFlow,
        showArchived,
        isFormOpen,
        formState,
        pendingDeleteTag,
        snackbarMessage
    ) { values ->
        val profile = values[0] as? com.walletq.core.database.entity.ProfileEntity
        @Suppress("UNCHECKED_CAST")
        val tags = values[1] as List<TransactionTagWithCount>
        val showArch = values[2] as Boolean
        val formOpen = values[3] as Boolean
        val form = values[4] as TagFormState
        val deleteTarget = values[5] as? TransactionTagWithCount
        val snackbar = values[6] as? String

        TagsUiState(
            isLoading = false,
            profileId = profile?.id.orEmpty(),
            profileName = profile?.name.orEmpty(),
            tags = tags,
            showArchived = showArch,
            isFormOpen = formOpen,
            form = form,
            pendingDeleteTag = deleteTarget,
            snackbarMessage = snackbar
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TagsUiState()
    )

    fun openCreate() {
        val activeId = uiState.value.profileId
        formState.value = TagFormState(profileId = activeId)
        isFormOpen.value = true
    }

    fun openEdit(tag: TransactionTag) {
        formState.value = TagFormState(
            editingTagId = tag.id,
            profileId = tag.profileId,
            name = tag.name
        )
        isFormOpen.value = true
    }

    fun dismissForm() {
        isFormOpen.value = false
        formState.value = TagFormState()
    }

    fun onNameChanged(name: String) {
        formState.update { it.copy(name = name, validationError = null) }
    }

    fun toggleShowArchived() {
        showArchived.update { !it }
    }

    fun requestDelete(item: TransactionTagWithCount) {
        pendingDeleteTag.value = item
    }

    fun dismissDelete() {
        pendingDeleteTag.value = null
    }

    fun consumeSnackbar() {
        snackbarMessage.value = null
    }

    fun submit() {
        val current = formState.value
        val activeId = uiState.value.profileId
        if (activeId.isBlank()) {
            formState.update { it.copy(validationError = "No active profile selected.") }
            return
        }
        val cleanName = TransactionTag.cleanDisplayName(current.name)
        if (cleanName.isBlank()) {
            formState.update { it.copy(validationError = "Tag name cannot be blank.") }
            return
        }

        viewModelScope.launch {
            formState.update { it.copy(isSubmitting = true, validationError = null) }
            val result = if (current.editingTagId == null) {
                tagRepository.createTag(activeId, cleanName)
            } else {
                tagRepository.renameTag(current.editingTagId, current.profileId ?: activeId, cleanName)
            }
            result.onSuccess {
                isFormOpen.value = false
                formState.value = TagFormState()
                snackbarMessage.value = if (current.isEditing) "Tag renamed" else "Tag created"
            }.onFailure { error ->
                formState.update {
                    it.copy(
                        isSubmitting = false,
                        validationError = error.message ?: "Unable to save tag."
                    )
                }
            }
        }
    }

    fun setArchived(tag: TransactionTag, archived: Boolean) {
        viewModelScope.launch {
            val result = if (archived) {
                tagRepository.archiveTag(tag.id, tag.profileId)
            } else {
                tagRepository.restoreTag(tag.id, tag.profileId)
            }
            result.onSuccess {
                snackbarMessage.value = if (archived) {
                    "Archived '${tag.name}' (historical associations preserved)"
                } else {
                    "Restored '${tag.name}'"
                }
            }.onFailure { error ->
                snackbarMessage.value = error.message ?: "Unable to update tag."
            }
        }
    }

    fun confirmDelete(forceDeleteAssociations: Boolean) {
        val target = pendingDeleteTag.value ?: return
        pendingDeleteTag.value = null
        viewModelScope.launch {
            tagRepository.deleteTag(
                tagId = target.tag.id,
                profileId = target.tag.profileId,
                forceDeleteAssociations = forceDeleteAssociations
            ).onSuccess {
                snackbarMessage.value = "Deleted '${target.tag.name}'"
            }.onFailure { error ->
                snackbarMessage.value = error.message ?: "Unable to delete tag."
            }
        }
    }
}
