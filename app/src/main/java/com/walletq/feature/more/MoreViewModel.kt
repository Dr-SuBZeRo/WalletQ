package com.walletq.feature.more

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.walletq.BuildConfig
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface UpdateCheckStatus {
    data object Idle : UpdateCheckStatus
    data object Checking : UpdateCheckStatus
    data class UpToDate(
        val latestVersion: String,
        val releaseUrl: String
    ) : UpdateCheckStatus

    data class UpdateAvailable(
        val latestVersion: String,
        val releaseTitle: String?,
        val releaseUrl: String
    ) : UpdateCheckStatus

    data class Error(
        val message: String,
        val releasesUrl: String
    ) : UpdateCheckStatus
}

data class MoreUiState(
    val installedVersion: String = BuildConfig.VERSION_NAME,
    val versionCode: Int = BuildConfig.VERSION_CODE,
    val updateStatus: UpdateCheckStatus = UpdateCheckStatus.Idle
)

@HiltViewModel
class MoreViewModel @Inject constructor(
    private val updateChecker: GitHubUpdateChecker
) : ViewModel() {

    private val _uiState = MutableStateFlow(MoreUiState())
    val uiState: StateFlow<MoreUiState> = _uiState.asStateFlow()

    fun checkForUpdates() {
        if (_uiState.value.updateStatus is UpdateCheckStatus.Checking) return
        _uiState.update { it.copy(updateStatus = UpdateCheckStatus.Checking) }
        viewModelScope.launch {
            val nextStatus = when (val result = updateChecker.checkLatestRelease(BuildConfig.VERSION_NAME)) {
                is UpdateCheckResult.UpToDate -> UpdateCheckStatus.UpToDate(
                    latestVersion = result.latestVersion,
                    releaseUrl = result.releaseUrl
                )
                is UpdateCheckResult.UpdateAvailable -> UpdateCheckStatus.UpdateAvailable(
                    latestVersion = result.latestVersion,
                    releaseTitle = result.releaseTitle,
                    releaseUrl = result.releaseUrl
                )
                is UpdateCheckResult.Error -> UpdateCheckStatus.Error(
                    message = result.message,
                    releasesUrl = result.releasesUrl
                )
            }
            _uiState.update { it.copy(updateStatus = nextStatus) }
        }
    }
}
