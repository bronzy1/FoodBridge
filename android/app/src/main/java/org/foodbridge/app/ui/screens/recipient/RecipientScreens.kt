package org.foodbridge.app.ui.screens.recipient

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.foodbridge.app.core.location.GeocoderService
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.LocalReducedMotion
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.models.ClaimDto
import org.foodbridge.app.data.models.RankedOfferDto
import org.foodbridge.app.ui.components.*

// ==========================================
// 12. RECIPIENT HOME DASHBOARD (ORG + INDIVIDUAL)
// ==========================================
private fun recipientPathwayFromNotes(notes: String?): String = when {
    notes.isNullOrBlank() -> "BOTH"
    notes.contains("[Pathway: INDIVIDUAL]", ignoreCase = true) -> "INDIVIDUAL"
    notes.contains("[Pathway: ORGANIZATION]", ignoreCase = true) -> "ORGANIZATION"
    else -> "BOTH"
}

private fun recipientPathwayLabel(code: String): String = when (code.uppercase()) {
    "INDIVIDUAL" -> "Individual"
    "ORGANIZATION" -> "Organization"
    else -> "Org + Individual"
}

private fun maskedPickupArea(address: String, hasAuthorizedClaim: Boolean, isMaskedDonor: Boolean): String {
    if (hasAuthorizedClaim || !isMaskedDonor) return address
    val parts = address.split(",").map { it.trim() }.filter { it.isNotBlank() }
    val area = if (parts.size >= 2) parts.takeLast(2).joinToString(", ") else address.ifBlank { "Approximate area" }
    return "Approx. $area (exact address hidden until claim)"
}

@Composable
fun RecipientHomeScreen(
    recipientViewModel: RecipientViewModel = viewModel(),
    onNavigateToFeed: () -> Unit,
    onNavigateToClaimDetail: (String) -> Unit,
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val isIndividualRecipient = RetrofitClient.userRole.equals("INDIVIDUAL_RECIPIENT", ignoreCase = true)
    val myClaims = uiState.myClaims
    var selectedClaimTab by remember { mutableIntStateOf(0) } // 0: Active, 1: Delivered, 2: All
    val displayTitle = if (isIndividualRecipient) {
        RetrofitClient.currentUserName.ifEmpty { "Individual Recipient" }
    } else {
        RetrofitClient.currentOrgName.ifEmpty { "Recipient Organization" }
    }

    LaunchedEffect(Unit) {
        recipientViewModel.loadDashboard()
    }

    val activeCount = remember(myClaims) {
        myClaims.count { it.claimStatus in listOf("CLAIMED", "PICKUP_SCHEDULED", "COLLECTED", "IN_TRANSIT") }
    }
    val deliveredPortions = remember(myClaims) {
        myClaims.filter { it.claimStatus == "DELIVERED" }.sumOf { it.claimedPortions }
    }
    val pendingPortions = remember(myClaims) {
        myClaims.filter { it.claimStatus in listOf("CLAIMED", "PICKUP_SCHEDULED", "COLLECTED", "IN_TRANSIT") }
            .sumOf { it.claimedPortions }
    }

    val filteredClaims = remember(myClaims, selectedClaimTab) {
        when (selectedClaimTab) {
            0 -> myClaims.filter { it.claimStatus in listOf("CLAIMED", "PICKUP_SCHEDULED", "COLLECTED", "IN_TRANSIT") }
            1 -> myClaims.filter { it.claimStatus == "DELIVERED" }
            else -> myClaims
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = if (isIndividualRecipient) "My Food Support" else "Recipient Portal",
                subtitle = displayTitle,
                currentRole = RetrofitClient.userRole.ifBlank { "RECIPIENT" },
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { recipientViewModel.loadDashboard() }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh claims",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isLoadingClaims && myClaims.isEmpty()) {
                StateLoadingView(message = "Loading your organization's claims...")
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    if (uiState.isOffline) {
                        item {
                            OfflineStatusBanner(
                                message = "Offline mode: showing cached claim records.",
                                onRetry = { recipientViewModel.loadDashboard() }
                            )
                        }
                    }

                    item {
                        val isDemo = RetrofitClient.sessionManager.currentSession?.isDemoOffline == true
                        if (isDemo) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Science,
                                        contentDescription = "Sample data",
                                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "Sample / Simulated Data — demo offers only.",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer
                                    )
                                }
                            }
                        }
                    }

                    uiState.claimsError?.let { err ->
                        item {
                            StateErrorView(
                                title = "Unable to load claims",
                                message = err,
                                onRetry = { recipientViewModel.loadDashboard() }
                            )
                        }
                    }

                    // Editorial Hero Welcome Panel, Primary CTA & Animated Metrics Strip
                    item {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            EditorialWelcomeHero(
                                eyebrow = if (isIndividualRecipient) "DIRECT INDIVIDUAL PATHWAY" else "ORGANIZATION RECIPIENT",
                                title = displayTitle,
                                subtitle = if (isIndividualRecipient) {
                                    "Request eligible surplus meals privately. Your identity and exact address are never shown in a public directory."
                                } else {
                                    "Browse rules-matched surplus donations, inspect pickups, and coordinate safe community distribution."
                                },
                                icon = if (isIndividualRecipient) Icons.Default.Person else Icons.Default.Storefront,
                                actionText = "Browse available surplus food",
                                actionIcon = Icons.Default.List,
                                onActionClick = onNavigateToFeed
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            EditorialStatStrip(
                                stats = listOf(
                                    EditorialStatItem(
                                        value = "$activeCount",
                                        label = "Active Claims",
                                        highlighted = true
                                    ),
                                    EditorialStatItem(
                                        value = "$deliveredPortions",
                                        label = "Delivered Portions",
                                        highlighted = true
                                    ),
                                    EditorialStatItem(
                                        value = "$pendingPortions",
                                        label = "Awaiting Pickup"
                                    )
                                )
                            )
                        }
                    }

                    // Privacy & Consent Notice (FR-13)
                    item {
                        RecipientPrivacyNoticeBanner()
                    }

                    // Safety Assurance Callout
                    item {
                        SafetyDisclaimerCard(compact = true)
                    }

                    // Claims Section Header with Editorial Tabs
                    item {
                        SectionHeader(
                            title = if (isIndividualRecipient) "My Requests & Deliveries" else "My Organization Claims",
                            subtitle = "Track pickup coordination and physical handover checks",
                            actionText = "Find Food",
                            onActionClick = onNavigateToFeed
                        )
                    }

                    item {
                        EditorialSegmentedTabs(
                            options = listOf(
                                "Active ($activeCount)",
                                "Delivered (${myClaims.count { it.claimStatus == "DELIVERED" }})",
                                "All (${myClaims.size})"
                            ),
                            selectedIndex = selectedClaimTab,
                            onSelect = { selectedClaimTab = it }
                        )
                    }

                    if (filteredClaims.isEmpty()) {
                        item {
                            StateEmptyView(
                                icon = Icons.Default.VolunteerActivism,
                                title = if (selectedClaimTab == 0) "No Active Claims" else "No Claims in this Category",
                                message = if (selectedClaimTab == 0)
                                    "You have no food currently awaiting pickup. Browse available surplus offers matched for your organization."
                                else
                                    "No claims matching the selected filter.",
                                actionLabel = if (selectedClaimTab == 0) "Browse Available Food" else null,
                                onAction = if (selectedClaimTab == 0) onNavigateToFeed else null
                            )
                        }
                    } else {
                        items(filteredClaims, key = { it.id }) { claim ->
                            RecipientClaimCard(
                                claim = claim,
                                onViewDetail = { onNavigateToClaimDetail(claim.id) }
                            )
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(60.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipientClaimCard(
    claim: ClaimDto,
    onViewDetail: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onViewDetail() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.5.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(claim.claimStatus)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = "${claim.claimedPortions} Portions (${String.format("%.1f", claim.claimedPortions * 0.40)} kg)",
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        fontSize = 11.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = claim.donationTitle ?: "Surplus Food Rescue",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Transport: ${claim.transportMode.replace("_", " ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when (claim.claimStatus) {
                        "DELIVERED" -> "Delivered & Verified"
                        "REJECTED" -> "Handover Rejected"
                        else -> "Created: ${TimeUtils.formatShortDisplay(claim.createdAt)}"
                    },
                    fontSize = 12.sp,
                    color = when (claim.claimStatus) {
                        "DELIVERED" -> MaterialTheme.colorScheme.primary
                        "REJECTED" -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.tertiary
                    },
                    fontWeight = FontWeight.SemiBold
                )

                TextButton(
                    onClick = onViewDetail,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(
                        text = if (claim.claimStatus == "DELIVERED") "View Receipt" else "Coordinate / Inspect",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

// ==========================================
// 13. AVAILABLE FOOD DISCOVERY FEED
// ==========================================
@Composable
fun AvailableFoodFeedScreen(
    recipientViewModel: RecipientViewModel = viewModel(),
    onNavigateToOffer: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val filteredOffers = uiState.filteredOffers
    var isMapMode by remember { mutableStateOf(false) }
    val reducedMotion = LocalReducedMotion.current

    LaunchedEffect(Unit) {
        recipientViewModel.loadRankedOffers()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Discover Surplus Food",
                subtitle = if (isMapMode) "Approximate Area Map" else "List-first • Rules-based matching",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                actions = {
                    IconButton(onClick = { recipientViewModel.loadRankedOffers(isRefresh = true) }) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Refresh offers",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (uiState.isLoadingOffers && uiState.rankedOffers.isEmpty()) {
                StateLoadingView(message = "Computing priority food offers...")
            } else {
                // Top Filter & Mode Controls
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (uiState.isOffline) {
                        OfflineStatusBanner(
                            message = "Offline mode: showing cached offers.",
                            onRetry = { recipientViewModel.loadRankedOffers(isRefresh = true) }
                        )
                    }

                    uiState.offersError?.let { err ->
                        StateErrorView(
                            title = "Unable to load ranked offers",
                            message = err,
                            onRetry = { recipientViewModel.loadRankedOffers(isRefresh = true) }
                        )
                    }

                    EditorialSegmentedTabs(
                        options = listOf("Ranked List (${filteredOffers.size})", "Map Discovery"),
                        selectedIndex = if (isMapMode) 1 else 0,
                        onSelect = { idx ->
                            isMapMode = (idx == 1)
                            if (isMapMode && uiState.selectedMapOfferId == null && filteredOffers.isNotEmpty()) {
                                recipientViewModel.selectMapOffer(filteredOffers.first().donation.id)
                            }
                        }
                    )

                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = { recipientViewModel.updateSearchQuery(it) },
                        placeholder = { Text("Search by food item or donor...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { recipientViewModel.updateSearchQuery("") }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outline
                        )
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.filterVegOnly,
                            onClick = { recipientViewModel.toggleVegFilter() },
                            label = { Text("Veg Only", fontSize = 12.sp) },
                            leadingIcon = {
                                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = uiState.filterDeadlineHours == 2,
                            onClick = {
                                recipientViewModel.setDeadlineFilter(if (uiState.filterDeadlineHours == 2) null else 2)
                            },
                            label = { Text("Deadline < 2h", fontSize = 12.sp) },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.tertiary,
                                    modifier = Modifier.size(14.dp)
                                )
                            },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = uiState.filterDeadlineHours == 6,
                            onClick = {
                                recipientViewModel.setDeadlineFilter(if (uiState.filterDeadlineHours == 6) null else 6)
                            },
                            label = { Text("< 6h", fontSize = 12.sp) },
                            modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                        )
                    }

                    // Food type & pathway filters
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val filterItems = listOf(
                            Triple("All Food", uiState.filterFoodType == "ALL") { recipientViewModel.setFoodTypeFilter("ALL") },
                            Triple("Meals", uiState.filterFoodType == "COOKED_MEALS") { recipientViewModel.setFoodTypeFilter("COOKED_MEALS") },
                            Triple("Bakery", uiState.filterFoodType == "BAKERY") { recipientViewModel.setFoodTypeFilter("BAKERY") },
                            Triple("Packaged", uiState.filterFoodType == "PACKAGED_DRY") { recipientViewModel.setFoodTypeFilter("PACKAGED_DRY") },
                            Triple("Org Pathway", uiState.filterPathway == "ORGANIZATION") {
                                recipientViewModel.setPathwayFilter(if (uiState.filterPathway == "ORGANIZATION") "ALL" else "ORGANIZATION")
                            },
                            Triple("Individual Pathway", uiState.filterPathway == "INDIVIDUAL") {
                                recipientViewModel.setPathwayFilter(if (uiState.filterPathway == "INDIVIDUAL") "ALL" else "INDIVIDUAL")
                            }
                        )
                        items(filterItems, key = { it.first }) { (label, selected, onClick) ->
                            FilterChip(
                                selected = selected,
                                onClick = onClick,
                                label = { Text(label, fontSize = 11.5.sp) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }

                if (filteredOffers.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                        StateEmptyView(
                            icon = Icons.Default.SearchOff,
                            title = "No Matching Food Offers",
                            message = "No active surplus listings match your current filters or storage/dietary eligibility. Check back soon."
                        )
                    }
                } else if (isMapMode) {
                    val mapPins = remember(filteredOffers) {
                        filteredOffers.map { offer ->
                            val masked = offer.donation.donorType == "INDIVIDUAL" ||
                                offer.donation.isLocationMasked ||
                                offer.donation.pickupAddress.contains("Approximate", ignoreCase = true)
                            DiscoveryMapPin(
                                id = offer.donation.id,
                                title = offer.donation.title,
                                subtitle = "${offer.donation.availableQuantity.toInt()} ${offer.donation.unit.lowercase()} • ${offer.distanceKm} km",
                                latitude = offer.donation.latitude,
                                longitude = offer.donation.longitude,
                                isPrivacyMasked = masked,
                                isUrgent = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp) < 2.0
                            )
                        }
                    }
                    val selectedOffer = filteredOffers.find { it.donation.id == uiState.selectedMapOfferId }
                        ?: filteredOffers.firstOrNull()

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        FoodBridgeDiscoveryMap(
                            pins = mapPins,
                            selectedPinId = selectedOffer?.donation?.id,
                            onPinSelected = { recipientViewModel.selectMapOffer(it) },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(bottom = if (selectedOffer != null) 186.dp else 12.dp)
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = selectedOffer != null,
                            enter = if (reducedMotion) fadeIn() else fadeIn() + slideInVertically { it / 2 },
                            exit = if (reducedMotion) fadeOut() else fadeOut() + slideOutVertically { it / 2 },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 10.dp)
                        ) {
                            selectedOffer?.let { offer ->
                                val isMasked = offer.donation.donorType == "INDIVIDUAL" || offer.donation.isLocationMasked
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(18.dp),
                                    border = CardDefaults.outlinedCardBorder().copy(
                                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                                    ),
                                    tonalElevation = 2.dp,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(16.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Match ${(offer.score * 100).toInt()}% • ${offer.distanceKm} km (${offer.estimatedTransitMinutes}m)",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            UrgencyBadge(hoursLeft = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp))
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = offer.donation.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = if (isMasked) {
                                                "${offer.donation.donorDisplayLabel ?: "Household Donor"} • Exact address revealed after claim"
                                            } else {
                                                "${offer.donation.donorDisplayLabel ?: offer.donation.donorOrgName ?: "Donor"} • ${offer.donation.pickupAddress}"
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(10.dp))
                                        EditorialPillButton(
                                            text = "Inspect & Claim (${offer.donation.availableQuantity.toInt()} ${offer.donation.unit.lowercase()})",
                                            icon = Icons.AutoMirrored.Filled.ArrowForward,
                                            onClick = { onNavigateToOffer(offer.donation.id) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            RecipientPrivacyNoticeBanner(compact = true)
                        }

                        // Explainable "Suggested match" card (§9, FR-15, §20 — strictly rules-based, NEVER AI)
                        filteredOffers.firstOrNull()?.let { topOffer ->
                            item {
                                SuggestedMatchCard(
                                    offer = topOffer,
                                    onInspectClick = { onNavigateToOffer(topOffer.donation.id) }
                                )
                            }
                        }

                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${filteredOffers.size} Available Offers",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = "Rules-based order",
                                    fontSize = 11.5.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        items(filteredOffers, key = { it.donation.id }) { offer ->
                            RankedOfferCard(
                                offer = offer,
                                onClick = { onNavigateToOffer(offer.donation.id) }
                            )
                        }

                        item {
                            Spacer(modifier = Modifier.height(36.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RecipientPrivacyNoticeBanner(
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(if (compact) 10.dp else 12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Lock,
                contentDescription = "Privacy protected",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = if (compact) {
                    "Exact addresses & contacts stay hidden until claim confirmation. No public individual directory."
                } else {
                    "Privacy & consent (FR-13): exact donor and individual recipient addresses/contacts remain masked until an authorized claim or task is confirmed. FoodBridge has no public directory of individuals."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                lineHeight = 16.sp
            )
        }
    }
}

@Composable
fun SuggestedMatchCard(
    offer: RankedOfferDto,
    onInspectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hoursLeft = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp)
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "Suggested match • Rules-based",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
                Text(
                    text = "${(offer.score * 100).toInt()}% fit",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = offer.donation.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Deterministic weights (not AI): Distance/feasibility 35% • Urgency 30% • Quantity/capacity fit 25% • Preference 10%",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 15.sp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                UrgencyBadge(hoursLeft = hoursLeft)
                TextButton(
                    onClick = onInspectClick,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text("Review Match", fontWeight = FontWeight.Bold)
                    Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

@Composable
fun RankedOfferCard(offer: RankedOfferDto, onClick: () -> Unit) {
    val hoursLeft = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp)
    val isMasked = offer.donation.donorType == "INDIVIDUAL" || offer.donation.isLocationMasked
    val pathwayLabel = recipientPathwayLabel(recipientPathwayFromNotes(offer.donation.additionalNotes))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(12.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(
                                if (offer.donation.vegNonVeg == "VEG") MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.error
                            )
                    )
                    Text(
                        text = "${offer.distanceKm} km • Rules ${(offer.score * 100).toInt()}%",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                UrgencyBadge(hoursLeft = hoursLeft)
            }

            Text(
                text = offer.donation.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = "${offer.donation.donorDisplayLabel ?: offer.donation.donorOrgName ?: "Donor"} • ${
                    maskedPickupArea(offer.donation.pickupAddress, hasAuthorizedClaim = false, isMaskedDonor = isMasked)
                }",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${offer.donation.availableQuantity.toInt()} ${offer.donation.unit.lowercase()}",
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 12.5.sp
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = pathwayLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    StorageConditionBadge(offer.donation.storageConditionDeclared)
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Window: ${TimeUtils.formatShortDisplay(offer.donation.consumeByTimestamp)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Review →",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ==========================================
// 14. DONATION DETAIL & CLAIM SCREEN
// ==========================================
@Composable
fun DonationDetailClaimScreen(
    donationId: String,
    recipientViewModel: RecipientViewModel = viewModel(),
    onNavigateToClaimQuantity: (String) -> Unit,
    onNavigateToExplanation: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val donation = uiState.selectedDonation
    val offer = uiState.selectedOffer

    LaunchedEffect(donationId) {
        recipientViewModel.loadOfferDetail(donationId)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Donation Offer",
                subtitle = "Safety & Pickup Details",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        },
        bottomBar = {
            val isClaimableState = donation != null &&
                donation.availableQuantity > 0 &&
                donation.state !in listOf("EXPIRED", "CANCELLED", "FLAGGED", "REJECTED")
            if (isClaimableState) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .navigationBarsPadding()
                            .padding(16.dp)
                    ) {
                        Button(
                            onClick = { onNavigateToClaimQuantity(donationId) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            val isIndRec = RetrofitClient.userRole.equals("INDIVIDUAL_RECIPIENT", ignoreCase = true)
                            Text(
                                if (isIndRec) "Request Portions" else "Claim Portions for Organization",
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (uiState.isLoadingDetail && donation == null) {
                StateLoadingView(message = "Loading offer details...")
            } else if (uiState.offersError != null && donation == null) {
                StateErrorView(
                    title = "Offer Unavailable",
                    message = uiState.offersError ?: "Unable to fetch offer.",
                    onRetry = { recipientViewModel.loadOfferDetail(donationId) }
                )
            } else if (donation == null) {
                StateEmptyView(
                    icon = Icons.Default.SearchOff,
                    title = "Offer Not Found",
                    message = "This donation may have been fully claimed or cancelled.",
                    actionLabel = "Back to Feed",
                    onAction = onNavigateBack
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(donation.state)
                    UrgencyBadge(hoursLeft = TimeUtils.hoursRemainingFromNow(donation.consumeByTimestamp))
                }

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = donation.title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    text = "Donated by ${donation.donorDisplayLabel ?: donation.donorOrgName ?: "Verified Donor"}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (offer != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Match Score ${(offer.score * 100).toInt()}% • ${offer.distanceKm} km • ~${offer.estimatedTransitMinutes} min transit",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                EditorialStatStrip(
                    stats = listOf(
                        EditorialStatItem(
                            value = "${donation.availableQuantity.toInt()} ${donation.unit}",
                            label = "Available to Claim",
                            highlighted = true
                        ),
                        EditorialStatItem(
                            value = "${String.format("%.1f", donation.availableQuantity * 0.40)} kg",
                            label = "Estimated Weight"
                        ),
                        EditorialStatItem(
                            value = offer?.let { "${it.distanceKm} km" } ?: "Trivandrum",
                            label = "Est. Distance"
                        )
                    )
                )

                Spacer(modifier = Modifier.height(14.dp))

                val isPrivacyMasked = donation.donorType == "INDIVIDUAL" || donation.isLocationMasked
                Text(
                    text = if (isPrivacyMasked) "Approximate Pickup Area (500m Privacy Zone)" else "Pickup Location Preview",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(8.dp))
                FoodBridgeDiscoveryMap(
                    pins = listOf(
                        DiscoveryMapPin(
                            id = donation.id,
                            title = donation.title,
                            subtitle = donation.pickupAddress,
                            latitude = donation.latitude,
                            longitude = donation.longitude,
                            isPrivacyMasked = isPrivacyMasked,
                            isUrgent = TimeUtils.hoursRemainingFromNow(donation.consumeByTimestamp) < 2.0
                        )
                    ),
                    selectedPinId = donation.id,
                    onPinSelected = {},
                    modifier = Modifier.height(170.dp)
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedButton(
                    onClick = { onNavigateToExplanation(donationId) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Why is this offered to our organization?",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                Text("Logistics & Safety Specifications", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(8.dp))

                DetailRow("Food Source", donation.foodSourceDisplayLabel())
                if (donation.foodSourceType == "PACKAGED_UNOPENED") {
                    DetailRow("Original Seal", if (donation.isUnopenedPackaged == true) "Sealed & Unopened" else "Check on inspection")
                }
                DetailRow("Dietary Type", if (donation.vegNonVeg == "VEG") "Vegetarian (Veg)" else "Non-Vegetarian")
                DetailRow("Holding Storage", donation.storageConditionDeclared)
                DetailRow("Declared Allergens", donation.allergensDeclared.joinToString(", ").ifEmpty { "None declared" })
                DetailRow("Pickup Address", maskedPickupArea(donation.pickupAddress, hasAuthorizedClaim = false, isMaskedDonor = isPrivacyMasked))
                DetailRow("Consume-by Deadline", TimeUtils.formatShortDisplay(donation.consumeByTimestamp))

                Spacer(modifier = Modifier.height(14.dp))
                var showReportDialog by remember { mutableStateOf(false) }
                var selectedFlagType by remember { mutableStateOf("FOOD_SAFETY_CONCERN") }
                var reportDescription by remember { mutableStateOf("") }

                LaunchedEffect(uiState.reportSuccessMessage) {
                    if (uiState.reportSuccessMessage != null) {
                        showReportDialog = false
                    }
                }

                uiState.reportSuccessMessage?.let { msg ->
                    SemanticActionBanner(message = msg)
                    Spacer(modifier = Modifier.height(10.dp))
                }

                EditorialOutlinedButton(
                    text = "Report Safety Concern",
                    icon = Icons.Default.Flag,
                    isDestructive = true,
                    onClick = {
                        recipientViewModel.resetReportFlags()
                        showReportDialog = true
                    }
                )

                if (showReportDialog) {
                    AlertDialog(
                        onDismissRequest = { showReportDialog = false },
                        title = { Text("Report Food Safety Concern", fontWeight = FontWeight.Bold) },
                        text = {
                            Column {
                                Text(
                                    "Flagging removes this offer from matching until verified by a Food Safety Officer.",
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                listOf(
                                    "FOOD_SAFETY_CONCERN" to "Food Quality / Freshness Concern",
                                    "TEMPERATURE_CONCERN" to "Unsafe Storage Temperature",
                                    "MISLABELED_ALLERGENS" to "Unclear Allergens or Source",
                                    "DAMAGED_PACKAGING" to "Broken / Opened Package Seal"
                                ).forEach { (code, label) ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedFlagType = code }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        RadioButton(selected = selectedFlagType == code, onClick = { selectedFlagType = code })
                                        Text(label, fontSize = 12.sp)
                                    }
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = reportDescription,
                                    onValueChange = { reportDescription = it },
                                    label = { Text("Describe the concern") },
                                    modifier = Modifier.fillMaxWidth(),
                                    minLines = 2
                                )
                                uiState.reportError?.let { rErr ->
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(rErr, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                onClick = {
                                    recipientViewModel.reportSafetyConcern(
                                        donationId = donation.id,
                                        flagType = selectedFlagType,
                                        severity = "HIGH",
                                        description = reportDescription
                                    )
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                enabled = !uiState.isSubmittingReport,
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            ) {
                                Text("Submit Report", fontWeight = FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showReportDialog = false }) { Text("Cancel") }
                        }
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                SafetyDisclaimerCard()

                Spacer(modifier = Modifier.height(40.dp))
            }
        }
    }
}

// ==========================================
// 15. RANKING TRANSPARENCY (EXPLAINABILITY)
// ==========================================
@Composable
fun RankedOfferExplanationScreen(
    donationId: String,
    recipientViewModel: RecipientViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val offer = uiState.selectedOffer

    LaunchedEffect(donationId) {
        if (offer == null || offer.donation.id != donationId) {
            recipientViewModel.loadOfferDetail(donationId)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Rules-Based Match",
                subtitle = "Transparent weights (not AI)",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (uiState.isLoadingDetail && offer == null) {
                StateLoadingView(message = "Loading ranking breakdown...")
            } else if (offer == null) {
                StateEmptyView(
                    icon = Icons.Default.Analytics,
                    title = "Ranking Details Unavailable",
                    message = "Unable to locate rules-based match metadata for this offer.",
                    actionLabel = "Back",
                    onAction = onNavigateBack
                )
            } else {
                Text(
                    text = "Rules-Based Matching Breakdown",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "FoodBridge uses deterministic, auditable rules — NOT AI or black-box prediction — to rank eligible offers after hard safety/pathway checks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    lineHeight = 19.sp
                )

                Spacer(modifier = Modifier.height(14.dp))

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "PRD v2.0 Deterministic Weights",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        DetailRow("Pickup feasibility / distance", "35%")
                        DetailRow("Urgency (consume-by window)", "30%")
                        DetailRow("Quantity / capacity fit", "25%")
                        DetailRow("Recipient preference", "10%")
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "Composite Score: ${(offer.score * 100).toInt()}% (Round #${offer.rescueRound})",
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = offer.explanationText,
                            fontSize = 12.5.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            lineHeight = 17.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Text("Weighted Scoring Breakdown", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(10.dp))

                offer.factorBreakdown.forEach { (key, scoreValue) ->
                    val weight = offer.effectiveWeights[key]
                    val label = key.split("_").joinToString(" ") { part ->
                        part.replaceFirstChar { ch -> ch.uppercase() }
                    }
                    val weightLabel = if (weight != null) " (Weight ${String.format("%.2f", weight)})" else ""
                    val subtitle = when (key) {
                        "time_feasibility" -> "Estimated transit: ${offer.estimatedTransitMinutes} min (${offer.distanceKm} km)"
                        "unmet_demand" -> "Based on daily expected meal demand vs. received today"
                        "fairness" -> "Rotation fairness across recent 7-day distributions"
                        "diet_fit" -> "Dietary & food category compatibility"
                        "storage_headroom" -> "Cold/ambient storage capacity check"
                        "reliability" -> "Historical claim completion consistency"
                        else -> "Deterministic RescuePriorityEngine factor"
                    }
                    ScoringFactorRow(
                        name = "$label$weightLabel",
                        score = scoreValue.toFloat().coerceIn(0f, 1f),
                        subtitle = subtitle
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))
                SafetyDisclaimerCard(compact = true)
            }
        }
    }
}

@Composable
private fun ScoringFactorRow(name: String, score: Float, subtitle: String) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(10.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        )
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                Text("${(score * 100).toInt()}%", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary, fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.height(4.dp))
            EditorialAnimatedProgressBar(
                progress = score,
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.primaryContainer
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ==========================================
// 16. PARTIAL CLAIM QUANTITY SELECTOR
// ==========================================
@Composable
fun PartialClaimSelectorScreen(
    donationId: String,
    recipientViewModel: RecipientViewModel = viewModel(),
    onClaimSuccess: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val donation = uiState.selectedDonation
    val maxAvailable = (donation?.availableQuantity?.toInt() ?: 0).coerceAtLeast(0)

    var claimedPortions by remember(donationId) { mutableIntStateOf(1) }
    var initializedForMax by remember(donationId) { mutableStateOf(false) }
    var transportMode by remember { mutableStateOf("RECIPIENT_PICKUP") }

    LaunchedEffect(donationId) {
        recipientViewModel.resetClaimFlags()
        recipientViewModel.loadOfferDetail(donationId)
    }

    LaunchedEffect(maxAvailable) {
        if (maxAvailable > 0) {
            if (!initializedForMax) {
                claimedPortions = minOf(40, maxAvailable)
                initializedForMax = true
            } else if (claimedPortions > maxAvailable) {
                claimedPortions = maxAvailable
            }
        }
    }

    LaunchedEffect(uiState.createdClaim) {
        val created = uiState.createdClaim ?: return@LaunchedEffect
        recipientViewModel.resetClaimFlags()
        onClaimSuccess(created.id)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Select Claim Quantity",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (uiState.isLoadingDetail && donation == null) {
                StateLoadingView(message = "Checking remaining available portions...")
            } else if (donation == null) {
                StateEmptyView(
                    icon = Icons.Default.SearchOff,
                    title = "Donation Unavailable",
                    message = "Could not load remaining quantity for this listing.",
                    actionLabel = "Back",
                    onAction = onNavigateBack
                )
            } else if (maxAvailable <= 0) {
                StateEmptyView(
                    icon = Icons.Default.Inventory2,
                    title = "Fully Claimed",
                    message = "All portions of '${donation.title}' have already been allocated.",
                    actionLabel = "Browse Other Offers",
                    onAction = onNavigateBack
                )
            } else {
                Text(
                    text = "How Many Portions Do You Need?",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                Text(
                    text = "Partial claiming lets multiple verified organizations share surplus without overallocation.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = "$claimedPortions ${donation.unit}",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Approx. ${String.format("%.1f", claimedPortions * 0.40)} kg • Max available: $maxAvailable",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(16.dp))

                if (maxAvailable > 1) {
                    Slider(
                        value = claimedPortions.toFloat().coerceIn(1f, maxAvailable.toFloat()),
                        onValueChange = {
                            claimedPortions = it.toInt().coerceIn(1, maxAvailable)
                            recipientViewModel.clearErrors()
                        },
                        valueRange = 1f..maxAvailable.toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.primaryContainer
                        )
                    )
                }

                // Stepper + Presets
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = { if (claimedPortions > 1) claimedPortions-- },
                        enabled = claimedPortions > 1
                    ) {
                        Icon(Icons.Default.Remove, contentDescription = "Decrease quantity")
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    listOf(10, 25, 40, maxAvailable).distinct().filter { it in 1..maxAvailable }.forEach { qty ->
                        OutlinedButton(
                            onClick = {
                                claimedPortions = qty
                                recipientViewModel.clearErrors()
                            },
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier.padding(horizontal = 3.dp)
                        ) {
                            Text(if (qty == maxAvailable) "All ($qty)" else "$qty", fontSize = 12.sp)
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    FilledTonalIconButton(
                        onClick = { if (claimedPortions < maxAvailable) claimedPortions++ },
                        enabled = claimedPortions < maxAvailable
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Increase quantity")
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Transport Mode Selection
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text("Collection & Transport Mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))

                    val transportOptions = buildList {
                        add(Pair("RECIPIENT_PICKUP", "Organization Vehicle (Direct Pickup)"))
                        add(Pair("VOLUNTEER_ASSISTED", "Volunteer-Assisted Delivery"))
                        if (donation.donorDropoffPossible) {
                            add(Pair("DONOR_DROPOFF", "Donor Drop-off Delivery"))
                        }
                    }

                    transportOptions.forEach { (mode, label) ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { transportMode = mode },
                            colors = CardDefaults.cardColors(
                                containerColor = if (transportMode == mode) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surface
                                }
                            ),
                            shape = RoundedCornerShape(10.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(
                                    if (transportMode == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                )
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = transportMode == mode,
                                    onClick = { transportMode = mode },
                                    colors = RadioButtonDefaults.colors(selectedColor = MaterialTheme.colorScheme.primary)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            }
                        }
                    }
                }

                uiState.claimError?.let { err ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.ErrorOutline, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        recipientViewModel.submitClaim(
                            donationId = donationId,
                            portions = claimedPortions,
                            maxAvailable = maxAvailable,
                            transportMode = transportMode
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !uiState.isSubmittingClaim && claimedPortions in 1..maxAvailable
                ) {
                    if (uiState.isSubmittingClaim) {
                        CircularProgressIndicator(
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Confirm Claim for $claimedPortions Portions", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

// ==========================================
// 17. PICKUP COORDINATION SCREEN
// ==========================================
@Composable
fun PickupCoordinationScreen(
    claimId: String,
    recipientViewModel: RecipientViewModel = viewModel(),
    onNavigateToInspection: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    val claim = uiState.selectedClaim
    val donation = uiState.selectedDonation

    LaunchedEffect(claimId) {
        recipientViewModel.loadClaimDetail(claimId)
        recipientViewModel.loadBatchesAndGroups()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Pickup Coordination",
                subtitle = "Claim #${claimId.take(8)}",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            if (claim == null) {
                StateLoadingView(message = "Loading pickup coordination details...")
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(claim.claimStatus)
                    Text(
                        text = "${claim.claimedPortions} Portions",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = claim.donationTitle ?: donation?.title ?: "Surplus Food Claim",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Coordinate collection from donor and prepare insulated transport containers.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Spacer(modifier = Modifier.height(18.dp))

                val context = LocalContext.current
                val pickupLat = donation?.latitude ?: 8.5022
                val pickupLon = donation?.longitude ?: 76.9522
                Text(
                    text = "Pickup Route Map",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(8.dp))
                FoodBridgeRouteMap(
                    pickupLat = pickupLat,
                    pickupLon = pickupLon,
                    pickupLabel = donation?.pickupAddress ?: "Donor Pickup Point",
                    dropoffLat = 8.5205,
                    dropoffLon = 76.9428,
                    dropoffLabel = claim.recipientOrgName ?: "Recipient Shelter",
                    onNavigateExternal = {
                        GeocoderService.openExternalNavigation(
                            context = context,
                            lat = pickupLat,
                            lon = pickupLon,
                            label = donation?.pickupAddress ?: "FoodBridge Pickup"
                        )
                    }
                )

                Spacer(modifier = Modifier.height(16.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    shape = RoundedCornerShape(14.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Pickup Route & Allocation Details", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                        Spacer(modifier = Modifier.height(10.dp))

                        DetailRow(
                            if (donation?.donorType == "INDIVIDUAL") "Donor" else "Donor Organization",
                            donation?.donorDisplayLabel ?: donation?.donorOrgName ?: "Verified Donor"
                        )
                        DetailRow("Pickup Location", donation?.pickupAddress ?: "See donor listing")
                        DetailRow("Recipient Organization", claim.recipientOrgName ?: RetrofitClient.currentOrgName.ifEmpty { "Your Organization" })
                        DetailRow("Transport Mode", claim.transportMode.replace("_", " "))
                        DetailRow("Consume-by Deadline", TimeUtils.formatShortDisplay(donation?.consumeByTimestamp))
                        if (claim.handoverVerifiedAt != null) {
                            DetailRow("Handover Verified", TimeUtils.formatShortDisplay(claim.handoverVerifiedAt))
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    shape = RoundedCornerShape(12.dp),
                    border = CardDefaults.outlinedCardBorder().copy(
                        brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                    )
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Transport Container Guidelines",
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Use insulated stainless steel warming chafers (>60°C for hot meals) or cold packs (<4°C for refrigerated items) during transit.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            lineHeight = 16.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(28.dp))

                if (claim.claimStatus != "DELIVERED" && claim.claimStatus != "REJECTED") {
                    Button(
                        onClick = { onNavigateToInspection(claimId) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.VerifiedUser, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Proceed to Physical Handover Inspection", fontWeight = FontWeight.Bold)
                    }
                } else {
                    if (claim.claimStatus == "DELIVERED") {
                        SemanticActionBanner(message = "Handover accepted and verified.")
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Handover rejected: ${claim.rejectionReason ?: "Safety flag recorded"}",
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }

                    if (claim.claimStatus == "DELIVERED") {
                        Spacer(modifier = Modifier.height(18.dp))
                        val batchesForClaim = uiState.distributionBatches.filter { it.allocationId == claim.id }
                        val batchedQty = batchesForClaim.sumOf { it.quantityDistributed }
                        val maxCeiling = if (claim.deliveredQuantity > 0) claim.deliveredQuantity else claim.claimedQuantity
                        val remainingToBatch = (maxCeiling - batchedQty).coerceAtLeast(0.0).toInt()
                        var selectedGroupId by remember(uiState.recipientGroups) {
                            mutableStateOf(uiState.recipientGroups.firstOrNull()?.id ?: "")
                        }
                        var batchQtyText by remember(remainingToBatch) {
                            mutableStateOf(remainingToBatch.coerceAtLeast(1).toString())
                        }
                        var batchNotes by remember { mutableStateOf("") }

                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Organize Distribution Batches",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.semantics { heading() }
                                )
                                Text(
                                    text = "Assign received portions to your kitchen units or outreach points (${remainingToBatch} left to allocate).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                uiState.batchError?.let { err ->
                                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                }
                                uiState.batchSuccessMessage?.let { ok ->
                                    SemanticActionBanner(message = ok)
                                }

                                if (uiState.recipientGroups.isNotEmpty() && remainingToBatch > 0) {
                                    Text("Community Point", style = MaterialTheme.typography.labelMedium)
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        uiState.recipientGroups.take(4).forEach { grp ->
                                            val isSelected = selectedGroupId == grp.id
                                            Surface(
                                                onClick = { selectedGroupId = grp.id },
                                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                                shape = RoundedCornerShape(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    RadioButton(selected = isSelected, onClick = { selectedGroupId = grp.id })
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Column {
                                                        Text(grp.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                                        Text(grp.areaLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = batchQtyText,
                                        onValueChange = { batchQtyText = it.filter { ch -> ch.isDigit() } },
                                        label = { Text("Portions for this batch (Max $remainingToBatch)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = batchNotes,
                                        onValueChange = { batchNotes = it },
                                        label = { Text("Serving / storage notes (optional)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    EditorialPillButton(
                                        text = "Log Community Batch",
                                        icon = Icons.Default.AddCircleOutline,
                                        isLoading = uiState.isSubmittingBatch,
                                        enabled = !uiState.isSubmittingBatch && selectedGroupId.isNotBlank(),
                                        onClick = {
                                            recipientViewModel.submitDistributionBatch(
                                                allocationId = claim.id,
                                                recipientGroupId = selectedGroupId,
                                                quantityText = batchQtyText,
                                                notes = batchNotes
                                            )
                                        }
                                    )
                                }

                                if (batchesForClaim.isNotEmpty()) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                                    Text("Logged Distribution Batches", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                    batchesForClaim.forEach { batch ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${batch.recipientGroupName ?: "Community Group"} • ${batch.estimatedPortions} portions",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "Status: ${batch.status}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (batch.status != "CONFIRMED") {
                                                FilledTonalButton(
                                                    onClick = { recipientViewModel.confirmDistributionBatch(batch.id) },
                                                    enabled = !uiState.isSubmittingBatch
                                                ) {
                                                    Text("Confirm")
                                                }
                                            } else {
                                                StatusBadge("DELIVERED")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ==========================================
// 18. HANDOVER VERIFICATION SCREEN
// ==========================================
@Composable
fun HandoverVerificationScreen(
    claimId: String,
    recipientViewModel: RecipientViewModel = viewModel(),
    onHandoverComplete: () -> Unit,
    onNavigateBack: () -> Unit
) {
    val uiState by recipientViewModel.uiState.collectAsState()
    var accepted by remember { mutableStateOf(true) }
    var rejectionReason by remember { mutableStateOf("") }
    var tempReading by remember { mutableStateOf("68.5") }
    var inspectorName by remember { mutableStateOf(RetrofitClient.currentUserName) }
    var sanitaryConfirmed by remember { mutableStateOf(false) }

    LaunchedEffect(claimId) {
        recipientViewModel.resetHandoverFlags()
        recipientViewModel.loadClaimDetail(claimId)
    }

    LaunchedEffect(uiState.handoverCompletedClaim) {
        if (uiState.handoverCompletedClaim != null) {
            recipientViewModel.resetHandoverFlags()
            onHandoverComplete()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Handover Inspection",
                subtitle = "Physical Quality Gate",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState())
        ) {
            Text(
                text = "Physical Safety Inspection",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Mandatory physical safety verification prior to recipient acceptance.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(16.dp))

            uiState.handoverError?.let { err ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = "Error", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Accept / Reject Selection
            Row(modifier = Modifier.fillMaxWidth()) {
                FilterChip(
                    selected = accepted,
                    onClick = { accepted = true; recipientViewModel.clearErrors() },
                    label = { Text("Accept Food (Safe)") },
                    leadingIcon = { Icon(Icons.Default.Check, contentDescription = null) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                FilterChip(
                    selected = !accepted,
                    onClick = { accepted = false; recipientViewModel.clearErrors() },
                    label = { Text("Reject Food") },
                    leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            OutlinedTextField(
                value = tempReading,
                onValueChange = { tempReading = it; recipientViewModel.clearErrors() },
                label = { Text("Thermometer Reading (°C)") },
                trailingIcon = { Text("°C", fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 12.dp)) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                singleLine = true
            )
            Text(
                text = "Hot holding threshold: >60°C • Cold holding threshold: <4°C",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            OutlinedTextField(
                value = inspectorName,
                onValueChange = { inspectorName = it; recipientViewModel.clearErrors() },
                label = { Text("Recipient Authorized Inspector Name") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                singleLine = true
            )

            if (!accepted) {
                Spacer(modifier = Modifier.height(14.dp))
                OutlinedTextField(
                    value = rejectionReason,
                    onValueChange = { rejectionReason = it; recipientViewModel.clearErrors() },
                    label = { Text("Mandatory Rejection Justification") },
                    placeholder = { Text("e.g. Temperature fell below 50°C, odour detected, container compromised") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(10.dp),
                    maxLines = 3
                )
            } else {
                Spacer(modifier = Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = sanitaryConfirmed,
                        onCheckedChange = { sanitaryConfirmed = it; recipientViewModel.clearErrors() },
                        colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.primary)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "I physically verified freshness, packaging seal, and sensory quality.",
                        fontSize = 12.5.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = {
                    recipientViewModel.submitHandoverVerification(
                        claimId = claimId,
                        accepted = accepted,
                        rejectionReason = rejectionReason,
                        temperatureText = tempReading,
                        inspectorName = inspectorName,
                        sanitaryConfirmed = sanitaryConfirmed
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (accepted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                ),
                shape = RoundedCornerShape(12.dp),
                enabled = !uiState.isSubmittingHandover && (accepted || rejectionReason.isNotBlank())
            ) {
                if (uiState.isSubmittingHandover) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (accepted) "Confirm Receipt & Handover" else "Submit Rejection Audit Notice",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }
        }
    }
}
