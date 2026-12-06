package com.walletq.feature.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.backup.RestoreStartupOutcome
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.IncomeGreen
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQConfirmDialog
import com.walletq.core.designsystem.component.WalletQTopBar
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun BackupScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: BackupViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            viewModel.startExport(uri)
        }
    }

    val openDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val displayName = resolveDisplayName(context, uri)
            viewModel.selectRestoreFile(uri, displayName)
        }
    }

    BackupScreenContent(
        uiState = uiState,
        onBackClick = onBackClick,
        onPasswordChanged = viewModel::onPasswordChanged,
        onConfirmPasswordChanged = viewModel::onConfirmPasswordChanged,
        onExportClick = {
            if (viewModel.validateBeforeLaunch()) {
                val dateSuffix = LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE)
                createDocumentLauncher.launch("WalletQ-backup-$dateSuffix.wqbak")
            }
        },
        onCancelExportClick = viewModel::cancelExport,
        onSelectRestoreFileClick = {
            openDocumentLauncher.launch(arrayOf("*/*"))
        },
        onRestorePasswordChanged = viewModel::onRestorePasswordChanged,
        onPrepareRestoreClick = viewModel::prepareRestore,
        onRequestInstallConfirmation = viewModel::requestInstallConfirmation,
        onDismissInstallConfirmation = viewModel::dismissInstallConfirmation,
        onConfirmInstallRestore = viewModel::confirmAndInstallRestore,
        onCancelRestoreClick = viewModel::cancelRestore,
        onRestartAppClick = {
            val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
            if (launchIntent != null) {
                val restartIntent = Intent.makeRestartActivityTask(launchIntent.component)
                context.startActivity(restartIntent)
            }
            Runtime.getRuntime().exit(0)
        },
        modifier = modifier
    )
}

@Composable
fun BackupScreenContent(
    uiState: BackupUiState,
    onBackClick: () -> Unit,
    onPasswordChanged: (String) -> Unit,
    onConfirmPasswordChanged: (String) -> Unit,
    onExportClick: () -> Unit,
    onCancelExportClick: () -> Unit,
    onSelectRestoreFileClick: () -> Unit,
    onRestorePasswordChanged: (String) -> Unit,
    onPrepareRestoreClick: () -> Unit,
    onRequestInstallConfirmation: () -> Unit,
    onDismissInstallConfirmation: () -> Unit,
    onConfirmInstallRestore: () -> Unit,
    onCancelRestoreClick: () -> Unit,
    onRestartAppClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    var showPassword by remember { mutableStateOf(false) }
    var showRestorePassword by remember { mutableStateOf(false) }

    if (uiState.showRestoreConfirmDialog && uiState.preparedRestoreSummary != null) {
        val summary = uiState.preparedRestoreSummary
        WalletQConfirmDialog(
            title = "Replace All WalletQ Data?",
            message = "This will permanently replace all existing profiles, accounts, transactions, budgets, exchange rates, and preferences on this device with the backup (${summary.profileCount} profiles, ${summary.transactionCount} transactions, default currency ${summary.defaultCurrencyCode}).",
            confirmLabel = "Restore Now",
            isDestructive = true,
            onConfirm = onConfirmInstallRestore,
            onDismiss = onDismissInstallConfirmation
        )
    }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Encrypted Backup & Restore",
                navigationIcon = {
                    IconButton(onClick = onBackClick, enabled = !uiState.isBusy) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                }
            )
        },
        modifier = modifier
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = Dimensions.spaceMedium)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            StartupOutcomeBanner(outcome = uiState.startupOutcome)

            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Complete Application Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Creates an offline AES-256-GCM encrypted backup (.wqbak) of your entire WalletQ database (profiles, accounts, transactions, ledger, budgets, and exchange rates) plus your preferences.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Store your password safely. WalletQ cannot recover a lost backup password.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            WalletQCard {
                Text(
                    text = "Export Encryption Password",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.primaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.password,
                    onValueChange = onPasswordChanged,
                    label = { Text("Password (min 8 characters)") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showPassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.confirmPassword,
                    onValueChange = onConfirmPasswordChanged,
                    label = { Text("Confirm Password") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    modifier = Modifier.fillMaxWidth()
                )

                if (uiState.validationError != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Text(
                        text = uiState.validationError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isExporting) {
                    LinearProgressIndicator(
                        progress = { uiState.progress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.statusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.statusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    OutlinedButton(
                        onClick = onCancelExportClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Cancel Export")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onExportClick,
                        enabled = !uiState.isBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Choose Destination & Export")
                    }
                }
            }

            if (uiState.exportSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.exportSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.exportErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.exportErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Restore Complete Application Backup",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Restoring a .wqbak file verifies the backup first, then replaces all existing profiles, accounts, transactions, budgets, exchange rates, and preferences on this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                OutlinedButton(
                    onClick = onSelectRestoreFileClick,
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        if (uiState.hasSelectedRestoreFile) "Change Backup File"
                        else "Select Backup File (.wqbak)"
                    )
                }

                if (uiState.selectedRestoreFileName != null) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    Text(
                        text = "Selected: ${uiState.selectedRestoreFileName}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = tokens.primaryText
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                OutlinedTextField(
                    value = uiState.restorePassword,
                    onValueChange = onRestorePasswordChanged,
                    label = { Text("Backup Password") },
                    enabled = !uiState.isBusy && !uiState.requiresAppRestart && uiState.preparedRestoreSummary == null,
                    singleLine = true,
                    visualTransformation = if (showRestorePassword) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showRestorePassword = !showRestorePassword }) {
                            Icon(
                                imageVector = if (showRestorePassword) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showRestorePassword) "Hide password" else "Show password"
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

                if (uiState.isPreparingRestore || uiState.isInstallingRestore) {
                    LinearProgressIndicator(
                        progress = { uiState.restoreProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                    )
                    if (uiState.restoreStatusMessage != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                        Text(
                            text = uiState.restoreStatusMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                    if (uiState.isPreparingRestore) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        OutlinedButton(
                            onClick = onCancelRestoreClick,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Cancel Verification")
                        }
                    }
                } else if (uiState.preparedRestoreSummary != null && !uiState.requiresAppRestart) {
                    val summary = uiState.preparedRestoreSummary
                    val formattedDate = remember(summary.exportedAtEpochMs) {
                        Instant.ofEpochMilli(summary.exportedAtEpochMs)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
                            .format(DateTimeFormatter.ISO_LOCAL_DATE)
                    }
                    Text(
                        text = "Backup verified ($formattedDate): ${summary.profileCount} profiles, ${summary.accountCount} accounts, ${summary.transactionCount} transactions, ${summary.budgetCount} budgets (${summary.defaultCurrencyCode}).",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Button(
                        onClick = onRequestInstallConfirmation,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Replace All Data & Restore")
                    }
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    OutlinedButton(
                        onClick = onCancelRestoreClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Discard Staged Restore")
                    }
                } else if (!uiState.requiresAppRestart) {
                    Button(
                        onClick = onPrepareRestoreClick,
                        enabled = uiState.canPrepareRestore,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Verify & Prepare Restore")
                    }
                }
            }

            if (uiState.restoreSuccessMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.restoreSuccessMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = IncomeGreen
                    )
                }
            }

            if (uiState.restoreErrorMessage != null) {
                WalletQCard {
                    Text(
                        text = uiState.restoreErrorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (uiState.requiresAppRestart) {
                WalletQCard {
                    Text(
                        text = "Restart Required",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "The local database was updated or closed. Restart WalletQ to resume normal operations with the verified state.",
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.secondaryText
                    )
                    Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                    Button(
                        onClick = onRestartAppClick,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Restart WalletQ")
                    }
                }
            }

            Spacer(modifier = Modifier.height(Dimensions.spaceLarge))
        }
    }
}

@Composable
private fun StartupOutcomeBanner(outcome: RestoreStartupOutcome) {
    when (outcome) {
        RestoreStartupOutcome.Normal -> Unit
        RestoreStartupOutcome.CommittedAfterRestart -> {
            WalletQCard {
                Text(
                    text = "Backup restore completed and verified on startup.",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = IncomeGreen
                )
            }
        }
        RestoreStartupOutcome.RolledBack -> {
            WalletQCard {
                Text(
                    text = "An interrupted restore was safely rolled back to your previous data on startup.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        is RestoreStartupOutcome.RollbackFailed -> {
            WalletQCard {
                Text(
                    text = "Startup recovery warning: ${outcome.message}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME),
            null,
            null,
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && !cursor.isNull(idx)) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}
