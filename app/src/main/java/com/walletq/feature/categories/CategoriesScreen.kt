package com.walletq.feature.categories

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Category
import com.walletq.core.model.TransactionType

@Composable
fun CategoriesScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CategoriesViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var deleteCandidate by remember { mutableStateOf<Category?>(null) }
    val tokens = WalletQThemeTokens.colors

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbar.showSnackbar(it)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            WalletQTopBar(
                title = "Categories",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openCreate() },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Add Category") }
            )
        }
    ) { insets ->
        if (state.isLoading) {
            CircularProgressIndicator(modifier = Modifier.padding(insets).padding(24.dp))
        } else if (state.profileId == null) {
            WalletQEmptyState(
                icon = Icons.Outlined.Label,
                title = "No active profile",
                message = "Create or select a profile to manage its categories.",
                modifier = Modifier.padding(insets)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(insets),
                contentPadding = PaddingValues(
                    start = Dimensions.screenHorizontalPadding,
                    end = Dimensions.screenHorizontalPadding,
                    top = Dimensions.spaceMedium,
                    bottom = 104.dp
                ),
                verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                item {
                    Text(
                        text = "${state.profileName} • Categories",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.secondaryText,
                        modifier = Modifier.padding(bottom = Dimensions.spaceSmall)
                    )
                }
                listOf(TransactionType.EXPENSE, TransactionType.INCOME).forEach { type ->
                    val typed = state.categories.filter { it.transactionType == type }
                    item(key = "heading-${type.name}") {
                        Text(type.displayNameForCategory(), style = MaterialTheme.typography.titleSmall, color = tokens.primaryText)
                    }
                    if (typed.isEmpty()) {
                        item(key = "empty-${type.name}") {
                            Text("No ${type.name.lowercase()} categories yet.", color = tokens.secondaryText)
                        }
                    } else {
                        items(typed, key = { it.id }) { category ->
                            val parentName = state.categories.firstOrNull { it.id == category.parentCategoryId }?.name
                            val siblings = typed.filter {
                                it.parentCategoryId == category.parentCategoryId && !it.isArchived &&
                                    it.isSystemCategory == category.isSystemCategory && it.profileId == category.profileId
                            }
                                .sortedWith(compareBy<Category> { it.sortOrder }.thenBy { it.name.lowercase() })
                            val index = siblings.indexOfFirst { it.id == category.id }
                            CategoryCard(
                                category = category,
                                parentName = parentName,
                                onEdit = { viewModel.openEdit(category) },
                                onDelete = { deleteCandidate = category },
                                onArchive = { viewModel.setArchived(category, !category.isArchived) },
                                onMoveUp = { viewModel.move(category, -1) },
                                onMoveDown = { viewModel.move(category, 1) },
                                canMoveUp = index > 0,
                                canMoveDown = index >= 0 && index < siblings.lastIndex
                            )
                        }
                    }
                }
            }
        }
    }

    if (state.isFormOpen) {
        CategoryFormSheet(
            state = state,
            onDismiss = viewModel::dismissForm,
            onNameChanged = viewModel::onNameChanged,
            onTypeChanged = viewModel::onTypeChanged,
            onParentChanged = viewModel::onParentChanged,
            onSubmit = viewModel::submit
        )
    }

    deleteCandidate?.let { category ->
        AlertDialog(
            onDismissRequest = { deleteCandidate = null },
            title = { Text("Delete '${category.name}'?") },
            text = { Text("Permanently removes this category if it is unused. Archive it to keep it for history.") },
            confirmButton = {
                TextButton(onClick = { deleteCandidate = null; viewModel.delete(category) }) {
                    Text("Delete", color = tokens.error)
                }
            },
            dismissButton = { TextButton(onClick = { deleteCandidate = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CategoryCard(
    category: Category,
    parentName: String?,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onArchive: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean
) {
    val tokens = WalletQThemeTokens.colors
    var dragDistance by remember(category.id) { mutableStateOf(0f) }
    WalletQCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(category.name, style = MaterialTheme.typography.bodyLarge, color = tokens.primaryText)
                Text(
                    text = buildString {
                        if (parentName != null) append("$parentName • ")
                        append(if (category.isArchived) "Archived" else "Active")
                    },
                    color = tokens.secondaryText,
                    style = MaterialTheme.typography.labelSmall
                )
            }
            if (!category.isArchived) {
                Icon(
                    Icons.Outlined.DragHandle,
                    contentDescription = "Drag to reorder ${category.name}",
                    modifier = Modifier.pointerInput(category.id, canMoveUp, canMoveDown) {
                        detectDragGestures(
                            onDragEnd = { dragDistance = 0f },
                            onDragCancel = { dragDistance = 0f },
                            onDrag = { change, amount ->
                                change.consume()
                                dragDistance += amount.y
                                if (dragDistance > 48f && canMoveDown) { onMoveDown(); dragDistance = 0f }
                                if (dragDistance < -48f && canMoveUp) { onMoveUp(); dragDistance = 0f }
                            }
                        )
                    }
                )
            }
            IconButton(onClick = onEdit) { Icon(Icons.Outlined.Edit, contentDescription = "Edit ${category.name}") }
            IconButton(onClick = onArchive) {
                Icon(
                    if (category.isArchived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                    contentDescription = if (category.isArchived) "Restore ${category.name}" else "Archive ${category.name}"
                )
            }
            IconButton(onClick = onDelete) { Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete ${category.name}") }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun CategoryFormSheet(
    state: CategoriesUiState,
    onDismiss: () -> Unit,
    onNameChanged: (String) -> Unit,
    onTypeChanged: (TransactionType) -> Unit,
    onParentChanged: (String?) -> Unit,
    onSubmit: () -> Unit
) {
    val form = state.form
    val tokens = WalletQThemeTokens.colors
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var parentMenuOpen by remember { mutableStateOf(false) }
    val parentCandidates = state.categories.filter {
        it.transactionType == form.transactionType &&
            !it.isSystemCategory &&
            it.profileId == form.profileId &&
            !it.isArchived && it.id != form.editingCategoryId
    }
    val selectedParent = state.categories.firstOrNull { it.id == form.parentCategoryId }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Dimensions.spaceMedium)
                .padding(bottom = Dimensions.spaceLarge),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Text(if (form.isEditing) "Edit Category" else "New Category", style = MaterialTheme.typography.titleLarge, color = tokens.primaryText)
            OutlinedTextField(
                value = form.name,
                onValueChange = onNameChanged,
                label = { Text("Category name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                FilterChip(
                    selected = form.transactionType == TransactionType.EXPENSE,
                    onClick = { onTypeChanged(TransactionType.EXPENSE) },
                    enabled = !form.isEditing,
                    label = { Text("Expense") }
                )
                FilterChip(
                    selected = form.transactionType == TransactionType.INCOME,
                    onClick = { onTypeChanged(TransactionType.INCOME) },
                    enabled = !form.isEditing,
                    label = { Text("Income") }
                )
            }
            Column {
                Text("Parent category (optional)", style = MaterialTheme.typography.labelLarge, color = tokens.secondaryText)
                OutlinedButton(onClick = { parentMenuOpen = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedParent?.name ?: "No parent", modifier = Modifier.weight(1f))
                }
                DropdownMenu(expanded = parentMenuOpen, onDismissRequest = { parentMenuOpen = false }) {
                    DropdownMenuItem(text = { Text("No parent") }, onClick = { onParentChanged(null); parentMenuOpen = false })
                    parentCandidates.forEach { candidate ->
                        DropdownMenuItem(text = { Text(candidate.name) }, onClick = { onParentChanged(candidate.id); parentMenuOpen = false })
                    }
                }
            }
            Text("Categories belong to this profile and can be used in transactions, reports and budgets.", color = tokens.secondaryText, style = MaterialTheme.typography.bodySmall)
            form.validationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Row(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                OutlinedButton(onClick = onDismiss, modifier = Modifier.weight(1f)) { Text("Cancel") }
                Button(onClick = onSubmit, enabled = !form.isSubmitting, modifier = Modifier.weight(1f)) {
                    if (form.isSubmitting) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(if (form.isEditing) "Save" else "Create")
                }
            }
        }
    }
}

private fun TransactionType.displayNameForCategory(): String = when (this) {
    TransactionType.EXPENSE -> "Expense categories"
    TransactionType.INCOME -> "Income categories"
    TransactionType.TRANSFER -> "Transfer categories"
}
