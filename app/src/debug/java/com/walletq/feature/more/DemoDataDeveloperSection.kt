package com.walletq.feature.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.walletq.core.demo.DemoDataManager
import com.walletq.core.demo.DemoDataStatus
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.component.WalletQCard
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DemoDataUiState(
    val status: DemoDataStatus = DemoDataStatus(isAvailable = true),
    val isBusy: Boolean = false,
    val feedbackMessage: String? = null
)

@HiltViewModel
class DemoDataViewModel @Inject constructor(
    private val demoDataManager: DemoDataManager
) : ViewModel() {

    private val _isBusy = MutableStateFlow(false)
    private val _feedback = MutableStateFlow<String?>(null)

    val uiState: StateFlow<DemoDataUiState> = combine(
        demoDataManager.statusFlow,
        _isBusy,
        _feedback
    ) { status, busy, feedback ->
        DemoDataUiState(status = status, isBusy = busy, feedbackMessage = feedback)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DemoDataUiState()
    )

    fun loadDemoData() {
        runAction { demoDataManager.loadDemoData() }
    }

    fun resetDemoData() {
        runAction { demoDataManager.resetDemoData() }
    }

    fun removeDemoData() {
        runAction { demoDataManager.removeDemoData() }
    }

    fun loadDemoProfile(profileId: String) {
        runAction { demoDataManager.loadDemoProfile(profileId) }
    }

    fun resetDemoProfile(profileId: String) {
        runAction { demoDataManager.resetDemoProfile(profileId) }
    }

    fun switchToDemoProfile(profileId: String) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            demoDataManager.switchToDemoProfile(profileId)
                .onSuccess { _feedback.value = "Switched active profile." }
                .onFailure { _feedback.value = it.message ?: "Failed to switch profile." }
            _isBusy.value = false
        }
    }

    private fun runAction(block: suspend () -> Result<com.walletq.core.demo.DemoDataOperationResult>) {
        if (_isBusy.value) return
        viewModelScope.launch {
            _isBusy.value = true
            block()
                .onSuccess { _feedback.value = it.message }
                .onFailure { _feedback.value = it.message ?: "Operation failed." }
            _isBusy.value = false
        }
    }
}

@Composable
fun DemoDataDeveloperSection(
    modifier: Modifier = Modifier,
    viewModel: DemoDataViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showRemoveConfirm by remember { mutableStateOf(false) }

    WalletQCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            Icon(
                imageVector = Icons.Outlined.BugReport,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column {
                Text(
                    text = "Developer Tools — Demo Data",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Debug builds only • Independent multi-profile 6-month INR datasets",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        val status = uiState.status
        val statusText = if (status.isLoaded) {
            "Status: ${status.loadedProfileCount}/${status.totalProfileCount} profiles loaded (${status.accountCount} accounts, ${status.transactionCount} transactions, ${status.budgetCount} budgets)" +
                if (status.isDemoProfileActive) " • Demo Profile Active" else " • Real Profile Active"
        } else {
            "Status: Not Loaded (0/${status.totalProfileCount} profiles)"
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )

        uiState.feedbackMessage?.let { msg ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = msg,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceMediumSmall))

        Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            Button(
                onClick = viewModel::loadDemoData,
                enabled = !uiState.isBusy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Outlined.Download, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Load All Demo Profiles")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
            ) {
                OutlinedButton(
                    onClick = viewModel::resetDemoData,
                    enabled = !uiState.isBusy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.Refresh, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reset All")
                }

                OutlinedButton(
                    onClick = { showRemoveConfirm = true },
                    enabled = !uiState.isBusy && status.isLoaded,
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Outlined.DeleteForever, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Remove All")
                }
            }

            if (status.profiles.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                status.profiles.forEach { profile ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${profile.name} (${profile.profileTypeLabel})",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (profile.isLoaded) {
                                    "${profile.accountCount} acc • ${profile.transactionCount} tx • ${profile.budgetCount} budgets" +
                                        if (profile.isActive) " • Active" else ""
                                } else {
                                    "Not loaded"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (profile.isLoaded) {
                                if (!profile.isActive) {
                                    TextButton(
                                        onClick = { viewModel.switchToDemoProfile(profile.profileId) },
                                        enabled = !uiState.isBusy
                                    ) {
                                        Text("Switch")
                                    }
                                }
                                TextButton(
                                    onClick = { viewModel.resetDemoProfile(profile.profileId) },
                                    enabled = !uiState.isBusy
                                ) {
                                    Text("Reset")
                                }
                            } else {
                                TextButton(
                                    onClick = { viewModel.loadDemoProfile(profile.profileId) },
                                    enabled = !uiState.isBusy
                                ) {
                                    Text("Load")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRemoveConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveConfirm = false },
            title = { Text("Remove All Demo Profiles?") },
            text = {
                Text(
                    "This removes all demo profiles (Alex Personal, Sarah Personal, SS Medical) and their demo accounts, transactions, categories, and budgets. Your real profiles will not be affected."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRemoveConfirm = false
                        viewModel.removeDemoData()
                    }
                ) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}
