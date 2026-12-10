package com.walletq.feature.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.walletq.R
import com.walletq.core.designsystem.Dimensions
import com.walletq.core.designsystem.VibrantElectricBlue
import com.walletq.core.designsystem.VibrantEmerald
import com.walletq.core.designsystem.VibrantPurple
import com.walletq.core.designsystem.VibrantTurquoise
import com.walletq.core.designsystem.WalletQMotion
import com.walletq.core.designsystem.WalletQThemeTokens
import com.walletq.core.designsystem.component.WalletQCard
import com.walletq.core.designsystem.component.WalletQFilterChip
import com.walletq.core.designsystem.component.WalletQPrimaryButton
import com.walletq.core.designsystem.component.WalletQSecondaryButton
import com.walletq.core.designsystem.component.WalletQStatusBadge
import com.walletq.core.designsystem.component.WalletQStatusTone
import com.walletq.core.designsystem.component.WalletQTextField
import com.walletq.core.designsystem.rememberReducedMotion
import com.walletq.core.model.AccountType
import com.walletq.core.model.Currency
import com.walletq.core.model.ProfileType
import com.walletq.feature.accounts.components.AccountVisuals

@Composable
fun OnboardingScreen(
    onOnboardingCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OnboardingViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    OnboardingScreenContent(
        uiState = uiState,
        onGetStarted = viewModel::onGetStarted,
        onProfileTypeSelected = viewModel::onProfileTypeSelected,
        onProceedFromProfileType = viewModel::onProceedFromProfileType,
        onBackStep = viewModel::onBackStep,
        onProfileNameChanged = viewModel::onProfileNameChanged,
        onCustomTypeLabelChanged = viewModel::onCustomTypeLabelChanged,
        onProfileDescriptionChanged = viewModel::onProfileDescriptionChanged,
        onCurrencySelected = viewModel::onCurrencySelected,
        onSubmitProfileDetails = viewModel::submitProfileDetails,
        onAccountNameChanged = viewModel::onAccountNameChanged,
        onAccountTypeChanged = viewModel::onAccountTypeChanged,
        onOpeningBalanceChanged = viewModel::onOpeningBalanceChanged,
        onSkipAccountSetup = viewModel::skipAccountSetup,
        onSubmitOptionalAccount = viewModel::submitOptionalAccount,
        onContinueToWalletQ = { viewModel.completeOnboarding(onOnboardingCompleted) },
        modifier = modifier
    )
}

@Composable
fun OnboardingScreenContent(
    uiState: OnboardingUiState,
    onGetStarted: () -> Unit,
    onProfileTypeSelected: (ProfileType) -> Unit,
    onProceedFromProfileType: () -> Unit,
    onBackStep: () -> Unit,
    onProfileNameChanged: (String) -> Unit,
    onCustomTypeLabelChanged: (String) -> Unit,
    onProfileDescriptionChanged: (String) -> Unit,
    onCurrencySelected: (String) -> Unit,
    onSubmitProfileDetails: () -> Unit,
    onAccountNameChanged: (String) -> Unit,
    onAccountTypeChanged: (AccountType) -> Unit,
    onOpeningBalanceChanged: (String) -> Unit,
    onSkipAccountSetup: () -> Unit,
    onSubmitOptionalAccount: () -> Unit,
    onContinueToWalletQ: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = WalletQThemeTokens.colors
    val reducedMotion = rememberReducedMotion()

    Scaffold(
        containerColor = tokens.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = modifier.fillMaxSize()
    ) { innerPadding ->
        AnimatedContent(
            targetState = uiState.currentStep,
            transitionSpec = WalletQMotion.discreteValueTransition(reducedMotion),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.systemBars),
            label = "onboarding_step"
        ) { step ->
            when (step) {
                OnboardingStep.WELCOME -> WelcomeStep(onGetStarted = onGetStarted)
                OnboardingStep.CHOOSE_PROFILE_TYPE -> ChooseProfileTypeStep(
                    selectedType = uiState.selectedProfileType,
                    reducedMotion = reducedMotion,
                    onSelectType = onProfileTypeSelected,
                    onBack = onBackStep,
                    onContinue = onProceedFromProfileType
                )
                OnboardingStep.PROFILE_DETAILS -> ProfileDetailsStep(
                    uiState = uiState,
                    onBack = onBackStep,
                    onNameChanged = onProfileNameChanged,
                    onCustomLabelChanged = onCustomTypeLabelChanged,
                    onDescriptionChanged = onProfileDescriptionChanged,
                    onCurrencySelected = onCurrencySelected,
                    onSubmit = onSubmitProfileDetails
                )
                OnboardingStep.OPTIONAL_ACCOUNT -> OptionalAccountStep(
                    uiState = uiState,
                    onBack = onBackStep,
                    onAccountNameChanged = onAccountNameChanged,
                    onAccountTypeChanged = onAccountTypeChanged,
                    onOpeningBalanceChanged = onOpeningBalanceChanged,
                    onSkip = onSkipAccountSetup,
                    onSubmit = onSubmitOptionalAccount
                )
                OnboardingStep.COMPLETION -> CompletionStep(
                    uiState = uiState,
                    onContinue = onContinueToWalletQ
                )
            }
        }
    }
}

@Composable
private fun WelcomeStep(onGetStarted: () -> Unit) {
    val tokens = WalletQThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Dimensions.spaceLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(Dimensions.spaceMedium))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Box(
                modifier = Modifier.size(128.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(124.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    VibrantElectricBlue.copy(alpha = 0.24f),
                                    VibrantEmerald.copy(alpha = 0.10f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Image(
                    painter = painterResource(id = R.drawable.walletq_brand_icon),
                    contentDescription = "WalletQ app icon",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(112.dp)
                        .clip(RoundedCornerShape(26.dp))
                )
            }

            Text(
                text = "WalletQ",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )

            Text(
                text = "Take control of your money.",
                style = MaterialTheme.typography.headlineLarge,
                color = tokens.primaryText,
                textAlign = TextAlign.Center
            )

            Text(
                text = "One simple place to manage your personal, business, and custom financial profiles.",
                style = MaterialTheme.typography.bodyLarge,
                color = tokens.secondaryText,
                textAlign = TextAlign.Center
            )
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            WalletQCard(elevated = true) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = VibrantEmerald
                    )
                    Column {
                        Text(
                            text = "Private & Offline-First",
                            style = MaterialTheme.typography.titleSmall,
                            color = tokens.primaryText
                        )
                        Text(
                            text = "No registration, no cloud sync, and all records stay on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                }
            }

            WalletQPrimaryButton(
                text = "Get Started",
                onClick = onGetStarted,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ChooseProfileTypeStep(
    selectedType: ProfileType,
    reducedMotion: Boolean,
    onSelectType: (ProfileType) -> Unit,
    onBack: () -> Unit,
    onContinue: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Dimensions.spaceMedium),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Choose Profile Type",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.primaryText
            )
        }

        Text(
            text = "Select how you want to organize this financial workspace.",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.secondaryText
        )

        ProfileTypeCard(
            title = "Personal",
            description = "Individual money management with separate income, expenses, and accounts.",
            icon = Icons.Outlined.Person,
            accentColor = VibrantElectricBlue,
            selected = selectedType == ProfileType.PERSONAL,
            reducedMotion = reducedMotion,
            onClick = { onSelectType(ProfileType.PERSONAL) }
        )

        ProfileTypeCard(
            title = "Business",
            description = "Keep business accounts and transactions in a separate financial scope.",
            icon = Icons.Outlined.BusinessCenter,
            accentColor = VibrantPurple,
            selected = selectedType == ProfileType.BUSINESS,
            reducedMotion = reducedMotion,
            onClick = { onSelectType(ProfileType.BUSINESS) }
        )

        ProfileTypeCard(
            title = "Custom",
            description = "Define your own profile purpose with a custom label.",
            icon = Icons.Outlined.Tune,
            accentColor = VibrantTurquoise,
            selected = selectedType == ProfileType.CUSTOM,
            reducedMotion = reducedMotion,
            onClick = { onSelectType(ProfileType.CUSTOM) }
        )

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        WalletQPrimaryButton(
            text = "Continue",
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ProfileTypeCard(
    title: String,
    description: String,
    icon: ImageVector,
    accentColor: Color,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val borderColor by animateColorAsState(
        targetValue = if (selected) accentColor else tokens.subtleBorder,
        animationSpec = WalletQMotion.fastSpec(reducedMotion),
        label = "profile_card_border"
    )
    val scale by animateFloatAsState(
        targetValue = if (selected && !reducedMotion) 1.01f else 1f,
        animationSpec = WalletQMotion.fastSpec(reducedMotion),
        label = "profile_card_scale"
    )

    Card(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) tokens.elevatedSurface else tokens.surface
        ),
        border = BorderStroke(if (selected) 2.dp else Dimensions.cardBorderWidth, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Dimensions.cardPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.primaryText
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = tokens.secondaryText
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = "Selected",
                    tint = accentColor
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProfileDetailsStep(
    uiState: OnboardingUiState,
    onBack: () -> Unit,
    onNameChanged: (String) -> Unit,
    onCustomLabelChanged: (String) -> Unit,
    onDescriptionChanged: (String) -> Unit,
    onCurrencySelected: (String) -> Unit,
    onSubmit: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Dimensions.spaceMedium),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Profile Details",
                style = MaterialTheme.typography.titleLarge,
                color = tokens.primaryText
            )
        }

        WalletQStatusBadge(
            text = "Type: ${uiState.selectedProfileType.displayName}",
            tone = WalletQStatusTone.INFO
        )

        WalletQTextField(
            value = uiState.profileName,
            onValueChange = onNameChanged,
            label = "Profile Name",
            placeholder = "e.g., My Finances, Family Budget, Studio"
        )

        if (uiState.selectedProfileType == ProfileType.CUSTOM) {
            WalletQTextField(
                value = uiState.customTypeLabel,
                onValueChange = onCustomLabelChanged,
                label = "Custom Type Label",
                placeholder = "e.g., Freelance, Side Project, Trust"
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            Text(
                text = "Default Reporting Currency",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.secondaryText
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
                verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
            ) {
                Currency.SUPPORTED_CURRENCIES.forEach { currency ->
                    WalletQFilterChip(
                        selected = uiState.selectedCurrencyCode == currency.code,
                        label = "${currency.code} (${currency.symbol})",
                        onClick = { onCurrencySelected(currency.code) }
                    )
                }
            }
        }

        WalletQTextField(
            value = uiState.profileDescription,
            onValueChange = onDescriptionChanged,
            label = "Description (Optional)",
            placeholder = "Notes about this profile",
            singleLine = false
        )

        if (uiState.validationError != null) {
            Text(
                text = uiState.validationError,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.error
            )
        }

        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))

        WalletQPrimaryButton(
            text = "Save & Continue",
            onClick = onSubmit,
            isLoading = uiState.isSubmitting,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionalAccountStep(
    uiState: OnboardingUiState,
    onBack: () -> Unit,
    onAccountNameChanged: (String) -> Unit,
    onAccountTypeChanged: (AccountType) -> Unit,
    onOpeningBalanceChanged: (String) -> Unit,
    onSkip: () -> Unit,
    onSubmit: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val currency = Currency.findByCode(uiState.selectedCurrencyCode)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(Dimensions.spaceMedium),
        verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "Add First Account",
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.primaryText
                )
            }
            TextButton(onClick = onSkip) {
                Text("Skip")
            }
        }

        Text(
            text = "Optionally add a starting cash wallet, bank account, or credit card in ${currency.code}.",
            style = MaterialTheme.typography.bodyMedium,
            color = tokens.secondaryText
        )

        WalletQTextField(
            value = uiState.accountName,
            onValueChange = onAccountNameChanged,
            label = "Account Name",
            placeholder = "e.g., Cash Wallet, Main Bank"
        )

        Column(verticalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
            Text(
                text = "Account Type",
                style = MaterialTheme.typography.labelLarge,
                color = tokens.secondaryText
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall),
                verticalArrangement = Arrangement.spacedBy(Dimensions.spaceXSmall)
            ) {
                AccountVisuals.selectableAccountTypes.forEach { type ->
                    WalletQFilterChip(
                        selected = uiState.accountType == type,
                        label = type.displayName,
                        onClick = { onAccountTypeChanged(type) }
                    )
                }
            }
        }

        WalletQTextField(
            value = uiState.openingBalanceInput,
            onValueChange = onOpeningBalanceChanged,
            label = "Opening Balance (${currency.code})",
            prefix = { Text("${currency.symbol} ") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )

        if (uiState.validationError != null) {
            Text(
                text = uiState.validationError,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.error
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)
        ) {
            WalletQSecondaryButton(
                text = "Skip",
                onClick = onSkip,
                modifier = Modifier.weight(1f)
            )
            WalletQPrimaryButton(
                text = "Add Account",
                onClick = onSubmit,
                isLoading = uiState.isSubmitting,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CompletionStep(
    uiState: OnboardingUiState,
    onContinue: () -> Unit
) {
    val tokens = WalletQThemeTokens.colors
    val profile = uiState.createdProfile

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(Dimensions.spaceLarge),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Spacer(modifier = Modifier.height(Dimensions.spaceLarge))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Dimensions.spaceMedium)
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(VibrantEmerald.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = VibrantEmerald,
                    modifier = Modifier.size(48.dp)
                )
            }

            Text(
                text = "Your WalletQ is ready.",
                style = MaterialTheme.typography.headlineMedium,
                color = tokens.primaryText,
                textAlign = TextAlign.Center
            )

            if (profile != null) {
                WalletQCard(elevated = true) {
                    Text(
                        text = profile.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = tokens.primaryText
                    )
                    Spacer(modifier = Modifier.height(Dimensions.spaceXSmall))
                    Row(horizontalArrangement = Arrangement.spacedBy(Dimensions.spaceSmall)) {
                        WalletQStatusBadge(
                            text = profile.typeDisplayLabel,
                            tone = WalletQStatusTone.INFO
                        )
                        WalletQStatusBadge(
                            text = profile.defaultCurrencyCode,
                            tone = WalletQStatusTone.SUCCESS
                        )
                    }
                    if (uiState.createdAccountName != null) {
                        Spacer(modifier = Modifier.height(Dimensions.spaceSmall))
                        Text(
                            text = "Initial account created: ${uiState.createdAccountName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = tokens.secondaryText
                        )
                    }
                }
            }
        }

        WalletQPrimaryButton(
            text = "Continue to WalletQ",
            onClick = onContinue,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
