package com.walletq.feature.tags

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQEmptyState
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQSectionHeader
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.TransactionTagWithCount

@Composable
fun TagsScreen(
    onBackClick: () -> Unit,
    viewModel: TagsViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val tokens = WalletQThemeTokens.colors

    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            viewModel.consumeSnackbar()
        }
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Transaction Tags",
                navigationIcon = {
                    IconButton(onClick = onBackClick) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { viewModel.openCreate() },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text("New Tag") }
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = Dimensions.screenHorizontalPadding,
                    end = Dimensions.screenHorizontalPadding,
                    top = Dimensions.spaceMedium,
                    bottom = 88.dp
                ),
                verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Profile: ${uiState.profileName.ifBlank { "Active" }}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = tokens.primaryText
                            )
                            Text(
                                text = "Tags help organize and filter transactions across categories.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText
                            )
                        }
                        if (uiState.archivedTags.isNotEmpty()) {
                            WalletQFilterChip(
                                selected = uiState.showArchived,
                                onClick = { viewModel.toggleShowArchived() },
                                label = "Archived (${uiState.archivedTags.size})"
                            )
                        }
                    }
                }

                if (uiState.tags.isEmpty()) {
                    item {
                        WalletQEmptyState(
                            icon = Icons.AutoMirrored.Outlined.Label,
                            title = "No custom tags yet",
                            message = "Create profile-scoped tags like Medical, Travel, or Tax Deductible to classify transactions alongside categories."
                        )
                    }
                } else {
                    item {
                        WalletQSectionHeader(
                            title = "Active Tags (${uiState.activeTags.size})"
                        )
                    }

                    if (uiState.activeTags.isEmpty()) {
                        item {
                            Text(
                                text = "No active tags. Restore an archived tag or create a new one.",
                                style = MaterialTheme.typography.bodySmall,
                                color = tokens.secondaryText,
                                modifier = Modifier.padding(vertical = Dimensions.spaceSmall)
                            )
                        }
                    } else {
                        items(uiState.activeTags, key = { it.tag.id }) { item ->
                            TagManagementRow(
                                item = item,
                                onRename = { viewModel.openEdit(item.tag) },
                                onToggleArchive = { viewModel.setArchived(item.tag, archived = true) },
                                onDelete = { viewModel.requestDelete(item) }
                            )
                        }
                    }

                    if (uiState.showArchived && uiState.archivedTags.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                            WalletQSectionHeader(
                                title = "Archived Tags (${uiState.archivedTags.size})"
                            )
                        }
                        items(uiState.archivedTags, key = { it.tag.id }) { item ->
                            TagManagementRow(
                                item = item,
                                onRename = { viewModel.openEdit(item.tag) },
                                onToggleArchive = { viewModel.setArchived(item.tag, archived = false) },
                                onDelete = { viewModel.requestDelete(item) }
                            )
                        }
                    }
                }
            }
        }
    }

    if (uiState.isFormOpen) {
        TagFormSheet(
            form = uiState.form,
            onNameChanged = viewModel::onNameChanged,
            onDismiss = viewModel::dismissForm,
            onSubmit = viewModel::submit
        )
    }

    uiState.pendingDeleteTag?.let { target ->
        val count = target.transactionCount
        AlertDialog(
            onDismissRequest = viewModel::dismissDelete,
            title = { Text("Delete '${target.tag.name}'?") },
            text = {
                Text(
                    if (count > 0) {
                        "This tag is currently assigned to $count transaction(s). Deleting it will permanently remove the tag from those historical transactions. Consider archiving it instead to preserve history."
                    } else {
                        "This tag has no assigned transactions and will be permanently deleted."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = { viewModel.confirmDelete(forceDeleteAssociations = count > 0) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(if (count > 0) "Delete Anyway" else "Delete")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (count > 0 && !target.tag.isArchived) {
                        TextButton(
                            onClick = {
                                viewModel.dismissDelete()
                                viewModel.setArchived(target.tag, archived = true)
                            }
                        ) {
                            Text("Archive Instead")
                        }
                    }
                    TextButton(onClick = viewModel::dismissDelete) {
                        Text("Cancel")
                    }
                }
            }
        )
    }
}

@Composable
private fun TagManagementRow(
    item: TransactionTagWithCount,
    onRename: () -> Unit,
    onToggleArchive: () -> Unit,
    onDelete: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val tag = item.tag
    val countText = if (item.transactionCount == 1) "1 transaction" else "${item.transactionCount} transactions"

    WalletQCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimensions.cardPadding),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.Label,
                contentDescription = null,
                tint = if (tag.isArchived) tokens.secondaryText else MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.width(Dimensions.spaceSmall))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = tag.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    if (tag.isArchived) {
                        WalletQStatusBadge(text = "ARCHIVED")
                    }
                }
                Text(
                    text = countText,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }
            IconButton(onClick = onRename) {
                Icon(Icons.Outlined.Edit, contentDescription = "Rename tag")
            }
            IconButton(onClick = onToggleArchive) {
                Icon(
                    imageVector = if (tag.isArchived) Icons.Outlined.Restore else Icons.Outlined.Archive,
                    contentDescription = if (tag.isArchived) "Restore tag" else "Archive tag"
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete tag",
                    tint = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TagFormSheet(
    form: TagFormState,
    onNameChanged: (String) -> Unit,
    onDismiss: () -> Unit,
    onSubmit: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = if (form.isEditing) "Rename Tag" else "Create Tag",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            OutlinedTextField(
                value = form.name,
                onValueChange = onNameChanged,
                label = { Text("Tag Name") },
                placeholder = { Text("e.g., Medical, Tax Deductible, Travel") },
                singleLine = true,
                isError = form.validationError != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Words,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { onSubmit() }),
                modifier = Modifier.fillMaxWidth()
            )

            form.validationError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = onSubmit,
                    enabled = !form.isSubmitting,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (form.isEditing) "Save" else "Create")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
