package org.foodbridge.app.ui.screens.admin

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.theme.*
import org.foodbridge.app.ui.components.*

// ==========================================
// 24. ADMIN GOVERNANCE DASHBOARD
// ==========================================
@Composable
fun AdminDashboardScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateToVerifications: () -> Unit,
    onNavigateToSafety: () -> Unit,
    onNavigateToAudit: () -> Unit,
    onRoleChange: (String) -> Unit = {},
    onNavigateToNotifications: () -> Unit = {}
) {
    val uiState by adminViewModel.uiState.collectAsState()
    val summary = uiState.channelSummary

    LaunchedEffect(Unit) {
        adminViewModel.loadAll()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Admin Governance",
                subtitle = RetrofitClient.currentUserName.ifEmpty { "Food Safety Authority" },
                currentRole = RetrofitClient.userRole,
                onRoleChange = onRoleChange,
                onNotificationClick = onNavigateToNotifications,
                actions = {
                    IconButton(onClick = { adminViewModel.loadAll() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh governance data", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading && uiState.auditLogs.isEmpty() && uiState.orgQueue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                StateLoadingView(message = "Loading governance queues & channel metrics...")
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
                            message = "Offline mode: showing cached governance records.",
                            onRetry = { adminViewModel.loadAll() }
                        )
                    }
                }

                item {
                    val pendingVerifyCount = uiState.orgQueue.size + uiState.volunteerQueue.size
                    val openFlagsCount = uiState.safetyFlags.count { (it["is_resolved"] as? Boolean) != true }
                    EditorialWelcomeHero(
                        eyebrow = "SAFETY & CHANNEL OVERSIGHT",
                        title = "Governance Console",
                        subtitle = "$pendingVerifyCount verification requests and $openFlagsCount open safety flags across Direct Volunteer and NGO channels.",
                        icon = Icons.Default.Shield,
                        actionText = "Review verification queue ($pendingVerifyCount)",
                        actionIcon = Icons.Default.Verified,
                        onActionClick = onNavigateToVerifications
                    )
                }

                item {
                    Text(
                        text = "Dual-Channel Pipeline Oversight",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    EditorialStatStrip(
                        stats = listOf(
                            EditorialStatItem("${summary.directVolunteer.confirmedQuantity.toInt()}", "Direct Confirmed", highlighted = true),
                            EditorialStatItem("${summary.ngoDistribution.confirmedQuantity.toInt()}", "NGO Confirmed", highlighted = true),
                            EditorialStatItem("${uiState.orgQueue.size + uiState.volunteerQueue.size}", "Pending Verify")
                        )
                    )
                }

                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Verified Network Capacity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            DetailRow("Direct Volunteer Channel", "${summary.directVolunteer.allocatedQuantity.toInt()} alloc • ${summary.directVolunteer.confirmedQuantity.toInt()} confirmed")
                            DetailRow("NGO Distribution Channel", "${summary.ngoDistribution.allocatedQuantity.toInt()} alloc • ${summary.ngoDistribution.confirmedQuantity.toInt()} confirmed")
                            DetailRow("Verified Volunteers", "${summary.verifiedVolunteersCount} active (${summary.pendingVolunteersCount} pending)")
                            DetailRow("Verified Recipient NGOs", "${summary.verifiedNgosCount} active (${summary.pendingNgosCount} pending)")
                        }
                    }
                }

                item {
                    Text(
                        text = "Governance Queues",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() }
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Organizations & Volunteers Queue",
                        description = "Review FSSAI/Darpan credentials for orgs and ID documents for direct volunteers.",
                        badgeCount = uiState.orgQueue.size + uiState.volunteerQueue.size,
                        badgeColor = MaterialTheme.colorScheme.tertiary,
                        icon = Icons.Default.Verified,
                        onClick = onNavigateToVerifications
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Safety Flag Investigation",
                        description = "Review temperature excursions, spoilage reports, and allergen concerns.",
                        badgeCount = uiState.safetyFlags.count { (it["is_resolved"] as? Boolean) != true },
                        badgeColor = MaterialTheme.colorScheme.error,
                        icon = Icons.Default.Warning,
                        onClick = onNavigateToSafety
                    )
                }

                item {
                    AdminElevatedNavCard(
                        title = "Audit & Accountability Log",
                        description = "Inspect state machine transitions, allocations, and verification decisions.",
                        badgeCount = uiState.auditLogs.size,
                        badgeColor = MaterialTheme.colorScheme.primary,
                        icon = Icons.AutoMirrored.Filled.ReceiptLong,
                        onClick = onNavigateToAudit
                    )
                }

                item {
                    SafetyDisclaimerCard(compact = true)
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }
    }
}

@Composable
fun AdminElevatedNavCard(
    title: String,
    description: String,
    badgeCount: Int,
    badgeColor: Color,
    icon: ImageVector,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = CardDefaults.outlinedCardBorder().copy(
            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = badgeColor, modifier = Modifier.size(28.dp))
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(2.dp))
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(color = badgeColor.copy(alpha = 0.14f), shape = RoundedCornerShape(12.dp)) {
                Text(
                    text = "$badgeCount",
                    color = badgeColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
    }
}

// ==========================================
// 25. ORGANIZATION & VOLUNTEER VERIFICATION QUEUE
// ==========================================
@Composable
fun OrgVerificationQueueScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Organizations, 1: Volunteers
    var reviewTarget by remember { mutableStateOf<Triple<Boolean, String, String>?>(null) } // isVolunteer, id, label
    var reviewerNotes by remember { mutableStateOf("Documents verified and approved.") }

    LaunchedEffect(Unit) {
        adminViewModel.loadAll()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Verification Queue",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            uiState.errorMessage?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            uiState.actionMessage?.let { ok ->
                item { SemanticActionBanner(message = ok) }
            }

            item {
                EditorialSegmentedTabs(
                    options = listOf("Orgs (${uiState.orgQueue.size})", "Volunteers (${uiState.volunteerQueue.size})"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it }
                )
            }

            if (selectedTab == 0) {
                if (uiState.orgQueue.isEmpty()) {
                    item {
                        StateEmptyView(
                            icon = Icons.Outlined.VerifiedUser,
                            title = "All Organizations Reviewed",
                            message = "No pending donor or NGO verification requests."
                        )
                    }
                } else {
                    items(uiState.orgQueue, key = { it["verification_id"]?.toString() ?: it.hashCode().toString() }) { itemMap ->
                        val verifId = itemMap["verification_id"]?.toString() ?: ""
                        val orgName = itemMap["organization_name"]?.toString() ?: "Organization"
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(orgName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                DetailRow("Role / Type", "${itemMap["role_type"]} • ${itemMap["org_type"]}")
                                DetailRow("FSSAI / Darpan", itemMap["fssai_license"]?.toString() ?: itemMap["darpan_id"]?.toString() ?: "Provided")
                                DetailRow("Document", itemMap["document_type"]?.toString() ?: "Registration")
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(
                                        onClick = { reviewTarget = Triple(false, verifId, orgName) },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Review & Decide") }
                                    Button(
                                        onClick = { adminViewModel.reviewOrganization(verifId, true, "FSSAI / Darpan verified") },
                                        enabled = !uiState.isSubmitting,
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Approve") }
                                }
                            }
                        }
                    }
                }
            } else {
                if (uiState.volunteerQueue.isEmpty()) {
                    item {
                        StateEmptyView(
                            icon = Icons.Outlined.TwoWheeler,
                            title = "All Volunteers Reviewed",
                            message = "No pending volunteer ID applications."
                        )
                    }
                } else {
                    items(uiState.volunteerQueue, key = { it["profile_id"]?.toString() ?: it.hashCode().toString() }) { volMap ->
                        val profileId = volMap["profile_id"]?.toString() ?: ""
                        val name = volMap["full_name"]?.toString() ?: "Volunteer"
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(14.dp),
                            border = CardDefaults.outlinedCardBorder().copy(
                                brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                DetailRow("Phone", volMap["phone_number"]?.toString() ?: "N/A")
                                DetailRow("Vehicle", "${volMap["vehicle_type"]} • ${volMap["max_carrying_capacity_kg"]} kg")
                                DetailRow("Document", "${volMap["id_document_type"]}: ${volMap["id_document_url"] ?: "On file"}")
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 6.dp)) {
                                    OutlinedButton(
                                        onClick = { reviewTarget = Triple(true, profileId, name) },
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Decline / Notes") }
                                    Button(
                                        onClick = { adminViewModel.reviewVolunteer(profileId, true, "Volunteer ID verified") },
                                        enabled = !uiState.isSubmitting,
                                        modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Verify") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    reviewTarget?.let { (isVol, targetId, label) ->
        AlertDialog(
            onDismissRequest = { reviewTarget = null },
            title = { Text("Review: $label", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = reviewerNotes,
                    onValueChange = { reviewerNotes = it },
                    label = { Text("Reviewer Notes (required if rejecting)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (isVol) adminViewModel.reviewVolunteer(targetId, true, reviewerNotes)
                        else adminViewModel.reviewOrganization(targetId, true, reviewerNotes)
                        reviewTarget = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Approve") }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (isVol) adminViewModel.reviewVolunteer(targetId, false, reviewerNotes)
                        else adminViewModel.reviewOrganization(targetId, false, reviewerNotes)
                        reviewTarget = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) { Text("Reject", color = MaterialTheme.colorScheme.error) }
            }
        )
    }
}

// ==========================================
// 26. SAFETY FLAG INVESTIGATION
// ==========================================
@Composable
fun SafetyFlagReviewScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var filterMode by remember { mutableIntStateOf(0) } // 0: Open, 1: Resolved, 2: All
    var flagToResolve by remember { mutableStateOf<String?>(null) }
    var resolutionNotes by remember { mutableStateOf("Verified temperature holding log & closed incident.") }

    LaunchedEffect(Unit) { adminViewModel.loadAll() }

    val filtered = remember(uiState.safetyFlags, filterMode) {
        uiState.safetyFlags.filter { f ->
            val resolved = (f["is_resolved"] as? Boolean) == true
            when (filterMode) {
                0 -> !resolved
                1 -> resolved
                else -> true
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Safety Incidents",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            uiState.errorMessage?.let { err ->
                item { Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
            uiState.actionMessage?.let { ok ->
                item { SemanticActionBanner(message = ok) }
            }

            item {
                EditorialSegmentedTabs(
                    options = listOf("Open", "Resolved", "All"),
                    selectedIndex = filterMode,
                    onSelect = { filterMode = it }
                )
            }

            if (filtered.isEmpty()) {
                item {
                    StateEmptyView(
                        icon = Icons.Outlined.Shield,
                        title = "No Safety Flags Here",
                        message = "All reported food quality or temperature concerns are clear."
                    )
                }
            } else {
                items(filtered, key = { (it["id"] ?: it["flag_id"] ?: it.hashCode()).toString() }) { flag ->
                    val flagId = (flag["id"] ?: flag["flag_id"] ?: "").toString()
                    val isResolved = (flag["is_resolved"] as? Boolean) == true
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    text = (flag["flag_type"] ?: "SAFETY_FLAG").toString().replace('_', ' '),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                StatusBadge(if (isResolved) "DELIVERED" else "REJECTED")
                            }
                            Text(
                                text = (flag["description"] ?: "Safety report logged").toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (!isResolved) {
                                EditorialPillButton(
                                    text = "Resolve Incident",
                                    onClick = { flagToResolve = flagId }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    flagToResolve?.let { fId ->
        AlertDialog(
            onDismissRequest = { flagToResolve = null },
            title = { Text("Resolve Safety Flag", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = resolutionNotes,
                    onValueChange = { resolutionNotes = it },
                    label = { Text("Corrective Action Notes") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    adminViewModel.resolveSafetyFlag(fId, resolutionNotes)
                    flagToResolve = null
                }) { Text("Confirm Resolve") }
            },
            dismissButton = { TextButton(onClick = { flagToResolve = null }) { Text("Cancel") } }
        )
    }
}

// ==========================================
// 27. AUDIT TRAIL SCREEN
// ==========================================
@Composable
fun AuditLogScreen(
    adminViewModel: AdminViewModel = viewModel(),
    onNavigateBack: () -> Unit
) {
    val uiState by adminViewModel.uiState.collectAsState()
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) { adminViewModel.loadAll() }

    val filtered = remember(uiState.auditLogs, query) {
        uiState.auditLogs.filter {
            query.isBlank() || it.values.any { v -> v.toString().contains(query, ignoreCase = true) }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            FoodBridgeTopBar(
                title = "Audit Trail",
                canNavigateBack = true,
                onNavigateBack = onNavigateBack,
                showRoleSwitcher = false
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Filter audit events...") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (filtered.isEmpty()) {
                item {
                    StateEmptyView(
                        icon = Icons.Outlined.History,
                        title = "No Matching Audit Events",
                        message = "State transitions and administrative verifications appear here."
                    )
                }
            } else {
                items(filtered, key = { (it["id"] ?: it.hashCode()).toString() }) { entry ->
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(12.dp),
                        border = CardDefaults.outlinedCardBorder().copy(
                            brush = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.outline)
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = (entry["action"] ?: "AUDIT_EVENT").toString(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = (entry["details"] ?: entry["resource_type"] ?: "").toString(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            entry["timestamp"]?.toString()?.let { ts ->
                                Text(ts.take(19).replace("T", " "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
