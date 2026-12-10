package com.walletq.core.database.repository

import com.walletq.core.backup.BackupRestoreCoordinator
import com.walletq.core.database.dao.CategoryDao
import com.walletq.core.database.dao.TransactionDao
import com.walletq.core.database.mapper.toDomain
import com.walletq.core.database.mapper.toEntity
import com.walletq.core.model.Category
import com.walletq.core.model.TransactionType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CategoryRepositoryImpl @Inject constructor(
    private val categoryDao: CategoryDao,
    private val transactionDao: TransactionDao,
    private val coordinator: BackupRestoreCoordinator
) : CategoryRepository {

    constructor(
        categoryDao: CategoryDao,
        transactionDao: TransactionDao
    ) : this(categoryDao, transactionDao, BackupRestoreCoordinator())

    override fun getCategories(): Flow<List<Category>> {
        return categoryDao.observeAll().map { list -> list.map { it.toDomain() } }
    }

    override fun getActiveCategories(): Flow<List<Category>> {
        return categoryDao.observeActive().map { list -> list.map { it.toDomain() } }
    }

    override fun getCategoriesByType(type: TransactionType): Flow<List<Category>> {
        return categoryDao.observeByType(type).map { list -> list.map { it.toDomain() } }
    }

    override fun getCategoriesByProfile(profileId: String): Flow<List<Category>> {
        return categoryDao.observeByProfile(profileId).map { list -> list.map { it.toDomain() } }
    }

    override suspend fun getCategoryById(id: String): Category? {
        return categoryDao.getById(id)?.toDomain()
    }

    override suspend fun createCategory(category: Category): Result<Unit> = runCatching {
        coordinator.withWriteAccess {
            val trimmedName = category.name.trim()
            require(trimmedName.isNotEmpty()) { "Category name cannot be blank." }
            if (category.isSystemCategory) {
                require(category.profileId == null) {
                    "System category must not specify a profileId."
                }
            } else {
                require(category.profileId != null) {
                    "Custom category must belong to a profile."
                }
            }
            val existing = categoryDao.observeAll().first()
            require(existing.none {
                it.transactionType == category.transactionType &&
                    it.profileId == category.profileId &&
                    it.name.trim().equals(trimmedName, ignoreCase = true)
            }) { "A category with this name and type already exists." }
            validateParent(category, existing)
            val nextOrder = (existing
                .filter {
                    it.profileId == category.profileId &&
                        it.transactionType == category.transactionType &&
                        it.parentCategoryId == category.parentCategoryId
                }
                .maxOfOrNull { it.sortOrder } ?: -1) + 1
            val inserted = categoryDao.insert(category.copy(name = trimmedName, sortOrder = nextOrder).toEntity())
            require(inserted != -1L) { "A category with this ID already exists." }
        }
    }

    override suspend fun updateCategory(category: Category): Result<Unit> = runCatching {
        coordinator.withWriteAccess {
            require(category.name.isNotBlank()) { "Category name cannot be blank." }
            val existing = categoryDao.getById(category.id)
                ?: throw IllegalArgumentException("Category '${category.id}' does not exist.")
            require(existing.isSystemCategory == category.isSystemCategory) {
                "A category cannot be changed between shared and profile categories."
            }
            require(existing.profileId == category.profileId) {
                "A category cannot be moved to another profile."
            }
            require(existing.transactionType == category.transactionType) {
                "A category's income/expense type cannot be changed after creation. Create another category instead."
            }
            val normalized = category.copy(name = category.name.trim())
            require(normalized.name.isNotEmpty()) { "Category name cannot be blank." }
            val allCategories = categoryDao.observeAll().first()
            require(allCategories.none {
                it.id != category.id &&
                    it.profileId == existing.profileId &&
                    it.transactionType == normalized.transactionType &&
                    it.name.trim().equals(normalized.name, ignoreCase = true)
            }) { "A category with this name and type already exists." }
            validateParent(normalized, allCategories)
            categoryDao.update(normalized.toEntity())
        }
    }

    override suspend fun archiveCategory(id: String): Result<Unit> = runCatching {
        coordinator.withWriteAccess {
            val existing = categoryDao.getById(id)
                ?: throw IllegalArgumentException("Category '$id' does not exist.")
            val hasActiveChildren = categoryDao.observeAll().first().any {
                it.parentCategoryId == id && !it.isArchived
            }
            require(!hasActiveChildren) {
                "Move or archive this category's subcategories before archiving it."
            }
            categoryDao.setArchived(existing.id, true)
        }
    }

    override suspend fun unarchiveCategory(id: String): Result<Unit> = runCatching {
        coordinator.withWriteAccess {
            val existing = categoryDao.getById(id)
                ?: throw IllegalArgumentException("Category '$id' does not exist.")
            categoryDao.setArchived(existing.id, false)
        }
    }

    override suspend fun deleteCategory(id: String): Result<Unit> = runCatching {
        coordinator.withWriteAccess {
            val existing = categoryDao.getById(id)
                ?: throw IllegalArgumentException("Category '$id' does not exist.")
            require(!existing.isSystemCategory) {
                "Cannot delete a shared system template category."
            }
            val usageCount = transactionDao.countTransactionsUsingCategory(id)
            if (usageCount > 0) {
                throw IllegalStateException(
                    "Cannot delete category '${existing.name}' because it is referenced by $usageCount posted transaction(s). Archive it instead."
                )
            }
            val hasChildren = categoryDao.observeAll().first().any { it.parentCategoryId == id }
            require(!hasChildren) {
                "Cannot delete category '${existing.name}' while subcategories refer to it. Move or delete them first."
            }
            try {
                categoryDao.delete(existing)
            } catch (error: Exception) {
                throw IllegalStateException(
                    "Cannot delete category '${existing.name}' because a budget or another record still uses it. Archive it instead.",
                    error
                )
            }
        }
    }

    private fun validateParent(category: Category, allCategories: List<com.walletq.core.database.entity.CategoryEntity>) {
        val parentId = category.parentCategoryId ?: return
        val parent = allCategories.firstOrNull { it.id == parentId }
            ?: throw IllegalArgumentException("The selected parent category no longer exists.")
        require(parent.transactionType == category.transactionType) {
            "Parent and child categories must both be income or both be expense categories."
        }
        require(category.isSystemCategory || (!parent.isSystemCategory && parent.profileId == category.profileId)) {
            "A category can only have a parent from the same profile."
        }
        require(!parent.isArchived) { "An archived category cannot be used as a parent." }
        require(parentId != category.id) { "A category cannot be its own parent." }

        val byId = allCategories.associateBy { it.id }
        var cursor: String? = parentId
        val visited = mutableSetOf<String>()
        while (cursor != null) {
            require(visited.add(cursor)) { "The existing category hierarchy contains a cycle." }
            require(cursor != category.id) { "This parent would create a category hierarchy cycle." }
            cursor = byId[cursor]?.parentCategoryId
        }
    }
}
