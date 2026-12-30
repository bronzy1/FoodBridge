package org.foodbridge.app.ui.screens.volunteer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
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
import org.foodbridge.app.core.util.TimeUtils
import org.foodbridge.app.data.models.VolunteerRankedOfferDto
import org.foodbridge.app.data.models.VolunteerTaskDto
import org.foodbridge.app.ui.components.*

// ==========================================
// 19. VOLUNTEER DISPATCH & DUAL-CHANNEL FEED
// ==========================================
@Composable
fun VolunteerTaskFeedScreen(
    volunteerViewModel: VolunteerViewModel = viewModel(),
    onNavigateToTaskDetail: (String) -> Unit,
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by volunteerViewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Direct Offers, 1: NGO Pickups, 2: My Deliveries
    var searchQuery by remember { mutableStateOf("") }
    var offerToClaim by remember { mutableStateOf<VolunteerRankedOfferDto?>(null) }

    LaunchedEffect(Unit) {
        volunteerViewModel.loadDashboard()
    }

    val ngoAvailableTasks = remember(uiState.tasks, searchQuery) {
        uiState.tasks.filter {
            it.status == "AVAILABLE" && (
                searchQuery.isBlank() ||
                    it.donationTitle.contains(searchQuery, ignoreCase = true) ||
                    it.pickupAddress.contains(searchQuery, ignoreCase = true) ||
                    it.dropoffAddress.contains(searchQuery, ignoreCase = true)
            )
        }
    }
    val myDeliveries = remember(uiState.tasks, searchQuery) {
        uiState.tasks.filter {
            it.status != "AVAILABLE" && (
                searchQuery.isBlank() ||
                    it.donationTitle.contains(searchQuery, ignoreCase = true) ||
                    it.pickupAddress.contains(searchQuery, ignoreCase = true)
            )
        }
    }
    val filteredDirectOffers = remember(uiState.matchedOffers, searchQuery) {
        uiState.matchedOffers.filter {
            searchQuery.isBlank() ||
                it.donation.title.contains(searchQuery, ignoreCase = true) ||
                it.donation.pickupAddress.contains(searchQuery, ignoreCase = true)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Volunteer Dispatch",
                subtitle = uiState.profile?.fullName ?: RetrofitClient.currentUserName.ifEmpty { "Community Responder" },
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { volunteerViewModel.loadDashboard() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh routes", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading && uiState.tasks.isEmpty() && uiState.matchedOffers.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                StateLoadingView(message = "Loading verified dispatch offers & routes...")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (uiState.isOffline) {
                    item {
                        OfflineStatusBanner(
                            message = "Offline mode: showing cached route assignments.",
                            onRetry = { volunteerViewModel.loadDashboard() }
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
                                    text = "Sample / Simulated Data — demo assignments only.",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer
                                )
                            }
                        }
                    }
                }

                uiState.errorMessage?.let { err ->
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = err,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                uiState.actionMessage?.let { ok ->
                    item {
                        SemanticActionBanner(message = ok)
                    }
                }

                // Prominent Editorial Welcome Hero & Primary Dispatch Action
                item {
                    val responderName = uiState.profile?.fullName
                        ?: RetrofitClient.currentUserName.ifEmpty { "Responder" }
                    val isOnline = uiState.profile?.isAvailable ?: true
                    EditorialWelcomeHero(
                        eyebrow = "COMMUNITY RESPONDER DISPATCH",
                        title = "Ready to rescue, $responderName",
                        subtitle = if (isOnline) {
                            "Accept direct community offers or NGO-assisted pickups matched to your carrying capacity."
                        } else {
                            "Availability is currently paused. Resume online status whenever you are ready to drive."
                        },
                        icon = Icons.AutoMirrored.Filled.DirectionsBike,
                        actionText = if (selectedTab == 0) "Inspect NGO assisted pickups" else "Explore direct offers",
                        actionIcon = Icons.Default.LocalShipping,
                        onActionClick = { selectedTab = if (selectedTab == 0) 1 else 0 }
                    )
                }

                // Online Availability & Capacity Header (Stitch-aligned)
                item {
                    val isOnline = uiState.profile?.isAvailable ?: true
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.DirectionsBike,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = if (isOnline) "Online for Rescues" else "Availability Paused",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${uiState.profile?.vehicleType?.replace('_', ' ') ?: "Two-Wheeler"} • ${uiState.profile?.maxCarryingCapacityKg?.toInt() ?: 25} kg capacity",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Switch(
                                checked = isOnline,
                                onCheckedChange = { volunteerViewModel.toggleAvailability(it) },
                                enabled = !uiState.isSubmitting && uiState.profile != null
                            )
                        }
                    }
                }

                // Unboxed Stats Strip
                item {
                    EditorialStatStrip(
                        stats = listOf(
                            EditorialStatItem("${filteredDirectOffers.size}", "Direct Offers", highlighted = true),
                            EditorialStatItem("${ngoAvailableTasks.size}", "NGO Pickups"),
                            EditorialStatItem("${myDeliveries.size}", "My Deliveries", highlighted = true)
                        )
                    )
                }

                // Search Bar
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("Search neighborhood or food...") },
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(Icons.Default.Clear, contentDescription = "Clear search")
                                }
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        singleLine = true
                    )
                }

                // Dual-Channel Segmented Tabs
                item {
                    EditorialSegmentedTabs(
                        options = listOf(
                            "Direct (${filteredDirectOffers.size})",
                            "NGO Aid (${ngoAvailableTasks.size})",
                            "Mine (${myDeliveries.size})"
                        ),
                        selectedIndex = selectedTab,
                        onSelect = { selectedTab = it }
                    )
                }

                when (selectedTab) {
                    0 -> {
                        if (uiState.isVerificationRequired) {
                            item {
                                StateEmptyView(
                                    icon = Icons.Default.VerifiedUser,
                                    title = "Volunteer Verification Pending",
                                    message = "Admin safety review is required before claiming direct community distributions."
                                )
                            }
                        } else if (filteredDirectOffers.isEmpty()) {
                            item {
                                StateEmptyView(
                                    icon = Icons.Default.Eco,
                                    title = "No Open Direct Community Offers",
                                    message = "Check back soon or switch to NGO Assisted Pickups."
                                )
                            }
                        } else {
                            items(filteredDirectOffers, key = { it.donation.id }) { offer ->
                                VolunteerDirectOfferCard(
                                    offer = offer,
                                    onClaimClick = { offerToClaim = offer }
                                )
                            }
                        }
                    }
                    1 -> {
                        if (ngoAvailableTasks.isEmpty()) {
                            item {
                                StateEmptyView(
                                    icon = Icons.Default.LocalShipping,
                                    title = "No Pending NGO Pickups",
                                    message = "All NGO-assisted pickup requests are currently covered."
                                )
                            }
                        } else {
                            items(ngoAvailableTasks, key = { it.taskId }) { task ->
                                VolunteerTaskElevatedCard(
                                    task = task,
                                    onClick = { onNavigateToTaskDetail(task.taskId) }
                                )
                            }
                        }
                    }
                    else -> {
                        if (myDeliveries.isEmpty()) {
                            item {
                                StateEmptyView(
                                    icon = Icons.Default.Inventory2,
                                    title = "No Active Deliveries",
                                    message = "Claim a Direct Offer or accept an NGO Pickup to begin a route.",
                                    actionLabel = "Browse Direct Offers",
                                    onAction = { selectedTab = 0 }
                                )
                            }
                        } else {
                            items(myDeliveries, key = { it.taskId }) { task ->
                                VolunteerTaskElevatedCard(
                                    task = task,
                                    onClick = { onNavigateToTaskDetail(task.taskId) }
                                )
                            }
                        }
                    }
                }

                item {
                    SafetyDisclaimerCard(compact = true)
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    // Direct Volunteer Partial Claim + Anonymized Recipient Group Dialog
    offerToClaim?.let { offer ->
        val maxAllowed = offer.recommendedMaxPortions.coerceAtLeast(1)
        var portionsText by remember(offer.donation.id) {
            mutableStateOf(minOf(10, maxAllowed).toString())
        }
        var selectedGroupId by remember(uiState.recipientGroups) {
            mutableStateOf(uiState.recipientGroups.firstOrNull()?.id ?: "")
        }
        AlertDialog(
            onDismissRequest = { offerToClaim = null },
            title = { Text("Claim for Direct Distribution", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${offer.donation.title} • Max ${maxAllowed} portions within your capacity",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = portionsText,
                        onValueChange = { portionsText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Portions to collect (1..$maxAllowed)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (uiState.recipientGroups.isNotEmpty()) {
                        Text("Target Community Point", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        uiState.recipientGroups.take(3).forEach { grp ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedGroupId = grp.id }
                                    .padding(vertical = 2.dp)
                            ) {
                                RadioButton(selected = selectedGroupId == grp.id, onClick = { selectedGroupId = grp.id })
                                Column {
                                    Text(grp.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                    Text(grp.areaLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val portions = portionsText.toIntOrNull() ?: 0
                        volunteerViewModel.claimDirectOffer(
                            donationId = offer.donation.id,
                            portions = portions,
                            maxAllowed = maxAllowed,
                            groupId = selectedGroupId.ifBlank { null }
                        )
                        offerToClaim = null
                        selectedTab = 2
                    }
                ) {
                    Text("Confirm Pickup")
                }
            },
            dismissButton = {
                TextButton(onClick = { offerToClaim = null }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun VolunteerDirectOfferCard(
    offer: VolunteerRankedOfferDto,
    onClaimClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = "Rules match ${(offer.score * 100).toInt()}% • ${offer.distanceKm} km",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                UrgencyBadge(hoursLeft = TimeUtils.hoursRemainingFromNow(offer.donation.consumeByTimestamp))
            }

            Text(
                text = offer.donation.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "${offer.donation.foodSourceDisplayLabel()} • ${offer.donation.donorDisplayLabel ?: offer.donation.donorOrgName ?: "Donor"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = offer.explanationText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            EditorialPillButton(
                text = "Claim Up to ${offer.recommendedMaxPortions} Portions",
                icon = Icons.AutoMirrored.Filled.ArrowForward,
                onClick = onClaimClick
            )
        }
    }
}

@Composable
fun VolunteerTaskElevatedCard(
    task: VolunteerTaskDto,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(task.status)
                Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        text = if (task.channelType == "DIRECT_VOLUNTEER") "Direct Channel" else "NGO Assisted",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Text(
                text = task.donationTitle,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Pickup: ${task.pickupAddress}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Dropoff: ${task.dropoffAddress}",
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
                    text = "${task.portions} portions • ${task.distanceKm} km (~${task.estimatedMinutes} min)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

// ==========================================
// 20. VOLUNTEER ROUTE, STEPPER & BATCH DISTRIBUTION DETAIL
// ==========================================
@Composable
fun VolunteerAssignmentDetailScreen(
    taskId: String,
    volunteerViewModel: VolunteerViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by volunteerViewModel.uiState.collectAsState()
    val context = LocalContext.current

    LaunchedEffect(taskId) {
        if (uiState.tasks.isEmpty()) volunteerViewModel.loadDashboard()
    }

    val task = uiState.tasks.find { it.taskId == taskId } ?: uiState.tasks.firstOrNull()
    var selectedGroupId by remember(uiState.recipientGroups) {
        mutableStateOf(uiState.recipientGroups.firstOrNull()?.id ?: "")
    }
    var batchNotes by remember { mutableStateOf("") }
    var confirmerType by remember { mutableStateOf("RECIPIENT") } // "RECIPIENT" or "TRUSTED_VERIFIER"
    var confirmerName by remember { mutableStateOf("") }
    var showIssueDialog by remember { mutableStateOf(false) }
    var issueAction by remember { mutableStateOf("FAILED_ESCALATE") }
    var issueReason by remember { mutableStateOf("Recipient unreachable at dropoff") }
    var issueNotes by remember { mutableStateOf("") }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Route Assignment",
                subtitle = task?.channelType?.replace('_', ' ') ?: "Dispatch",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        if (task == null) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                StateEmptyView(
                    icon = Icons.Default.SearchOff,
                    title = "Route Not Found",
                    message = "This task may have been completed or reassigned.",
                    actionLabel = "Back",
                    onAction = onNavigateBack
                )
            }
        } else {
            val activeStep = when (task.status) {
                "AVAILABLE", "PICKUP_SCHEDULED" -> 0
                "COLLECTED" -> 1
                "IN_TRANSIT" -> 2
                else -> 3
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                uiState.errorMessage?.let { err ->
                    item {
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
                uiState.actionMessage?.let { ok ->
                    item {
                        SemanticActionBanner(message = ok)
                    }
                }

                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusBadge(task.status)
                        Text(
                            text = task.donationTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${task.portions} portions • Consume by ${TimeUtils.formatShortDisplay(task.consumeBy)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                item {
                    MilestoneStepper(
                        steps = listOf("Assigned", "Accepted", "Picked Up", if (task.status == "FAILED") "Failed" else "Delivered"),
                        completedCount = when (task.status) {
                            "AVAILABLE" -> 1
                            "PICKUP_SCHEDULED", "ACCEPTED" -> 2
                            "COLLECTED", "IN_TRANSIT" -> 3
                            else -> 4
                        }
                    )
                }

                // Task-Scoped Restricted Recipient Details Notice (FR-13)
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Lock,
                                contentDescription = "Restricted task-scoped access",
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Task-Scoped Recipient Access",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Dropoff details are restricted to this active assignment only. Exact individual contact/address details are hidden once the task completes or is reassigned. No public directory exists.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    lineHeight = 16.sp
                                )
                            }
                        }
                    }
                }

                // Timestamped Status Timeline (Assigned → Accepted → Picked Up → Delivered / Failed)
                item {
                    VolunteerTimestampedTimelineCard(task = task)
                }

                item {
                    Text(
                        text = "Pickup to Dropoff Route (${task.distanceKm} km)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FoodBridgeRouteMap(
                        pickupLat = task.pickupLat,
                        pickupLon = task.pickupLon,
                        pickupLabel = task.pickupAddress,
                        dropoffLat = task.dropoffLat,
                        dropoffLon = task.dropoffLon,
                        dropoffLabel = task.dropoffAddress,
                        onNavigateExternal = {
                            val navLat = if (activeStep == 0) task.pickupLat else task.dropoffLat
                            val navLon = if (activeStep == 0) task.pickupLon else task.dropoffLon
                            val navLabel = if (activeStep == 0) task.pickupAddress else task.dropoffAddress
                            GeocoderService.openExternalNavigation(context, navLat, navLon, navLabel)
                        }
                    )
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            DetailRow("Pickup From", task.pickupAddress)
                            DetailRow("Distribute To", task.dropoffAddress)
                            DetailRow("Quantity", "${task.portions} portions (${String.format("%.1f", task.portions * 0.4)} kg)")
                            DetailRow("Collected", "${task.collectedQuantity.toInt()} portions")
                            DetailRow("Confirmed", "${task.confirmedQuantity.toInt()} portions")
                        }
                    }
                }

                item {
                    when (task.status) {
                        "AVAILABLE" -> EditorialPillButton(
                            text = "Accept Delivery Assignment",
                            icon = Icons.Default.CheckCircle,
                            isLoading = uiState.isSubmitting,
                            enabled = !uiState.isSubmitting,
                            onClick = { volunteerViewModel.acceptTask(task.taskId) }
                        )
                        "PICKUP_SCHEDULED" -> EditorialPillButton(
                            text = "Mark Pickup Collected",
                            icon = Icons.Default.Inventory2,
                            isLoading = uiState.isSubmitting,
                            enabled = !uiState.isSubmitting,
                            onClick = { volunteerViewModel.advanceTaskStatus(task.taskId, "COLLECTED") }
                        )
                        "COLLECTED" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            EditorialPillButton(
                                text = "Start Transit to Community Point",
                                icon = Icons.AutoMirrored.Filled.DirectionsBike,
                                isLoading = uiState.isSubmitting,
                                enabled = !uiState.isSubmitting,
                                onClick = { volunteerViewModel.advanceTaskStatus(task.taskId, "IN_TRANSIT") }
                            )
                        }
                        "IN_TRANSIT" -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            // Handoff confirmer selector (FR-19: Recipient or Trusted Verifier)
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                shape = RoundedCornerShape(14.dp),
                                border = CardDefaults.outlinedCardBorder().copy(
                                    brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Handoff Confirmation (FR-19)",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Confirm handover with either the recipient or a trusted verifier.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = confirmerType == "RECIPIENT",
                                            onClick = { confirmerType = "RECIPIENT" },
                                            label = { Text("Recipient", fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                        )
                                        FilterChip(
                                            selected = confirmerType == "TRUSTED_VERIFIER",
                                            onClick = { confirmerType = "TRUSTED_VERIFIER" },
                                            label = { Text("Trusted Verifier", fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = confirmerName,
                                        onValueChange = { confirmerName = it },
                                        label = {
                                            Text(
                                                if (confirmerType == "TRUSTED_VERIFIER") "Trusted Verifier Name"
                                                else "Recipient Name / Initials"
                                            )
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            EditorialPillButton(
                                text = if (task.channelType == "DIRECT_VOLUNTEER") "Confirm Delivery to Outreach Point" else "Confirm Handover to Recipient",
                                icon = Icons.Default.DoneAll,
                                isLoading = uiState.isSubmitting,
                                enabled = !uiState.isSubmitting && confirmerName.trim().length >= 2,
                                onClick = {
                                    val finalState = if (task.channelType == "DIRECT_VOLUNTEER") "DISTRIBUTED" else "DELIVERED"
                                    val handoffNote = "Confirmed by $confirmerType: ${confirmerName.trim()}"
                                    volunteerViewModel.advanceTaskStatus(task.taskId, finalState, handoffNote)
                                }
                            )
                        }
                        "FAILED" -> Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.ReportProblem, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
                                Text(
                                    text = "Delivery marked failed and escalated for coordinator follow-up.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        else -> SemanticActionBanner(message = "Route delivery completed.")
                    }
                }

                // Explicit Failed Delivery / Escalate / Reassign Flow (FR-20)
                if (task.status in listOf("PICKUP_SCHEDULED", "ACCEPTED", "COLLECTED", "IN_TRANSIT")) {
                    item {
                        EditorialOutlinedButton(
                            text = "Delivery Issue • Escalate or Reassign",
                            icon = Icons.Default.ReportProblem,
                            isDestructive = true,
                            onClick = { showIssueDialog = true }
                        )
                    }
                }

                // Community Batch Confirmation for Direct Channel once Collected
                if (task.channelType == "DIRECT_VOLUNTEER" &&
                    task.status in listOf("COLLECTED", "IN_TRANSIT", "DISTRIBUTED", "DELIVERED") &&
                    uiState.recipientGroups.isNotEmpty()
                ) {
                    item {
                        val matchingBatch = uiState.batches.find { it.allocationId == task.claimId }
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    text = "Confirm Community Distribution",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                if (matchingBatch?.status == "CONFIRMED") {
                                    SemanticActionBanner(
                                        message = "Confirmed ${matchingBatch.estimatedPortions} portions served at ${matchingBatch.recipientGroupName ?: "Community Point"}."
                                    )
                                } else {
                                    Text(
                                        text = "Confirm handover via recipient or trusted verifier (anonymized outreach group — no public individual directory).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(
                                            selected = confirmerType == "RECIPIENT",
                                            onClick = { confirmerType = "RECIPIENT" },
                                            label = { Text("Recipient", fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                        )
                                        FilterChip(
                                            selected = confirmerType == "TRUSTED_VERIFIER",
                                            onClick = { confirmerType = "TRUSTED_VERIFIER" },
                                            label = { Text("Trusted Verifier", fontSize = 12.sp) },
                                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                                        )
                                    }
                                    OutlinedTextField(
                                        value = confirmerName,
                                        onValueChange = { confirmerName = it },
                                        label = { Text(if (confirmerType == "TRUSTED_VERIFIER") "Verifier Name" else "Recipient Name / Representative") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    uiState.recipientGroups.take(3).forEach { grp ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .defaultMinSize(minHeight = 48.dp)
                                                .clickable { selectedGroupId = grp.id }
                                        ) {
                                            RadioButton(selected = selectedGroupId == grp.id, onClick = { selectedGroupId = grp.id })
                                            Text("${grp.name} (${grp.areaLabel})", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    OutlinedTextField(
                                        value = batchNotes,
                                        onValueChange = { batchNotes = it },
                                        label = { Text("Handover notes") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    EditorialPillButton(
                                        text = "Confirm All ${task.portions} Portions Distributed",
                                        icon = Icons.Default.VerifiedUser,
                                        isLoading = uiState.isSubmitting,
                                        enabled = !uiState.isSubmitting && selectedGroupId.isNotBlank(),
                                        onClick = {
                                            val verifierTag = if (confirmerName.isNotBlank()) "[$confirmerType: ${confirmerName.trim()}] " else "[$confirmerType] "
                                            volunteerViewModel.logAndConfirmBatch(
                                                allocationId = task.claimId,
                                                groupId = selectedGroupId,
                                                quantity = task.claimedQuantity.takeIf { it > 0 } ?: task.portions.toDouble(),
                                                notes = verifierTag + batchNotes.ifBlank { "Distributed directly to community group." }
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    SafetyDisclaimerCard(compact = true)
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }

    if (showIssueDialog && task != null) {
        val issueReasons = listOf(
            "Recipient unreachable at dropoff",
            "Address or access issue",
            "Food condition or temperature concern",
            "Vehicle / transit delay"
        )
        AlertDialog(
            onDismissRequest = { showIssueDialog = false },
            title = { Text("Delivery Issue / Escalation", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Choose whether to escalate a failed delivery to the coordinator or request reassignment (FR-20).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = issueAction == "FAILED_ESCALATE",
                            onClick = { issueAction = "FAILED_ESCALATE" },
                            label = { Text("Fail & Escalate", fontSize = 11.5.sp) },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        )
                        FilterChip(
                            selected = issueAction == "REASSIGN_REQUEST",
                            onClick = { issueAction = "REASSIGN_REQUEST" },
                            label = { Text("Reassign", fontSize = 11.5.sp) },
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp)
                        )
                    }
                    issueReasons.forEach { reasonOption ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { issueReason = reasonOption }
                                .padding(vertical = 2.dp)
                        ) {
                            RadioButton(selected = issueReason == reasonOption, onClick = { issueReason = reasonOption })
                            Text(reasonOption, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = issueNotes,
                        onValueChange = { issueNotes = it },
                        label = { Text("Additional details (optional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        volunteerViewModel.reportDeliveryIssue(
                            taskId = task.taskId,
                            escalateAction = issueAction,
                            reason = issueReason,
                            notes = issueNotes
                        )
                        showIssueDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (issueAction == "FAILED_ESCALATE") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (issueAction == "FAILED_ESCALATE") "Mark Failed & Escalate" else "Request Reassignment")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showIssueDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Cancel") }
            }
        )
    }
}

@Composable
fun VolunteerTimestampedTimelineCard(
    task: VolunteerTaskDto,
    modifier: Modifier = Modifier
) {
    val isFailed = task.status.equals("FAILED", ignoreCase = true)
    val isDelivered = task.status in listOf("DELIVERED", "DISTRIBUTED")
    val isPickedUp = isDelivered || task.status in listOf("COLLECTED", "IN_TRANSIT") || !task.collectedAt.isNullOrBlank()
    val isAccepted = isPickedUp || task.status in listOf("PICKUP_SCHEDULED", "ACCEPTED") || !task.acceptedAt.isNullOrBlank()

    data class TimelineStep(val title: String, val timestamp: String?, val done: Boolean, val isError: Boolean = false)

    val steps = listOf(
        TimelineStep("Assigned", task.createdAt, true),
        TimelineStep("Accepted", task.acceptedAt, isAccepted),
        TimelineStep("Picked Up", task.collectedAt, isPickedUp),
        TimelineStep(
            title = if (isFailed) "Failed / Escalated" else "Delivered",
            timestamp = task.completedAt,
            done = isDelivered || isFailed,
            isError = isFailed
        )
    )

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(14.dp),
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "Status Timeline",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { heading() }
            )
            steps.forEachIndexed { idx, step ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val dotColor = when {
                        step.isError -> MaterialTheme.colorScheme.error
                        step.done -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.outline
                    }
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                    Text(
                        text = step.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (step.done) FontWeight.Bold else FontWeight.Normal,
                        color = if (step.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = when {
                            !step.timestamp.isNullOrBlank() -> TimeUtils.formatShortDisplay(step.timestamp)
                            step.done -> "Recorded"
                            else -> "Pending"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (idx < steps.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline, thickness = 0.5.dp)
                }
            }
        }
    }
}
