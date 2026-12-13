package com.walletq.core.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Label
import androidx.compose.material.icons.outlined.ManageAccounts
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantPurple
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.model.Profile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WalletQDrawerContent(
    currentRoute: String?,
    activeProfile: Profile?,
    profiles: List<Profile>,
    onSwitchProfile: (String) -> Unit,
    onNavigateToBudgets: () -> Unit,
    onNavigateToCategories: () -> Unit,
    onNavigateToTags: () -> Unit,
    onNavigateToPlannedPayments: () -> Unit,
    onNavigateToSavingsGoals: () -> Unit,
    onNavigateToReports: () -> Unit,
    onNavigateToProfiles: () -> Unit,
    onNavigateToSettings: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors

    ModalDrawerSheet(
        drawerContainerColor = tokens.surface,
        drawerContentColor = tokens.primaryText
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(rememberScrollState())
                .padding(Dimensions.spaceMedium),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            // Profile Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(VibrantPurple, VibrantElectricBlue)
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Person,
                        contentDescription = null,
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = activeProfile?.name ?: "WalletQ",
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.primaryText
                    )
                    if (activeProfile != null) {
                        Spacer(modifier = Modifier.height(2.dp))
                        WalletQStatusBadge(
                            text = "${activeProfile.typeDisplayLabel} • ${activeProfile.defaultCurrencyCode}",
                            tone = WalletQStatusTone.INFO
                        )
                    }
                }
            }

            if (profiles.size > 1) {
                Text(
                    text = "Switch Profile",
                    style = MaterialTheme.typography.labelMedium,
                    color = tokens.secondaryText
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
                    verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
                ) {
                    profiles.forEach { profile ->
                        WalletQFilterChip(
                            selected = profile.id == activeProfile?.id,
                            label = profile.name,
                            onClick = { onSwitchProfile(profile.id) }
                        )
                    }
                }
            }

            TextButton(onClick = onNavigateToProfiles) {
                Icon(
                    imageVector = Icons.Outlined.ManageAccounts,
                    contentDescription = null,
                    modifier = Modifier.size(Dimensions.iconSmall)
                )
                Spacer(modifier = Modifier.size(Dimensions.spaceSmall))
                Text("Manage Profiles")
            }

            HorizontalDivider(color = tokens.subtleBorder)

            Text(
                text = "Financial Management",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.secondaryText,
                modifier = Modifier.padding(horizontal = Dimensions.spaceSmall, vertical = 4.dp)
            )

            val itemColors = NavigationDrawerItemDefaults.colors(
                selectedContainerColor = tokens.navIndicator,
                selectedIconColor = MaterialTheme.colorScheme.primary,
                selectedTextColor = MaterialTheme.colorScheme.primary,
                unselectedContainerColor = Color.Transparent,
                unselectedIconColor = tokens.secondaryText,
                unselectedTextColor = tokens.primaryText
            )

            NavigationDrawerItem(
                label = { Text("Categories") },
                selected = currentRoute == ROUTE_CATEGORIES,
                onClick = onNavigateToCategories,
                icon = { Icon(Icons.Outlined.Label, contentDescription = null) },
                colors = itemColors
            )

            NavigationDrawerItem(
                label = { Text("Transaction Tags") },
                selected = currentRoute == ROUTE_TAGS,
                onClick = onNavigateToTags,
                icon = { Icon(Icons.Outlined.Label, contentDescription = null) },
                colors = itemColors
            )

            NavigationDrawerItem(
                label = { Text("Monthly Budgets") },
                selected = currentRoute == "budgets",
                onClick = onNavigateToBudgets,
                icon = { Icon(Icons.Outlined.Savings, contentDescription = null) },
                colors = itemColors
            )

            NavigationDrawerItem(
                label = { Text("Planned Payments") },
                selected = currentRoute == ROUTE_PLANNED_PAYMENTS,
                onClick = onNavigateToPlannedPayments,
                icon = { Icon(Icons.Outlined.Savings, contentDescription = null) },
                colors = itemColors
            )

            NavigationDrawerItem(
                label = { Text("Savings Goals") },
                selected = currentRoute == ROUTE_SAVINGS_GOALS,
                onClick = onNavigateToSavingsGoals,
                icon = { Icon(Icons.Outlined.Savings, contentDescription = null) },
                colors = itemColors
            )

            NavigationDrawerItem(
                label = { Text("Reports & Analytics") },
                selected = currentRoute == TopLevelDestination.REPORTS.route,
                onClick = onNavigateToReports,
                icon = { Icon(Icons.Outlined.BarChart, contentDescription = null) },
                colors = itemColors
            )

            HorizontalDivider(color = tokens.subtleBorder)

            Text(
                text = "Preferences & App",
                style = MaterialTheme.typography.labelMedium,
                color = tokens.secondaryText,
                modifier = Modifier.padding(horizontal = Dimensions.spaceSmall, vertical = 4.dp)
            )

            NavigationDrawerItem(
                label = { Text("Settings, Privacy & About") },
                selected = currentRoute == "settings",
                onClick = onNavigateToSettings,
                icon = { Icon(Icons.Outlined.Settings, contentDescription = null) },
                colors = itemColors
            )

            Spacer(modifier = Modifier.weight(1f))
            HorizontalDivider(color = tokens.subtleBorder)

            Text(
                text = "WalletQ by SuBZeRo • Apache 2.0 • Offline-First",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.secondaryText,
                modifier = Modifier.padding(Dimensions.spaceSmall)
            )
        }
    }
}
