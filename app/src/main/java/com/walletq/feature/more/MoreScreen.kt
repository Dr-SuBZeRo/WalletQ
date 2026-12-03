package com.walletq.feature.more

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.CurrencyExchange
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Paid
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQTopBar
import com.walletq.core.model.Currency
import com.walletq.core.model.ThemeMode
import com.walletq.core.model.UserPreferences

private const val WALLETQ_REPO_URL = "https://github.com/Dr-SuBZeRo/WalletQ"
private const val DEVELOPER_GITHUB_URL = "https://github.com/Dr-SuBZeRo"
private const val DEVELOPER_WEBSITE_URL = "https://dr-subzero.github.io/"

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(
    userPreferences: UserPreferences,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onDynamicColorChanged: (Boolean) -> Unit,
    onDefaultCurrencyChanged: (String) -> Unit,
    onNavigateToBudgets: () -> Unit = {},
    onNavigateToExchangeRates: () -> Unit = {},
    onNavigateToBackup: () -> Unit = {},
    onBackClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    viewModel: MoreViewModel = hiltViewModel()
) {
    val moreUiState by viewModel.uiState.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current
    val openUrl: (String) -> Unit = { url -> runCatching { uriHandler.openUri(url) } }

    Scaffold(
        topBar = {
            WalletQTopBar(
                title = "Settings & About",
                navigationIcon = {
                    if (onBackClick != null) {
                        IconButton(onClick = onBackClick) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back"
                            )
                        }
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
            // App Settings (Top Section)
            // Monthly Budgets (Secondary Destination)
            WalletQCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Savings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Monthly Budgets",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Manage monthly spending limits for this profile",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(onClick = onNavigateToBudgets) {
                        Text("Open")
                    }
                }
            }

            // Offline Manual Exchange Rates (Secondary Destination)
            WalletQCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CurrencyExchange,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary
                        )
                        Column {
                            Text(
                                text = "Exchange Rates",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Manage offline manual currency conversion rates",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(onClick = onNavigateToExchangeRates) {
                        Text("Open")
                    }
                }
            }

            // Encrypted Local Backup (Phase 5B.1)
            WalletQCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Column {
                            Text(
                                text = "Encrypted Backup",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Export an offline AES-256-GCM backup of your data",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Button(onClick = onNavigateToBackup) {
                        Text("Export")
                    }
                }
            }

            // Appearance Preferences
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Appearance",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Theme Mode",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val isSelected = userPreferences.themeMode == mode
                        FilterChip(
                            selected = isSelected,
                            onClick = { onThemeModeChanged(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null,
                                        modifier = Modifier.padding(start = 2.dp)
                                    )
                                }
                            } else null,
                            colors = FilterChipDefaults.filterChipColors()
                        )
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    Spacer(modifier = Modifier.height(Dimensions.spaceMedium))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dynamic Color",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Match system Material You wallpaper colors",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = userPreferences.dynamicColor,
                            onCheckedChange = onDynamicColorChanged
                        )
                    }
                }
            }

            // Currency Preferences
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Paid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Default Reporting Currency",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                Text(
                    text = "Amounts will be aggregated and displayed in this currency by default.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Currency.SUPPORTED_CURRENCIES.forEach { currency ->
                        val isSelected = userPreferences.defaultCurrencyCode.equals(currency.code, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = { onDefaultCurrencyChanged(currency.code) },
                            label = { Text("${currency.symbol} ${currency.code}") },
                            leadingIcon = if (isSelected) {
                                {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = null
                                    )
                                }
                            } else null
                        )
                    }
                }
            }

            // Privacy Guarantees Card
            WalletQCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Privacy Guarantees",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                PrivacyRow(
                    title = "Manual Update Check Only",
                    desc = "Internet permission is used only when you tap Check for updates; no background network calls."
                )
                PrivacyRow(title = "No Advertisements or Tracking", desc = "Zero telemetry, analytics, or monetization SDKs.")
                PrivacyRow(title = "Local Device Storage", desc = "Your financial database stays strictly on your device.")
            }

            DemoDataDeveloperSection()

            // App Updates (Manual GitHub Release Check)
            UpdatesCard(
                installedVersion = moreUiState.installedVersion,
                updateStatus = moreUiState.updateStatus,
                onCheckForUpdates = viewModel::checkForUpdates,
                onOpenUrl = openUrl
            )

            // About WalletQ & Developer (Bottom Section)
            AboutDeveloperCard(
                installedVersion = moreUiState.installedVersion,
                versionCode = moreUiState.versionCode,
                onOpenUrl = openUrl
            )

            Spacer(modifier = Modifier.height(Dimensions.spaceLarge))
        }
    }
}

@Composable
private fun UpdatesCard(
    installedVersion: String,
    updateStatus: UpdateCheckStatus,
    onCheckForUpdates: () -> Unit,
    onOpenUrl: (String) -> Unit
) {
    WalletQCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            Icon(
                imageVector = Icons.Outlined.SystemUpdate,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "App Updates",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Installed: v$installedVersion",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onCheckForUpdates,
                enabled = updateStatus !is UpdateCheckStatus.Checking
            ) {
                if (updateStatus is UpdateCheckStatus.Checking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Checking…")
                } else {
                    Text("Check for updates")
                }
            }
        }

        when (updateStatus) {
            UpdateCheckStatus.Idle -> Unit
            UpdateCheckStatus.Checking -> {
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "Checking GitHub Releases…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            is UpdateCheckStatus.UpToDate -> {
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = "You are up to date (latest release: v${updateStatus.latestVersion}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
                TextButton(onClick = { onOpenUrl(updateStatus.releaseUrl) }) {
                    Text("View Releases on GitHub")
                }
            }
            is UpdateCheckStatus.UpdateAvailable -> {
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                val titleSuffix = updateStatus.releaseTitle?.let { " — $it" }.orEmpty()
                Text(
                    text = "New version available: v${updateStatus.latestVersion}$titleSuffix",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                Button(onClick = { onOpenUrl(updateStatus.releaseUrl) }) {
                    Text("Open Release Page")
                }
            }
            is UpdateCheckStatus.Error -> {
                Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                Text(
                    text = updateStatus.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                TextButton(onClick = { onOpenUrl(updateStatus.releasesUrl) }) {
                    Text("Open Releases Page")
                }
            }
        }
    }
}

@Composable
private fun AboutDeveloperCard(
    installedVersion: String,
    versionCode: Int,
    onOpenUrl: (String) -> Unit
) {
    WalletQCard {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            Icon(
                imageVector = Icons.Outlined.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Column {
                Text(
                    text = "About WalletQ",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Version $installedVersion (Build $versionCode) • Apache License 2.0",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        Text(
            text = "Free and open-source, privacy-focused offline-first personal finance management with independent profiles.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        HorizontalDivider()
        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
        AboutLinkRow(
            icon = Icons.Outlined.Code,
            title = "GitHub Repository",
            subtitle = WALLETQ_REPO_URL,
            onClick = { onOpenUrl(WALLETQ_REPO_URL) }
        )
        AboutLinkRow(
            icon = Icons.Outlined.Person,
            title = "Developer: SuBZeRo",
            subtitle = DEVELOPER_GITHUB_URL,
            onClick = { onOpenUrl(DEVELOPER_GITHUB_URL) }
        )
        AboutLinkRow(
            icon = Icons.Outlined.Language,
            title = "Developer Website",
            subtitle = DEVELOPER_WEBSITE_URL,
            onClick = { onOpenUrl(DEVELOPER_WEBSITE_URL) }
        )
    }
}

@Composable
private fun AboutLinkRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.size(20.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
            contentDescription = "Open link",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun PrivacyRow(title: String, desc: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.secondary,
            modifier = Modifier.padding(end = Dimensions.spaceSmall)
        )
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
